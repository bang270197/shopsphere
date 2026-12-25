# QA report — backlog 0033 (`GET /api/v1/auth/me`)

Ticket: [backlog/0033-identity-auth-me-api.md](../../backlog/0033-identity-auth-me-api.md)
**Verdict:** PASS
Date: 2026-12-25 · Tester: `qa` (independent, black-box, fake data only)

**Environment.** Spring Boot jar built from an rsync copy of `../backend` (profile `dev`, port 18093) against Postgres 16-alpine in container `qa33-pg` (port 15533, Flyway V1–V4 applied by the app), `psql` via `docker exec`. Real HTTP via Python `http.client` (scripts in `qa-evidence/`). Forged JWTs signed with the dev secret. Pre-existing `qa32-pg` and the java process on 18081 were not touched; app, container and rsync copies cleaned up (scratchpad copies left).

**Counts:** 26 passed / 0 failed / 0 blocked (ME-01..26), plus 1 non-blocking finding (QA-01 below).

## Builds
| Check | Result |
|---|---|
| `sh ./mvnw -B clean verify` x3 (rsync copy) | run1/2/3: `Tests run: 967, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS each (`ModuleBoundaryTest` 3/3). Evidence `verify{1,2,3}-summary.txt` |
| `git diff` / `git status` on `backend/src/main/resources/db` (V1–V4) | empty |

## Results
| ID | Status | Evidence | Notes |
|---|---|---|---|
| ME-01 | PASS | run1.out | 200, exactly keys `id,username,email,status,roles,createdAt,lastLoginAt`; `Cache-Control: no-store`; `timestamp` ISO UTC `Z`; id/createdAt match DB |
| ME-02 | PASS | run1.out | no header, `Basic`, `Bearer`, `Bearer ` -> 401 `MISSING_ACCESS_TOKEN`. (lowercase `bearer <jwt>` is accepted = 200; RFC-valid, observation) |
| ME-03 | PASS | run1.out | wrong secret, tampered payload, `alg:none` (2 variants), garbage x2, HS512 with right key, truncated/empty signature -> 401 `INVALID_ACCESS_TOKEN` |
| ME-04 | PASS | run1.out | exp 1000s and 2s ago -> `ACCESS_TOKEN_EXPIRED` (no clock skew). Fixed-clock variant is covered by the 967 unit/integration tests. Future `nbf` -> `INVALID_ACCESS_TOKEN` |
| ME-05 | PASS | run1.out | wrong/missing `iss`, wrong/missing `aud` -> `INVALID_ACCESS_TOKEN`; `aud` array containing the right value -> 200 |
| ME-06 | PASS | run1.out | missing sub, non-UUID, no-hyphen UUID, numeric, leading space, SQL-injection string, missing exp -> `INVALID_ACCESS_TOKEN` |
| ME-07 | PASS | run1.out | real refresh token (opaque) in Bearer, JWT without `roles`, JWT without `perms` -> `UNSUPPORTED_TOKEN_TYPE` |
| ME-08 | PASS | run1.out | random UUID and nil UUID -> 401 `INVALID_ACCESS_TOKEN` (not 404) |
| ME-09 | PASS | run1.out | status LOCKED (psql) -> 403 `ACCOUNT_NOT_ACTIVE`, Vietnamese message |
| ME-10 | PASS | run1.out | DISABLED -> 403 |
| ME-11 | PASS | run1.out | `deleted_at` set with status ACTIVE/LOCKED/DISABLED -> 403; restoring -> 200 |
| ME-12 | PASS | run1.out | `locked_until` future + 5 failed attempts, ACTIVE -> `/me` 200 with no lock fields; login at the same time -> 423 |
| ME-13 | PASS | run1.out | same JWT: `["CUSTOMER"]` -> after psql insert STAFF `["CUSTOMER","STAFF"]`; JWT claim still `["CUSTOMER"]` (ignored) |
| ME-14 | PASS | run1.out | revoked `user_roles.deleted_at` and soft-deleted role (ADMIN) both vanish from `roles`; restoring role brings it back |
| ME-15 | PASS | run1.out | all roles revoked -> `roles: []` |
| ME-16 | PASS | run1.out | `["ADMIN","CUSTOMER","STAFF"]` sorted by code |
| ME-17 | PASS | run1.out | never logged in (DB `last_login_at` NULL) -> `"lastLoginAt":null` present |
| ME-18 | PASS | run1.out | after real login equals DB value to the millisecond |
| ME-19 | PASS | run1.out | body scan for password/hash/failed/locked/deleted/version/permission/perms/token: 0 hits; access token string not echoed; no fullName/phone either |
| ME-20 | PASS | run1.out | `?userId=&id=` other user, headers `X-User-Id` etc., GET body userId -> still the `sub` user |
| ME-21 | PASS (with finding QA-01) | run3.out, run4.out | DB container stopped -> 503 `SERVICE_UNAVAILABLE` (after Hikari 30 s connection timeout) on `/me` and logout, recovers within 2 s of DB restart; invalid/expired tokens still 401 while DB is down. Forced SQL error (renamed column) -> 500 `INTERNAL_SERVER_ERROR`. No SQL, host, stack or class in any response |
| ME-22 | PASS | run1.out | missing, malformed, invalid-date X-Client-Message-Id -> 400 `CLIENT_MESSAGE_ID_INVALID`, also when Authorization is missing (400 before 401) |
| ME-23 | PASS | run1.out | 401 (missing/invalid/expired/unsupported) and 403: one identical envelope shape `{success,error{code,message,details},timestamp}`, JSON, Vietnamese message, `Cache-Control: no-store` |
| ME-24 | PASS | run1.out | POST/PUT/DELETE/PATCH/OPTIONS/HEAD with a valid token -> 401 `UNAUTHORIZED` (never 200; 401 rather than 405, as dev noted) |
| ME-25 | PASS | run1.out, run2.out, verify summaries | register 201/409/400, login 200/401/423, logout 200 (refresh tokens revoked: 0 active in DB), logout without token 401, logout for a LOCKED user still 200 (ADR 0021), `/me` after logout 200 (access token valid by design) and 403 when LOCKED; other GET/POST paths, `/me/`, `/me/x`, `/ME`, `/me.json`, `//me` all 401; ArchUnit/ModuleBoundary green in 3 builds |
| ME-26 | PASS | app-log-run*-filtered.txt | app log: 0 occurrences of `eyJ`, `example.test` emails, `Bearer `, test password, refresh token. `/me` success line carries `userId=`; 0 `CorrelationFilter`/`BearerAuthenticationFilter`/`GlobalExceptionHandler` lines carry a leaked `userId` (MDC cleared; also after 403 and 500 paths) |

## Mutation checks (copy only)
In the rsync copy, `CurrentUserReader` was changed three ways; `AuthMeApiIntegrationTest` + `CurrentUserReaderTest` failed each time (killed): drop the `deleted_at` check (2 failures), allow LOCKED (2 failures), return `FORBIDDEN` instead of `ACCOUNT_NOT_ACTIVE` (4 failures). Copy restored.

## Findings (non-blocking)
- **QA-01 (low): first `/me` after a DB restart can return 500 instead of 503.** Steps: warm `/me` (pooled connection), `docker stop qa33-pg`, call `/me`. Actual: first call 500 `INTERNAL_SERVER_ERROR` (log: `JpaSystemException ... FATAL: terminating connection due to administrator command`), no `AuthCurrentUserService` 503 mapping because that exception is not in `CannotCreateTransactionException | DataAccessResourceFailureException | TransientDataAccessException`. Subsequent calls: 503 after 30 s. Expected for "DB temporarily unavailable": 503. Envelope and absence of detail leak are correct. Same catch list is copied from login/logout (0031/0032), so it is an inherited gap; suggest widening the mapping (e.g. `JpaSystemException`/SQLState 57P01, 08xxx) for all three in one follow-up ticket. Evidence run4.out, app-log-run2-filtered.txt.
- **QA-02 (info):** 403 `ACCOUNT_NOT_ACTIVE` log line (GlobalExceptionHandler) carries no `userId` because the controller clears the MDC in `finally` before the handler logs; the 503/ERROR lines from the service do carry it. Consider this for audit usefulness only.
- **QA-03 (info):** valid-token POST/PUT/DELETE to `/auth/me` gives 401 `UNAUTHORIZED` ("log in") not 405, which may mislead a client; accepted by ME-24.

## Not verified
- Fixed-clock expiry at exact boundary (relied on the integration tests; black-box used real clock with 2 s margin).
- `Retry-After` or 429 (out of scope). Production profile / secrets guard. Load/concurrency.
- 500 caused by a DB trigger was substituted by renaming columns (equivalent SQL failure).

## Evidence files (`qa-evidence/`)
`qa.py`, `run1.py`..`run4.py` (scripts), `run1.out`..`run4.out` (responses, tokens redacted), `verify{1,2,3}-summary.txt`, `app-log-run{1,2}-filtered.txt`.
