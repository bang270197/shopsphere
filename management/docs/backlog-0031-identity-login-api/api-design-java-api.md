# API design — Identity: đăng nhập `POST /api/v1/auth/login` (java-api)

**Ticket:** [backlog/0031-identity-login-api.md](../../backlog/0031-identity-login-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-24
**Compatibility:** new (endpoint mới). Thay đổi cấu hình/biến môi trường: `JWT_EXPIRATION_MINUTES` mặc định 60 → 15; thêm `REFRESH_TOKEN_EXPIRATION_DAYS`, `REFRESH_COOKIE_SECURE`; CORS bật `allowCredentials`. Không có migration.

> **Cập nhật hợp đồng (ticket 0035, ADR 0023): Login v2.0 — BREAKING.** Body login có thêm hai trường **bắt buộc** `captchaId` (UUID từ `POST /api/v1/auth/captcha`) và `captchaAnswer`. CAPTCHA được kiểm và tiêu thụ **trước** khi tra user: thiếu/sai định dạng → `400 CAPTCHA_REQUIRED`; sai/hết hạn/đã dùng/không tồn tại → `400 CAPTCHA_INVALID`; store lỗi → `503`. CAPTCHA sai không tăng `failed_login_attempts`, không khóa, không ghi sự kiện. Bảng trường và bảng lỗi bên dưới là hợp đồng **v1.0** của ticket 0031; chi tiết v2.0 ở [api-design 0035](../backlog-0035-identity-captcha/api-design-java-api.md).

## Overview
Đăng nhập bằng `identifier` (username hoặc email) + `password`. Phục vụ UC-1..UC-5. Hợp đồng chốt ở [ADR 0019](../../decisions/0019-login-api-contract.md) (thắng khi mâu thuẫn với `design-login.md`).

## Endpoints

### `POST /api/v1/auth/login`
- **Auth:** công khai (`SecurityConfig` mở đúng phương thức POST và đường dẫn này; GET/đường dẫn khác vẫn 401).
- **Header bắt buộc:** `Content-Type: application/json`, `X-Client-Message-Id: <tiền tố>-<yyyyMMddHHmmssSSS UTC>` (thiếu/sai → `400 CLIENT_MESSAGE_ID_INVALID`).
- **Request body (JSON chặt, trường lạ bị từ chối):**

| Trường | Kiểu | Bắt buộc | Ràng buộc |
|---|---|---|---|
| `identifier` | string | có | cắt khoảng trắng (Unicode) hai đầu; 1–255 ký tự; không NUL/surrogate lẻ; không phân biệt hoa/thường khi tra |
| `password` | string | có | không cắt, không chuẩn hóa; >= 8 ký tự; <= 72 byte UTF-8; không NUL/surrogate lẻ |

- **Response `200`:**
```json
{ "success": true,
  "data": { "accessToken": "<jwt>", "tokenType": "Bearer", "expiresIn": 900,
            "user": { "id": "<uuid>", "username": "customer01", "email": "customer01@example.com",
                      "status": "ACTIVE", "roles": ["CUSTOMER"] } },
  "timestamp": "2026-12-24T01:30:00.000Z" }
```
  Header: `Set-Cookie: refresh_token=<43 ký tự base64url>; Max-Age=604800; Expires=...; Path=/api/v1/auth; HttpOnly; SameSite=Lax` (+ `; Secure` khi `REFRESH_COOKIE_SECURE=true`). Không `Domain`. Refresh token, hash, bộ đếm, `lockedUntil`, `deleted_at`, họ tên, số điện thoại **không** có trong JSON.
- **Access token:** HS256, header `{"alg":"HS256","typ":"JWT"}`, claims đúng bộ: `sub` (userId), `iss`=`shopsphere`, `aud`=`shopsphere-api` (mảng một phần tử khi giải mã), `iat`, `exp` (= `iat` + 900 s), `jti` (UUID), `roles` (mã vai trò, sắp xếp), `perms` (mã quyền, sắp xếp). Cấu hình: `app.jwt.{secret,issuer,audience,access-minutes}`.
- **Lỗi** (dạng bao ADR 0015, thông điệp tiếng Việt):

| HTTP | `error.code` | Khi nào |
|---|---|---|
| 400 | `VALIDATION_ERROR` + `details` theo trường (`IDENTIFIER_INVALID`, `PASSWORD_TOO_SHORT`, `PASSWORD_TOO_LONG`, `PASSWORD_INVALID`, `FIELD_REQUIRED`) | dữ liệu sai, JSON sai, trường lạ; không tính bộ đếm, không sự kiện |
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai header tương quan |
| 401 | `INVALID_CREDENTIALS` | không có user, sai mật khẩu, xóa mềm, `DISABLED`, khóa tay, đang khóa mà sai mật khẩu |
| 423 | `ACCOUNT_TEMPORARILY_LOCKED` | khóa tạm còn hạn và **đúng** mật khẩu; không có `lockedUntil` |
| 429 | `TOO_MANY_REQUESTS` | khai báo sẵn, **chưa dùng** (rate limiting tách ticket) |
| 500 | `INTERNAL_SERVER_ERROR` | lỗi bất ngờ, không lộ chi tiết |
| 503 | `SERVICE_UNAVAILABLE` | DB tạm thời không dùng được (mất kết nối, timeout, lỗi khóa dòng tạm thời) |

- **Side effects:** transaction ngắn: cập nhật `users` (bộ đếm, trạng thái, `last_login_at`), ghi `user_security_events`, và khi thành công 1 dòng `refresh_tokens`. Không idempotent (mỗi lần thành công một family mới).
- **CORS:** `Allow-Credentials: true` và `Allow-Origin` đúng origin trong `CORS_ALLOWED_ORIGINS` (không `*`), trên cả 200/400/401/423 và 400 của `CorrelationFilter`; origin lạ không có header CORS.

### Ma trận trạng thái (sau khi khóa dòng)
| Trạng thái | Mật khẩu | Kết quả | Bộ đếm / trạng thái | Sự kiện |
|---|---|---|---|---|
| không tồn tại / xóa mềm | bất kỳ | 401 | — | không có (xóa mềm cũng không) |
| `DISABLED` | bất kỳ | 401 | không đổi, không mở | `LOGIN_FAILED` (reason `DISABLED`) |
| `ACTIVE` | đúng | 200 | bộ đếm 0, `last_login_at` | `LOGIN_SUCCESS` |
| `ACTIVE` | sai, lần 1–4 | 401 | +1 | `LOGIN_FAILED` (`BAD_PASSWORD`, `failedAttempts`) |
| `ACTIVE` | sai, lần 5 | 401 | `LOCKED`, `locked_until=now+15'`, bộ đếm 5 | `LOGIN_FAILED` + `ACCOUNT_LOCKED` |
| `LOCKED` còn hạn | đúng | 423 | không đổi | `LOGIN_FAILED` (`LOCKED`) |
| `LOCKED` còn hạn | sai | 401 | không đổi, không kéo dài | `LOGIN_FAILED` (`BAD_PASSWORD`) |
| `LOCKED` `locked_until <= now` | đúng | 200 | mở khóa, rồi như `ACTIVE` đúng | `ACCOUNT_UNLOCKED` + `LOGIN_SUCCESS` |
| `LOCKED` `locked_until <= now` | sai | 401 | mở khóa, bộ đếm 1 | `ACCOUNT_UNLOCKED` + `LOGIN_FAILED` |
| `LOCKED` không có `locked_until` (ADMIN khóa tay) | bất kỳ | 401 | không đổi | `LOGIN_FAILED` (`LOCKED` nếu đúng mật khẩu, `BAD_PASSWORD` nếu sai) |

## Sequence diagram
```mermaid
sequenceDiagram
  actor U as Client
  participant F as CorrelationFilter/Security
  participant C as AuthController
  participant S as AuthLoginService
  participant W as LoginWriter (tx)
  participant D as Postgres
  U->>F: POST /api/v1/auth/login (X-Client-Message-Id)
  F->>C: hợp lệ, permitAll
  C->>C: @Valid LoginRequest (400 nếu sai)
  C->>S: login(request, client)
  S->>D: findByIdentifier (không khóa)
  alt không tìm thấy
    S->>S: BCrypt giả
    S-->>C: INVALID_CREDENTIALS
  else tìm thấy
    S->>S: BCrypt thật (ngoài transaction)
    S->>W: apply(userId, matches, client)
    W->>D: BEGIN; SELECT ... FOR UPDATE
    W->>W: DISABLED? unlockIfExpired? khóa? đếm?
    W->>D: UPDATE users, INSERT events, (INSERT refresh_tokens)
    W->>D: COMMIT
    W-->>S: LoginOutcome (SUCCESS / INVALID / LOCKED)
    S->>S: SUCCESS: JwtTokenService.issue
  end
  S-->>C: LoginResult hoặc ApiException
  C-->>U: 200 + Set-Cookie, hoặc 401/423 dạng bao
```

## Data model
Không migration (V1–V4 nguyên vẹn). Dùng: `identity.users` (`failed_login_attempts`, `locked_until`, `status`, `last_login_at`), `identity.refresh_tokens` (V3: `token_hash` SHA-256 hex 64, `family_id` mới mỗi lần đăng nhập, `expires_at` = +7 ngày, `ip_address` <= 45, `user_agent` <= 500), `identity.user_security_events` (`metadata` jsonb: `reason`, `failedAttempts`, `lockMinutes`, `clientMessageId`; IP lấy `getRemoteAddr()`). Truy vấn mới: `UserRepository.findByIdentifier` (`LOWER(username)` hoặc `LOWER(email)`, xóa mềm do `@SQLRestriction`), `findByIdForUpdate` (`PESSIMISTIC_WRITE`), `RoleRepository.findEffectiveCodesByUserId`.

## Error model
Dùng chung dạng bao ADR 0015. `ErrorCode` mới: `INVALID_CREDENTIALS`, `ACCOUNT_TEMPORARILY_LOCKED`, `TOO_MANY_REQUESTS`, `SERVICE_UNAVAILABLE`, `IDENTIFIER_INVALID` (mã trường). `INVALID_CREDENTIALS` đặt sau `UNAUTHORIZED` để lỗi 401 của framework vẫn ra `UNAUTHORIZED`.

## Third-party integrations
N/A (Nimbus JOSE qua `spring-security-oauth2-jose` chỉ là thư viện ký JWT trong tiến trình).

## Traceability — use case → operation → test
| Use case | Test case | Test |
|---|---|---|
| UC-1 | TC-10..12, 28..32, 34, 36, 52 | `LoginApiIntegrationTest` (`loginWithUsernameSucceedsWithContractShape`, `identifierIsCaseInsensitiveAndTrimmed`, `accessTokenIsAValidHs256Jwt`, `rolesAndPermsComeFromTheDatabase`, `refreshCookieHasRequiredAttributes`, `successInsertsExactlyOneHashedRefreshTokenRow`, `registeredAccountCanLoginImmediately`); `LoginCookieSecureIntegrationTest`; `JwtTokenServiceTest`; `RefreshTokenServiceTest` |
| UC-2 | TC-13..18, 33, 37 | `wrongPasswordIs401`, `unknownAccountIsIndistinguishableFromWrongPassword`, `softDeletedAccountIs401`, `disabledAccountIs401AndNeverUnlocks`, `unknownUserStillRunsOneBcryptAndTimingIsSimilar`, `failuresNeverCreateRefreshTokensOrCookies`; `AuthLoginServiceTest` |
| UC-3 | TC-19..22, 40, 43 | `fiveFailuresLockTheAccountForFifteenMinutes`, `lockedAccountWith*`, `twentyConcurrentWrongPasswordsLockExactlyOnce`; `LoginWriterTest` |
| UC-4 | TC-23..27, 41 | `afterLockExpires*`, `boundaryAtLockedUntilIsInclusive`, `concurrentRequestsAtExpiryUnlockExactlyOnce`; `UserLoginPolicyTest` |
| UC-5 | TC-01..09, 17 | `missingFieldsAre400WithDetails`, `blankIdentifierIs400`, `passwordOver72BytesIs400AndNeverTruncated`, `malformedAndUnknownJsonIs400`, `missingOrBadClientMessageIdIs400AndNothingProcessed`, `validationFailuresNeverTouchCounterEventsOrBcrypt`; `LoginRequestTest` |
| An toàn chung | TC-35, 38, 39, 42, 44..51 | `JwtSecretStartupTest`, `JwtSecretGuardTest`, `logsNeverContainSecretsOrIdentifiers`, `logLinesCarryCorrelationAndUserIdOnlyAfterSuccess`, `onlyPostLoginIsOpen`, `corsAllowsCredentialsForConfiguredOriginOnly`, `acceptHeaderIsIgnored`, `veryLongUserAgentIsTruncated`, `infrastructureFailuresAre503Or500WithoutLeaks`, `forgedForwardedForIsIgnored`; ArchUnit (`ControllerRulesTest`, `LoggingRulesTest`, `UserHardDeleteRuleTest`) |

## Compatibility & migration
- Cấu hình: `JWT_EXPIRATION_MINUTES` mặc định 60 → 15 (tên giữ nguyên, bind vào `app.jwt.access-minutes`); thêm `REFRESH_TOKEN_EXPIRATION_DAYS` (7), `REFRESH_COOKIE_SECURE` (false). `JWT_SECRET` >= 32 byte bắt buộc ở mọi profile trừ `test` (dev có khóa mặc định cục bộ dài hơn placeholder; prod từ chối mọi giá trị bắt đầu bằng `CHANGE_ME_LOCAL_ONLY`).
- Frontend: gửi `credentials: "include"`; form một ô `identifier`.
- Log: dòng log có thêm hậu tố ` userId=<uuid>` khi đã xác thực (`%notEmpty`); các dòng không có `userId` giữ nguyên.
- Rollback: gỡ đường dẫn khỏi `SecurityConfig`; không có thay đổi schema.

## Assumptions & open questions
- Khóa tay của ADMIN (không có `locked_until`) → 401 chung, không 423. Cần Owner xác nhận ở lát quản trị.
- `User.recordLoginFailure` (ticket 0027) giữ nguyên hành vi cũ (reset bộ đếm khi khóa, không đổi `status`); API đăng nhập dùng method mới `recordFailedAttempt` (giữ bộ đếm = 5, `status=LOCKED`) vì ADR 0019/TC-20/TC-40 đòi vậy. Hai method cùng tồn tại; method cũ chưa có nơi dùng.
- Request tới origin lạ (có header `Origin`) bị `CorsFilter` của Spring trả 403 thân thô (hành vi sẵn có, như đăng ký).
- Chưa có rate limiting (ADR 0019 điểm 15). Mật khẩu ngắn hơn 8 ký tự → 400 lộ chính sách độ dài (điểm 13).

## Verification
Xem mục Outcome của ticket / báo cáo của agent: `sh ./mvnw -B clean verify`, `curl` thật trên Postgres 16, `psql`.
