# ShopSphere backend

Spring Boot 3.5 (Java 21) **modular monolith**. Architecture and rules: [documents/architecture/01-overview.md](documents/architecture/01-overview.md).

## Prerequisites
- JDK 21 (`JAVA_HOME` must point at it)
- Docker (integration tests use Testcontainers; local runs need a PostgreSQL)

## Build and test
```bash
./mvnw verify
```
Runs unit tests, the module-boundary test (ArchUnit) and the Testcontainers integration test (starts a throwaway `postgres:16-alpine`).

## Run locally
1. Start PostgreSQL matching `../.env.example` (database/user `shopsphere`, port 5432 by default), e.g.
   `docker run -d --name shopsphere-pg -e POSTGRES_DB=shopsphere -e POSTGRES_USER=shopsphere -e POSTGRES_PASSWORD=CHANGE_ME_LOCAL_ONLY -p 5432:5432 postgres:16-alpine`
2. Export the variables from your `.env` (the app reads real environment variables, it does not load `.env` itself), or rely on the `dev` defaults.
3. `./mvnw spring-boot:run`
4. `curl http://localhost:8081/actuator/health` returns `{"status":"UP"}`.

Environment variables: `SPRING_PROFILES_ACTIVE` (default `dev`), `SERVER_PORT`, `SPRING_DATASOURCE_URL|USERNAME|PASSWORD` (fall back to `POSTGRES_HOST|PORT|DB|USER|PASSWORD`), `JWT_SECRET` (>= 32 bytes), `JWT_EXPIRATION_MINUTES` (access token, default 15), `REFRESH_TOKEN_EXPIRATION_DAYS` (default 7), `REFRESH_COOKIE_SECURE` (default false; set true behind HTTPS), `CORS_ALLOWED_ORIGINS`, `CAPTCHA_HMAC_SECRET` (HMAC secret for CAPTCHA answers; blank allowed only in `dev`/`test`, >= 32 bytes elsewhere), `CAPTCHA_MAX_CHALLENGES` (default 10000).

## Profiles
- `dev` (default): placeholder secrets tolerated (a built-in local-only signing key is used when `JWT_SECRET` is unset).
- `test`: used by tests; datasource comes from Testcontainers.
- `prod`: **refuses to start** if `JWT_SECRET` or `SPRING_DATASOURCE_PASSWORD` is missing or starts with `CHANGE_ME_LOCAL_ONLY`. Every profile except `test` also refuses to start when `JWT_SECRET` is shorter than 32 bytes. Every profile except `dev` and `test` refuses to start when `CAPTCHA_HMAC_SECRET` is missing or shorter than 32 bytes.

## Conventions worth knowing
- Controllers declare paths **without** a prefix; every `@RestController` is served under `/api/v1` automatically (`ApiPrefixConfig`, ADR 0015). `/actuator/**` is unchanged and not wrapped.
- Every response under `/api/v1` is wrapped in `ApiResponse`: success `{ "success": true, "data": ..., "timestamp": ... }`. The API only returns JSON and ignores the request `Accept` header; `Instant` values are ISO-8601 UTC with `Z`, truncated to milliseconds.
- Everything except `/actuator/health`, `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `POST /api/v1/auth/captcha`, `POST /api/v1/auth/logout`, `GET /api/v1/auth/me` and `POST /api/v1/auth/change-password` (these three need a Bearer access token) and `GET /api/v1/users` (Bearer token with permission `user:read`) and `DELETE /api/v1/users/{id}` (permission `user:delete`) and `GET /api/v1/roles` (permission `role:read`) and `POST /api/v1/roles` (permission `role:manage`) is denied until a feature ticket opens it.
- Errors always use `{ "success": false, "error": { "code", "message", "details" }, "timestamp": ... }` with the HTTP status of the `ErrorCode`; services throw `ApiException(ErrorCode)`.
- Cross-module use goes only through a module's `api` package (enforced by `ModuleBoundaryTest`).
- Flyway: `src/main/resources/db/migration`. The order module's schema is named `orders` (`order` is a reserved SQL word); the Java package stays `com.shopsphere.order`.

## CAPTCHA (ticket 0035, ADR 0023)
`POST /api/v1/auth/captcha` (public, no body) creates a one-time image challenge valid for 300 seconds. `200`: `data.captchaId` (UUID), `data.image` (`data:image/png;base64,...`, 6 characters, case-insensitive, no `0 O 1 I L`), `data.expiresIn` (300); never cached (`Cache-Control: no-store, no-cache, must-revalidate`). `503 SERVICE_UNAVAILABLE` when the in-memory store is full or fails. The challenge is consumed by the first login attempt that uses it, right or wrong. No rate limiting yet (`429` deferred); the store is in memory (lost on restart, one instance only).
```shell
ID="anonymous-$(date -u +%Y%m%d%H%M%S)000"   # macOS: seconds + 000 for the milliseconds
curl -s -X POST http://127.0.0.1:8081/api/v1/auth/captcha -H "X-Client-Message-Id: $ID" > captcha.json
# captchaId:               python3 -c "import json;print(json.load(open('captcha.json'))['data']['captchaId'])"
# view the image (macOS):  python3 -c "import json,base64;d=json.load(open('captcha.json'))['data']['image'];open('captcha.png','wb').write(base64.b64decode(d.split(',',1)[1]))" && open captcha.png
```

## Login (ticket 0031, ADR 0019; v2.0 with CAPTCHA, ticket 0035)
`POST /api/v1/auth/login` with `{ "identifier": "<username or email>", "password": "...", "captchaId": "<uuid from /auth/captcha>", "captchaAnswer": "<6 characters read from the image>" }` (password 8 to 72 UTF-8 bytes; the two CAPTCHA fields are **required**). The CAPTCHA is checked and consumed **before** the user lookup: missing/blank/non-UUID fields give `400 CAPTCHA_REQUIRED`; wrong, expired, already used or unknown give `400 CAPTCHA_INVALID` (one code, so a bot cannot tell why) and do not count as a failed login or lock the account. After a CAPTCHA failure (or any login attempt) fetch a new CAPTCHA. Success `200` returns `data.accessToken` (JWT, 15 min, claims `sub iss aud iat exp jti roles perms`), `tokenType`, `expiresIn` (900) and `data.user`; the **refresh token is only in the `Set-Cookie` header** (`refresh_token`, `HttpOnly; Path=/api/v1/auth; SameSite=Lax; Max-Age=604800`, plus `Secure` when `REFRESH_COOKIE_SECURE=true`). Five wrong passwords lock the account for 15 minutes (`423` only when the correct password is sent while locked; otherwise `401 INVALID_CREDENTIALS`).
```shell
ID="anonymous-$(date -u +%Y%m%d%H%M%S)000"   # macOS: seconds + 000 for the milliseconds
CAPTCHA_ID=$(python3 -c "import json;print(json.load(open('captcha.json'))['data']['captchaId'])")   # from the CAPTCHA step above
curl -i -X POST http://127.0.0.1:8081/api/v1/auth/login \
  -H 'Content-Type: application/json' -H "X-Client-Message-Id: $ID" \
  -d "{\"identifier\":\"customer01\",\"password\":\"StrongPass123\",\"captchaId\":\"$CAPTCHA_ID\",\"captchaAnswer\":\"A7K9PX\"}"
# read the cookie: look at the Set-Cookie line (-i), or save it with  -c cookies.txt  and  cat cookies.txt
# decode the JWT payload:  echo "$ACCESS_TOKEN" | cut -d. -f2 | tr '_-' '/+' | base64 -d 2>/dev/null
```
Browsers must call it with `credentials: "include"`; the refresh token is never readable from JavaScript. No rate limiting yet (separate ticket).

## Logout (ticket 0032, ADR 0020)
`POST /api/v1/auth/logout` signs the user out of **all devices**: it needs `Authorization: Bearer <access token>` (no body; the `refresh_token` cookie is optional and never used to authenticate). Success `200` returns `data.message` and `data.revokedSessions` (number of refresh-token families revoked by this call; calling again returns `0`), clears the `refresh_token` cookie (`Max-Age=0`, same attributes as login) and sends `Cache-Control: no-store`. It works for ACTIVE, LOCKED, DISABLED and soft-deleted users as long as the access token is valid. `401` codes: `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE` (for example a refresh token sent as Bearer). Access tokens already issued stay valid until they expire (max 15 minutes).
```shell
ID="customer01-$(date -u +%Y%m%d%H%M%S)000"   # macOS: seconds + 000 for the milliseconds
curl -i -X POST http://127.0.0.1:8081/api/v1/auth/logout \
  -H "Authorization: Bearer $ACCESS_TOKEN" -H "X-Client-Message-Id: $ID"
# 200 {"success":true,"data":{"message":"Đăng xuất thành công","revokedSessions":3},...} + Set-Cookie: refresh_token=; Max-Age=0; ...
```

## Current user (ticket 0033, ADR 0021)
`GET /api/v1/auth/me` returns the profile and **current** roles of the user in the token's `sub` (no body; any `userId` in query/header/body is ignored). Success `200`: `data` = `id, username, email, status, roles[], createdAt, lastLoginAt|null` with `Cache-Control: no-store`. Roles are read from the database (sorted by code), not from the JWT, so a role change shows immediately. `401`: `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN` (also when the user record does not exist), `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE`. `403 ACCOUNT_NOT_ACTIVE`: the user is LOCKED, DISABLED or soft-deleted (including a user locked by five wrong logins, whose status is LOCKED). `503` when the database is temporarily unavailable.
```shell
ID="customer01-$(date -u +%Y%m%d%H%M%S)000"   # macOS: seconds + 000 for the milliseconds
curl -i http://127.0.0.1:8081/api/v1/auth/me \
  -H "Authorization: Bearer $ACCESS_TOKEN" -H "X-Client-Message-Id: $ID"
# 200 {"success":true,"data":{"id":"...","username":"customer01","email":"...","status":"ACTIVE","roles":["CUSTOMER"],"createdAt":"...","lastLoginAt":"..."},...}
```

## Change password (ticket 0034, ADR 0022)
`POST /api/v1/auth/change-password` lets the signed-in user change their own password. It needs `Authorization: Bearer <access token>` and a JSON body `{ "currentPassword", "newPassword", "confirmNewPassword" }` (new password 8 to 72 UTF-8 bytes; nothing is trimmed; unknown fields such as `userId` are rejected with `400`). Success `200` returns `data.message`, `data.passwordChangedAt` and `data.revokedSessions` (refresh-token families revoked by this call), clears the `refresh_token` cookie (`Max-Age=0`) and sends `Cache-Control: no-store`; **no new token is issued**, so the client must discard its access token and sign in again (the old access token still works for at most 15 minutes). The password hash, the revocation and the `PASSWORD_CHANGED` event are written in one transaction. Errors: `400 VALIDATION_ERROR` (missing field, new password too short or too long), `400 PASSWORD_MISMATCH`, `400 NEW_PASSWORD_SAME_AS_CURRENT`, `401` token codes, `401 INVALID_CURRENT_PASSWORD` (does not count toward the login lockout and never locks the account; frontends must not treat it as an expired token), `403 ACCOUNT_NOT_ACTIVE`, `503`. A user locked by wrong logins (status LOCKED) gets `403 ACCOUNT_NOT_ACTIVE` as well. No rate limiting yet (`429` is deferred).
```shell
ID="customer01-$(date -u +%Y%m%d%H%M%S)000"   # macOS: seconds + 000 for the milliseconds
curl -i -X POST http://127.0.0.1:8081/api/v1/auth/change-password \
  -H "Authorization: Bearer $ACCESS_TOKEN" -H 'Content-Type: application/json' -H "X-Client-Message-Id: $ID" \
  -d '{"currentPassword":"StrongPass123","newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"}'
# 200 {"success":true,"data":{"message":"Đổi mật khẩu thành công","passwordChangedAt":"...","revokedSessions":3},...} + Set-Cookie: refresh_token=; Max-Age=0; ...
```

## List users (ticket 0038, ADR 0024)
`GET /api/v1/users?page&size&keyword&status&role` lists accounts for an ADMIN. It needs `Authorization: Bearer <access token>` whose `perms` claim contains `user:read` (the permission is read from the token, not the database, so a permission change applies once the old token expires, at most 15 minutes). `page` is 0-based (default 0), `size` 1..100 (default 20); `keyword` matches username or email (contains, case-insensitive, trimmed, at most 100 characters after trimming else `400 VALIDATION_ERROR`, `%` `_` `\` are literal); `status` is `ACTIVE|LOCKED|DISABLED` (the `users.status` column) and `role` is `ADMIN|STAFF|CUSTOMER`, exact upper case; a bad value or a non-integer `page`/`size` gives `400 VALIDATION_ERROR`; empty `status`/`role`/`keyword` mean no filter. Order is fixed `createdAt DESC, id DESC` (a client `sort` is ignored). Soft-deleted users never appear; `roles` lists only live roles. `200`: `data.items[{id, username, email, status, roles[], createdAt, lastLoginAt|null}]` and `data.pagination{page,size,totalElements,totalPages,hasNext,hasPrevious}` with `Cache-Control: no-store`; a page past the last one is `200` with `items: []`. `401` token codes, `403 FORBIDDEN` (token without `user:read`), `503` when the database is temporarily unavailable. `429` is deferred (ticket 0036). **Wrong method** on `/api/v1/users` and `/api/v1/users/{id}` (`POST`, `PUT`, ...; since tickets 0040/0042 `PATCH` and `DELETE` on `/users/{id}` have handlers with their own permissions): no token is `401`, a token without `user:read` is `403`, and only with `user:read` is it `405 METHOD_NOT_ALLOWED` with `Allow: GET` on `/users` and `Allow: GET, PATCH, DELETE` on `/users/{id}` (compare as a set) and `Cache-Control: no-store` (nothing is changed). Deeper paths (`/users/{id}/roles`, `/users/x/y`) are never `405`: they stay `401`/`403`.
```shell
ID="admin01-$(date -u +%Y%m%d%H%M%S)000"   # macOS: seconds + 000 for the milliseconds
curl -i "http://127.0.0.1:8081/api/v1/users?page=0&size=20&keyword=customer&status=ACTIVE&role=CUSTOMER" \
  -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN" -H "X-Client-Message-Id: $ID"
# 200 {"success":true,"data":{"items":[{"id":"...","username":"customer01","email":"...","status":"ACTIVE","roles":["CUSTOMER"],"createdAt":"...","lastLoginAt":null}],"pagination":{"page":0,"size":20,"totalElements":1,"totalPages":1,"hasNext":false,"hasPrevious":false}},...}
```

## User detail (ticket 0039, ADR 0025)
`GET /api/v1/users/{id}` shows one account to an ADMIN. It needs `Authorization: Bearer <access token>` whose `perms` claim contains `user:read` (read from the token, not the database), and `X-Client-Message-Id` like every `/api/**`. `{id}` must be a UUID in the standard 8-4-4-4-12 hex form (upper or lower case); anything else is `400 INVALID_UUID`. `200`: `data{id, username, email, status, roles[], createdAt, updatedAt, lastLoginAt|null, passwordChangedAt|null}` with `Cache-Control: no-store`; `LOCKED` and `DISABLED` accounts are still `200` (`status` is the column value); `roles` lists only live roles (`[]` if none). A missing or soft-deleted account is `404 USER_NOT_FOUND`. Error order: `400 CLIENT_MESSAGE_ID_INVALID`, `401` token codes, `403 FORBIDDEN` (token without `user:read`, before the id is checked), `400 INVALID_UUID`, `404`; `503` when the database is temporarily unavailable. No password hash, failed-login counter, lock time, deletion time, version, token or session is ever returned. `429` is deferred (ticket 0036).
```shell
ID="admin01-$(date -u +%Y%m%d%H%M%S)000"   # macOS: seconds + 000 for the milliseconds
curl -i "http://127.0.0.1:8081/api/v1/users/550e8400-e29b-41d4-a716-446655440000" \
  -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN" -H "X-Client-Message-Id: $ID"
# 200 {"success":true,"data":{"id":"550e8400-...","username":"customer01","email":"...","status":"ACTIVE","roles":["CUSTOMER"],"createdAt":"...","updatedAt":"...","lastLoginAt":null,"passwordChangedAt":null},...}
```

## User update (ticket 0040, ADR 0026; v2.0 ticket 0041, ADR 0027)
`PATCH /api/v1/users/{id}` lets an ADMIN change `username`, `email` and/or `status` (`ACTIVE`, `LOCKED`, `DISABLED`, upper case only) of **another** account. It needs `Authorization: Bearer <access token>` whose `perms` claim contains `user:update` (read from the token; independent of `user:read`), `Content-Type: application/json` and `X-Client-Message-Id`. Omitted fields stay as they are; `null`, blank strings, `{}`, an empty body, an array or an unknown field (`roles`, `password`, `id`...) are `400` (`VALIDATION_ERROR`, `INVALID_REQUEST` (also for `{}` and no body), `UNSUPPORTED_FIELD`) and nothing is written (validation is all-or-nothing). `username` matches `^[A-Za-z0-9_.]{4,50}$`, `email` is a valid address of at most 255 characters (both trimmed). Both are unique ignoring case, **including soft-deleted accounts** (`409 USERNAME_ALREADY_EXISTS` / `EMAIL_ALREADY_EXISTS`). `200` returns a compact `data{id, username, email, status, updatedAt, revokedSessions}` with `Cache-Control: no-store` (no `roles`/`createdAt`/`lastLoginAt`/`passwordChangedAt`: call `GET /users/{id}` for those); `revokedSessions` is how many refresh tokens this very request revoked (`0` for a no-op, an username/email-only change, an unlock, or an account with no live token); if nothing actually changes it is still `200` and `updatedAt` is untouched. Moving to `LOCKED`/`DISABLED` revokes every refresh token of the account in the same transaction (access tokens already issued live until they expire, at most 15 minutes); moving to `ACTIVE` resets the failed-login counter and the lock time; a manual `LOCKED` has no `locked_until`, so it never unlocks by itself. Calling it for your own id is `403 SELF_UPDATE_NOT_ALLOWED`; locking or disabling the last active ADMIN is `409 LAST_ACTIVE_ADMIN_PROTECTED`. Error order: `400 CLIENT_MESSAGE_ID_INVALID`, `401` token codes, `403 FORBIDDEN` (before the id and body are looked at), `400 INVALID_UUID`, `404 USER_NOT_FOUND`, `403 SELF_UPDATE_NOT_ALLOWED`, body `400`s, `409` duplicates, `409 LAST_ACTIVE_ADMIN_PROTECTED` (so a bad body sent to your own id is `403` and to an unknown id is `404`; only a valid other user gives the body `400`); `503` when the database is temporarily unavailable. Each real change writes a security event (`USERNAME_CHANGED`, `EMAIL_CHANGED`, `ACCOUNT_LOCKED` with `source=ADMIN_MANUAL`, `ACCOUNT_DISABLED`, `ACCOUNT_ACTIVATED`) in the same transaction. `429` is deferred (ticket 0036).
```shell
ID="admin01-$(date -u +%Y%m%d%H%M%S)000"   # macOS: seconds + 000 for the milliseconds
curl -i -X PATCH "http://127.0.0.1:8081/api/v1/users/550e8400-e29b-41d4-a716-446655440000" \
  -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN" -H "X-Client-Message-Id: $ID" \
  -H "Content-Type: application/json" -d '{"email":"new.mail@example.com","status":"LOCKED"}'
# 200 {"success":true,"data":{"id":"550e8400-...","username":"customer01","email":"new.mail@example.com","status":"LOCKED","updatedAt":"2026-12-29T09:30:00.123Z","revokedSessions":3},"timestamp":"..."}
curl -i -X PATCH "http://127.0.0.1:8081/api/v1/users/550e8400-e29b-41d4-a716-446655440000" \
  -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN" -H "X-Client-Message-Id: $ID" \
  -H "Content-Type: application/json" -d '{}'
# 400 {"success":false,"error":{"code":"INVALID_REQUEST",...},...}
```

## Delete user (ticket 0042, ADR 0028)
`DELETE /api/v1/users/{id}` soft-deletes an account for an ADMIN (`deleted_at` and `updated_at` are set, nothing is physically deleted, `user_roles` stay, the username and email are never reused). It needs `Authorization: Bearer <access token>` whose `perms` claim contains `user:delete` (read from the token; independent of `user:read`/`user:update`; migration `V5` adds the permission and grants it to `ADMIN`, so an ADMIN access token issued before `V5` must be refreshed by logging in again, at most 15 minutes) and `X-Client-Message-Id`. There is no body (a body, if sent, is ignored). `ACTIVE`, `LOCKED` and `DISABLED` accounts can be deleted. `200`: `data{id, deleted:true, deletedAt, revokedSessions}` with `Cache-Control: no-store`; `revokedSessions` is how many refresh tokens this request revoked (`0` when none); no username/email is returned. The account is then absent from `GET /users`, `GET`/`PATCH /users/{id}` give `404`, it cannot log in, and an access token already issued still works until it expires (at most 15 minutes). Error order: `400 CLIENT_MESSAGE_ID_INVALID`, `401` token codes, `403 FORBIDDEN` (before the id is looked at), `400 INVALID_UUID`, `404 USER_NOT_FOUND` (missing, already deleted, or lost the race of two simultaneous deletes), `403 SELF_DELETE_NOT_ALLOWED`, `409 LAST_ACTIVE_ADMIN_PROTECTED` (the target is the last active ADMIN); `503` when the database is temporarily unavailable. One `ACCOUNT_DELETED` security event is written in the same transaction (`metadata`: `source=ADMIN_MANUAL`, `oldStatus`, `deletedAt`, `revokedSessions`). `429` is deferred (ticket 0036).
```shell
ID="admin01-$(date -u +%Y%m%d%H%M%S)000"   # macOS: seconds + 000 for the milliseconds
curl -i -X DELETE "http://127.0.0.1:8081/api/v1/users/550e8400-e29b-41d4-a716-446655440000" \
  -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN" -H "X-Client-Message-Id: $ID"
# 200 {"success":true,"data":{"id":"550e8400-...","deleted":true,"deletedAt":"2026-12-29T02:30:00.123Z","revokedSessions":2},"timestamp":"..."}
# again: 404 USER_NOT_FOUND; your own id: 403 SELF_DELETE_NOT_ALLOWED; the last active ADMIN: 409 LAST_ACTIVE_ADMIN_PROTECTED
```

## List roles (ticket 0043, ADR 0029)
`GET /api/v1/roles` lists every role that is not soft-deleted (system and custom) for an ADMIN, in one array with no pagination or filter (a query string is ignored). It needs `Authorization: Bearer <access token>` whose `perms` claim contains `role:read` (read from the token; independent of `role:manage`; migration `V6` adds the permission and grants it to `ADMIN`, so an ADMIN access token issued before `V6` must be refreshed by logging in again, at most 15 minutes) and `X-Client-Message-Id`. `200`: `data` is an array of `{id, code, name, description (nullable), isSystem, isAssignable, createdAt, updatedAt}` ordered by `createdAt` then `code`; `[]` when there are none; `Cache-Control: no-store`. `isAssignable` is returned as stored (the seeded `ADMIN` role is `true`). Errors: `400 CLIENT_MESSAGE_ID_INVALID`, `401` token codes, `403 FORBIDDEN` (no `role:read`: STAFF, CUSTOMER), `405 METHOD_NOT_ALLOWED` with `Allow: GET, POST` for any other method (after 401 and 403; `POST` is create role, below), `500`/`503` when the database fails. `429` is deferred (ticket 0036).
```shell
ID="admin01-$(date -u +%Y%m%d%H%M%S)000"   # macOS: seconds + 000 for the milliseconds
curl -i "http://127.0.0.1:8081/api/v1/roles" -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN" -H "X-Client-Message-Id: $ID"
# 200 {"success":true,"data":[{"id":"...","code":"ADMIN","name":"Quản trị viên","description":"...","isSystem":true,"isAssignable":true,"createdAt":"...","updatedAt":"..."}, ...],"timestamp":"..."}
# STAFF/CUSTOMER token: 403 FORBIDDEN; PUT/PATCH/DELETE /api/v1/roles with an ADMIN token: 405 METHOD_NOT_ALLOWED, Allow: GET, POST
```

## Create role (ticket 0044, ADR 0030)
`POST /api/v1/roles` creates a custom role for an ADMIN (`is_system=false`, `is_assignable=true`, no permissions yet). It needs `Authorization: Bearer <access token>` whose `perms` claim contains `role:manage` (read from the token; independent of `role:read`), `Content-Type: application/json` and `X-Client-Message-Id`. Body `{code, name, description?}`: `code` is trimmed, upper-cased and must match `^[A-Z0-9_]{4,50}$`; `name` trimmed, 1-100; `description` trimmed, blank becomes `null`, at most 255. Any other field (`isSystem`, `isAssignable`, `permissions`, `id`, ...) is `400 UNSUPPORTED_FIELD`; no/unreadable body is `400 INVALID_REQUEST`; `{}` or a bad value/type is `400 VALIDATION_ERROR`. A `code` that is already used, was soft-deleted or belongs to a system role (case-insensitive) is `409 ROLE_CODE_ALREADY_EXISTS` (migration `V7` adds the unique index on `upper(code)`; two simultaneous requests give one `201` and one `409`). `201`: `data` is the same `RoleResponse` as `GET /roles`, header `Location: /api/v1/roles/{id}` and `Cache-Control: no-store`; one `ROLE_CREATED` security event is written in the same transaction. Error order: `400 CLIENT_MESSAGE_ID_INVALID`, `401` token codes, `403 FORBIDDEN`, body `400`s, `409`; other methods on `/roles` are `405` with `Allow: GET, POST`. `429` is deferred (ticket 0036).
```shell
ID="admin01-$(date -u +%Y%m%d%H%M%S)000"
curl -i -X POST "http://127.0.0.1:8081/api/v1/roles" -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN" \
  -H "X-Client-Message-Id: $ID" -H "Content-Type: application/json" \
  -d '{"code":"order_manager","name":"Order Manager","description":"Manage customer orders"}'
# 201 Location: /api/v1/roles/<id>  {"success":true,"data":{"id":"...","code":"ORDER_MANAGER","name":"Order Manager",...,"isSystem":false,"isAssignable":true,...},...}
# same code again: 409 ROLE_CODE_ALREADY_EXISTS; STAFF/CUSTOMER token: 403 FORBIDDEN; extra field isSystem: 400 UNSUPPORTED_FIELD
```

## Update role (ticket 0045, ADR 0031)
`PATCH /api/v1/roles/{id}` edits `name`, `description` and `isAssignable` of a custom role for an ADMIN (system roles ADMIN/STAFF/CUSTOMER and `code` are immutable). It needs `Authorization: Bearer <access token>` whose `perms` claim contains `role:manage`, `Content-Type: application/json` and `X-Client-Message-Id`. Absent fields keep their value; `description: null` (or blank) clears it; sending the current values is a no-op (`200`, nothing written, no audit). A real change bumps `updated_at` and `version` (migration V8) and writes one `ROLE_UPDATED` audit event in the same transaction; two concurrent edits cannot overwrite each other (the loser gets `409 ROLE_UPDATE_CONFLICT`).
```shell
ID="admin01-$(date -u +%Y%m%d%H%M%S)000"
curl -i -X PATCH "http://127.0.0.1:8081/api/v1/roles/$ROLE_ID" -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN" \
  -H "X-Client-Message-Id: $ID" -H "Content-Type: application/json" \
  -d '{"name":"Order Supervisor","description":null,"isAssignable":false}'
# 200 {"success":true,"data":{"id":"...","code":"ORDER_MANAGER","name":"Order Supervisor","description":null,...,"isAssignable":false,...},...}
# system role: 403 SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED; unknown id: 404 ROLE_NOT_FOUND; bad id: 400 INVALID_UUID; {} : 400 INVALID_REQUEST;
# field "code": 400 UNSUPPORTED_FIELD; STAFF/CUSTOMER token: 403 FORBIDDEN; GET/POST/PUT /roles/{id}: 405 Allow: PATCH, DELETE
```

## Delete role (ticket 0046, ADR 0032)
`DELETE /api/v1/roles/{id}` soft-deletes a custom role for an ADMIN (system roles ADMIN/STAFF/CUSTOMER cannot be deleted, even when nobody holds them). It needs `Authorization: Bearer <access token>` whose `perms` claim contains `role:manage` and `X-Client-Message-Id`; the request has **no body** (any byte, even `{}`, is `400 INVALID_REQUEST`). It is refused with `409 ROLE_IN_USE` while any non-deleted user still holds the role (any user status). On success the role gets `deleted_at`/`updated_at` and `version + 1`, its active `role_permissions` are soft-deleted, `user_roles` and `permissions` are untouched, and one `ROLE_DELETED` audit event is written in the same transaction. The role code stays reserved (creating it again is `409 ROLE_CODE_ALREADY_EXISTS`); there is no restore. A second delete is `404 ROLE_NOT_FOUND`; a lock wait longer than 3 s is `409 ROLE_DELETE_CONFLICT`.
```shell
ID="admin01-$(date -u +%Y%m%d%H%M%S)000"
curl -i -X DELETE "http://127.0.0.1:8081/api/v1/roles/$ROLE_ID" -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN" -H "X-Client-Message-Id: $ID"
# 200 {"success":true,"data":{"id":"...","deleted":true,"deletedAt":"2027-01-02T03:04:05.678Z"},...}
# held by a user: 409 ROLE_IN_USE; ADMIN/STAFF/CUSTOMER role: 403 SYSTEM_ROLE_DELETION_NOT_ALLOWED; unknown or already deleted: 404 ROLE_NOT_FOUND;
# bad id: 400 INVALID_UUID; with a body: 400 INVALID_REQUEST; STAFF/CUSTOMER token: 403 FORBIDDEN; DELETE /roles (no id): 405 Allow: GET, POST
```

## Logging and request correlation (ADR 0018)
Logs go to the **console** through Log4j2 (code uses Lombok `@Log4j2`; there is no Logback). One line looks like:

```
2026-12-23T07:21:20.532Z INFO  [3f2a9c1e-7b1d-4e0a-9a52-0c1d6f7e8a90] [anonymous-20261223072120105] c.s.common.logging.CorrelationFilter - POST /api/v1/auth/register -> 201 in 142 ms
```
Fields: UTC time, level, `[requestId]`, `[clientMessageId]`, logger, message, and ` userId=<uuid>` at the end of the line once a login has succeeded in that request. **Every line inside a request has both ids**: `clientMessageId` is the value the client sent, or `invalid-<requestId>` on the one request the server rejected for a missing/bad id. Outside a request (startup, shutdown, threads without MDC, `/actuator`, CORS preflight without an id) the line shows `[-] [system]`, e.g. `... INFO  [-] [system] com.shopsphere.ShopSphereApplication - Started ShopSphereApplication in 2.177 seconds`.

- **`X-Client-Message-Id` is required** on every `/api/**` request (except `OPTIONS` preflight). The **client generates it**: `<prefix>-<yyyyMMddHHmmssSSS in UTC>`, where `<prefix>` is the signed-in user's `username` or `anonymous` before login (register, login). Regex `[A-Za-z0-9_.]{1,50}-[0-9]{17}` **and** the 17 digits must be a real calendar date/time (month 13, day 32, hour 25, 30 Feb ... are rejected; years 0000-9999 are accepted, no clock-skew check). A missing, repeated or malformed header gets **`400` `CLIENT_MESSAGE_ID_INVALID`** (standard error envelope) before authentication, so a request without the id to a protected endpoint is `400`, not `401`; the server never generates an id and never echoes the bad value. For a request whose `Origin` is allowed by the existing CORS config, this `400` also carries `Access-Control-Allow-Origin`, `Vary: Origin` and `Access-Control-Expose-Headers`, so the browser can read the error body; an unknown origin gets no CORS headers. `/actuator/**` and CORS preflight do not need it.
  ```shell
  # shell: <prefix>-<UTC time with milliseconds> (macOS date has no %N, GNU date does)
  ID="anonymous-$(date -u +%Y%m%d%H%M%S)$(printf '%03d' $(( $(date +%s) % 1000 )))"   # portable: millis part is a placeholder
  ID="anonymous-$(date -u +%Y%m%d%H%M%S%3N)"                                           # GNU/Linux
  curl -i -X POST http://127.0.0.1:8081/api/v1/auth/register \
    -H 'Content-Type: application/json' -H "X-Client-Message-Id: $ID" \
    -d '{"username":"customer01","email":"customer01@example.com","password":"StrongPass123","confirmPassword":"StrongPass123","fullName":"Nguyen Van A","phone":"0912345678"}'
  ```
  ```javascript
  // browser / Node: `${username ?? 'anonymous'}-${yyyyMMddHHmmssSSS in UTC}`
  const clientMessageId = (username) =>
    `${username ?? 'anonymous'}-${new Date().toISOString().replace(/\D/g, '').slice(0, 17)}`; // 2026-12-23T07:19:04.105Z -> 20261223071904105
  ```
- **Every response** carries the server-generated **`X-Request-Id`** (a UUID, also on 400/401/403/404/405/409/500; a client-sent `X-Request-Id` is ignored) and, when the id was valid, **`X-Client-Message-Id`** echoing it (the `400` for a bad id has no `X-Client-Message-Id`). To trace a user report grep for the id the client sent (match the bracketed field so `customer01-...105` does not also match a longer id):
  - `grep '\[customer01-20261223071904105\]' app.log` lists every line of that request (access line, business line, warnings).
  - a rejected request: take `X-Request-Id` from the response and `grep '<uuid>' app.log`; its lines carry the temporary id `invalid-<requestId>` (one warning with the reason and length, never the value, then the access line).
  - the same `clientMessageId` can appear on several calls (client retries); tell them apart by `requestId`.
  - **ELK:** index `requestId` and `clientMessageId` as separate keyword fields, and split `clientMessageId` into `clientPrefix` (before the last `-`) and `clientTime` (the 17 digits) to filter by user or time. The prefix is **not** an identity (a client can send anyone's name); trusted per-user filtering needs `userId` from the token (later slice). The username is in every log line and response header, so log access and retention must be controlled like personal data (`ops`).
- The id is echoed in the response header, put on every log line of the request and recorded in the `USER_REGISTERED` event `metadata` (`{"role":"CUSTOMER","clientMessageId":"anonymous-20261223071904105"}`; never `requestId`). Browsers can read both response headers (CORS exposes them) and may send the request header (CORS allows it).
- **One access line per request** at `INFO` (method, path without query string, status, milliseconds); `/actuator/health` is logged at `DEBUG` only. Business events: `INFO` (e.g. registration with `userId` only), `WARN` for business/validation errors (error code and field names only), `ERROR` with stack trace for unexpected errors.
- **Levels:** `com.shopsphere` = `INFO`, everything else `WARN`; `dev` profile uses `DEBUG` for `com.shopsphere`. Override with e.g. `LOGGING_LEVEL_COM_SHOPSPHERE=WARN` (no access lines) or `DEBUG`. The `test` profile prints only `WARN`+ to the console.
- **Never logged:** passwords, hashes, tokens, query strings, bodies, email, phone, full name. The Hibernate `SqlExceptionHelper` logger is off because it prints the duplicate value.
- Writing a test that asserts on logs: use `com.shopsphere.support.LogCapture` (Log4j2 appender).
