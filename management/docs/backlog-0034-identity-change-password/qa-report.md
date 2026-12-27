# QA report — backlog 0034 `POST /api/v1/auth/change-password`

**Ticket:** [backlog/0034-identity-change-password-api.md](../../backlog/0034-identity-change-password-api.md)
**Verdict:** PASS
**Date:** 2026-12-25 · **Verifier:** qa (independent, black-box)
**Environment:** jar built from an rsync copy of `../backend` (scratchpad), profile `dev`, ports 18094 (default cookie) and 18095 (`REFRESH_COOKIE_SECURE=true`), Postgres 16.16 in container `qa34-pg` (port 55444), verification with `psql` via `docker exec`. Fake data only. Product code, V1-V4 and git untouched. Containers/processes started by QA were removed; `qa32-pg` and the java process on 18081 were not touched.

**Counts (TC-01..32 + QA), after re-verification 2026-12-25:** 32 passed / 0 failed / 0 blocked (CP-23 PASS with accepted finding); QA-01 resolved by Owner decision; QA-03 accepted shared defect. Original run (superseded): 31 passed / 1 failed.

## Why FAIL (original run, superseded by the Re-verification section: Owner accepted CP-23)
CP-23 only partly holds: when the DB is stopped abruptly while the pool still holds connections, the **first** request gets `500 INTERNAL_SERVER_ERROR` ("Unable to rollback against JDBC Connection" wrapped in `JpaSystemException`, not caught by the 503 mapping in `AuthChangePasswordService`). Once the pool has noticed (or after ~20 s), every request returns `503 SERVICE_UNAVAILABLE` after the 30 s Hikari wait, no leak. The identical behaviour reproduces on `/me`, `/login` and `/logout` (pre-existing, shared pattern, not a regression of 0034), but the TC as written ("stop the DB -> 503") is not met in the immediate case. PM may accept it as a known limitation and raise a separate bug; everything else passed.

## Builds
`sh ./mvnw -B clean verify` on rsync copy, 3 runs: **1019 tests, 0 failures, 0 errors, 0 skipped, BUILD SUCCESS** each time (1:28, 1:28, 1:29); `ModuleBoundaryTest` 3/3. `git diff` on V1-V4 empty, `db/migration` has only V1-V4 (no new migration). Evidence: `qa-evidence/clean-verify-3x.txt`.

## Results
Evidence files in `qa-evidence/` (`t1.txt`, `t2a/b/c/d.txt`, `t3.txt`, `t4a/b/c.txt`, `t5.txt`, `t6.txt`, `t7.txt`; scripts `h.py`, `t*.py`). Tokens/cookies redacted.

| ID | Status | Evidence | Notes |
|---|---|---|---|
| CP-01 | PASS | t1.txt, t6.txt, t4a.txt | 200, `revokedSessions=3`, `passwordChangedAt` equals DB value (ms), `no-store`, body has only message/passwordChangedAt/revokedSessions. Cookie `refresh_token=; Path=/api/v1/auth; Max-Age=0; Expires=1970; HttpOnly; SameSite=Lax`; with `REFRESH_COOKIE_SECURE=true` also `Secure`, same attributes as login cookie, no Domain |
| CP-02 | PASS | t1.txt | old password 401 `INVALID_CREDENTIALS`; new 200 |
| CP-03 | PASS | t1.txt, t2a.txt | `$2a$10$`, len 60, differs from old, matches only new; `password_changed_at` set; counter 4 -> 0; 3 tokens revoked |
| CP-04 | PASS | t1.txt, t4a.txt | no active session -> 200, `revokedSessions=0`, event written |
| CP-05 | PASS | t2a.txt, t2c.txt | 12 wrong attempts: all 401 `INVALID_CURRENT_PASSWORD`; hash, sessions, `updated_at`, events unchanged; counter stays 0 (and stays 4 when it was 4); no lock, no LOGIN_FAILED/other event; right password still 200 afterwards |
| CP-06 | PASS | t2a.txt | mismatch (also case-only, trailing space) 400 `PASSWORD_MISMATCH`, nothing changed; checked before wrong-current (400 wins) |
| CP-07 | PASS | t2a.txt | same -> 400 `NEW_PASSWORD_SAME_AS_CURRENT`; current+" " is different -> 200; wrong current with new==current -> 401 |
| CP-08 | PASS | t2a.txt | missing/null/empty each field, `{}`, empty body, not JSON, truncated, array, duplicate key, trailing token, `null`, numbers/bool/array types, NUL char: all 400 `VALIDATION_ERROR` (empty confirm with valid new -> 400 `PASSWORD_MISMATCH`); wrong content-type 415; no 5xx; nothing changed |
| CP-09 | PASS | t2a.txt | 7 chars 400, 8 chars 200 and login ok; 7 multibyte chars (14 bytes) rejected on char count. Code is `VALIDATION_ERROR` with Vietnamese message in `error.details.newPassword`, not a top-level `PASSWORD_TOO_SHORT` (see Observations, matches ADR 0022 point 3) |
| CP-10 | PASS | t2b.txt | 72 ASCII, 36x"é", mixed 72 bytes, 18 emoji -> 200 + login; 73 bytes, 37x"é" (74 B), 19 emoji, 74-byte mixed -> 400, unchanged |
| CP-11 | PASS | t2b.txt | leading/trailing spaces, NFC, NFD, tab/newline, 8 spaces, Vietnamese: login works with the exact string; trimmed/other normalization form fails 401 |
| CP-12 | PASS | t2c.txt | none, Basic, "Bearer ", "Bearer", raw token, refresh cookie only: 401 `MISSING_ACCESS_TOKEN` |
| CP-13 | PASS | t2c.txt | wrong key, tampered payload, `alg:none`, garbage, 2 segments, empty sig, wrong/missing `iss`, wrong/missing `aud`, missing/non-UUID/empty/dashless `sub`, no `exp`, HS384/HS512 with the real key, exp<iat, future nbf: all 401 `INVALID_ACCESS_TOKEN` |
| CP-14 | PASS | t2d.txt | exp in past / now / 1 h ago (valid iat) 401 `ACCESS_TOKEN_EXPIRED` |
| CP-15 | PASS | t2c.txt | 43-char refresh-shaped string, real refresh token from login, JWT without roles/perms: 401 `UNSUPPORTED_TOKEN_TYPE` |
| CP-16 | PASS | t2c.txt | valid JWT, unknown user: 401 `INVALID_ACCESS_TOKEN` |
| CP-17 | PASS | t2c.txt | LOCKED, DISABLED, soft-deleted, LOCKED+deleted: 403 `ACCOUNT_NOT_ACTIVE` (also with wrong current password), nothing changed. Mismatch body on such a user gives 400 first (documented order) |
| CP-18 | PASS | t2d.txt | ACTIVE + `locked_until` future (set in DB): 200, `locked_until` unchanged, counter reset. **But see QA-01** |
| CP-19 | PASS | t2c.txt | `userId`, `passwordHash`, `status`, `roles`, `lockedUntil`, `failedLoginAttempts`, `id` in body: 400 (strict JSON), neither user changed; `userId` in query / `X-User-Id` header ignored, only token owner changed |
| CP-20 | PASS | t5.txt | trigger on `users` password update: 500 `INTERNAL_SERVER_ERROR`, hash/sessions/events/counter unchanged, no leak, no cookie clear; works after trigger removed |
| CP-21 | PASS | t5.txt | trigger on token revoke: same result (user update rolled back) |
| CP-22 | PASS | t5.txt | trigger on event insert: same result. Extra QA-02: commit-time failure (deferred constraint trigger) -> 500, nothing changed |
| CP-23 | PASS (accepted finding) | t7.txt, t7b run | Owner decision 2026-12-25: the 500-on-first-request is ACCEPTED as a pre-existing shared defect (login, logout, /me, change-password), to be fixed in a separate ticket; not counted as a 0034 failure. Observed originally: DB stopped: first request 500; second and later 503 `SERVICE_UNAVAILABLE`, no JDBC/host/port in body; after waiting 20 s: first request 503 (30 s Hikari wait). 400/401 errors still answered with DB down. Recovers after DB restart (200) |
| CP-24 | PASS | t4b.txt, t4c.txt | 3 rounds x 2 and 3 rounds x 8 concurrent: exactly one 200, others 401 `INVALID_CURRENT_PASSWORD`, one event, final password = winner's, all pre-change tokens revoked. Mixed 4 right + 8 wrong: one 200. Change-password || logout x5: both 200, revoked counts sum to 3, one event |
| CP-25 | PASS | t4a.txt | all active tokens `revoked_at` set (= `password_changed_at`), already-revoked family keeps original timestamp, other user untouched |
| CP-26 | PASS | t1.txt, t3.txt | one event: SUCCESS, `user_id=actor_user_id=sub`, IP 127.0.0.1 (X-Forwarded-For ignored), UA stored (2000 chars truncated to 500), metadata `{reason, clientMessageId, revokedSessions}`, no secrets |
| CP-27 | PASS | app1.log/app2.log scanned (success and 500 paths) | 0 hits for any test password, `$2a$`, `eyJ`, Bearer token, Cookie/Authorization values, refresh token. Success line carries `userId=` and `revokedSessions=`; no stale userId on later requests (health/register/login/rejections 0 hits). Error-path lines (e.g. INVALID_CURRENT_PASSWORD warn) carry no userId (observation) |
| CP-28 | PASS | t3.txt | missing, empty, UUID, garbage, bad date, no prefix, short date: 400 `CLIENT_MESSAGE_ID_INVALID` with valid, no and bad token (before 401); nothing changed |
| CP-29 | PASS | t3.txt, t5.txt | all errors use the envelope, Vietnamese messages, no stack/SQL/internal text in bodies |
| CP-30 | PASS | t3.txt | GET/PUT/DELETE/PATCH/HEAD/OPTIONS -> 401 (never 200), data unchanged; trailing slash, case, `;x=1`, `.json`, `..`, `//` variants 401, `%2F` 400, nothing changed |
| CP-31 | PASS | t3.txt, builds | register 201, login 200 (+cookie, no refresh token in body), `/me` 200, logout 200 `revokedSessions=3`; other endpoints/actuator beans/env closed (401); ArchUnit/ModuleBoundary green in 3 builds |
| CP-32 | PASS | t1.txt | access token issued before the change still gives `/me` 200 and could even change the password again (documented limitation, design 4.4, up to 15 min; real token TTL = 900 s) |

## QA extras
| ID | Status | Notes |
|---|---|---|
| QA-01 | PASS (resolved by Owner decision) | **Spec inconsistency, cross-ticket.** ADR 0022 point 4 / 0021 assume a temporary login lockout keeps `status=ACTIVE` with `locked_until`. Real login lockout (ADR 0019, `LoginWriter` -> `User.recordFailedAttempt`) sets `status=LOCKED` plus `locked_until`. A user locked by 5 real wrong logins who holds a valid access token gets `403 ACCOUNT_NOT_ACTIVE` on change-password (and on `/me`). CP-18 passes only when the DB state is forced to ACTIVE + `locked_until`. Owner decision 2026-12-25: every LOCKED user gets 403 ACCOUNT_NOT_ACTIVE; re-verified, see Re-verification section. Original evidence t2d.txt |
| QA-02 | PASS | commit-time failure -> 500, nothing changed |
| QA-03 | accepted finding (shared) | First-request-after-abrupt-DB-stop 500, same as CP-23; identical on login/me/logout; accepted by Owner, separate ticket |
| QA-04 | PASS | Sessions: families counted distinct; tokens of an expired but unrevoked family are not revoked or counted (`expires_at > now` in `revokeActiveReturningFamilies`, same as logout); harmless |

## Mutation-style checks (copies in scratchpad, product untouched)
Dev tests (`-Dtest=ChangePassword*,AuthChangePasswordServiceTest,UserBehaviorTest`, 68 tests) all detected the mutants (`qa-evidence/mutation-devtests.txt`): skip revoke (7 failures), skip row lock (5 failures + 3 errors), skip current-password check (7), wrong current increments failed counter then throws (1; rolled back by the exception so equivalent at black-box level), skip event insert (7), remove `@Transactional` (4), do not reset counter (1 failure + 28 errors), skip same-as-current check (3). My black-box harness against the jars also caught skip-revoke, skip-lock (concurrency: more than one 200) and skip-current-check; the counter mutant is invisible over HTTP because the throw rolls it back.

## Observations
- Password-length errors are `VALIDATION_ERROR` with field message in `details` (not top-level `PASSWORD_TOO_SHORT/LONG`); consistent with ADR 0022 point 3 and register, but the TC text names the codes.
- No rate limiting (deferred): unlimited wrong-current-password attempts are accepted (12 tried) with BCrypt cost 10; known risk.
- `userId` MDC is on success lines but not on 4xx handler lines.
- 500 stack traces in the log contain the SQL text with placeholders and the forced DB error text, no bind values or secrets.

## Not verified
Refresh vs change-password concurrency (needs refresh API, out of scope); rate limiting 429; frontend; production behaviour/HTTPS (Secure cookie verified only by flag).

## Re-verification 2026-12-25
Scope: focused re-check after the Owner decisions (a) every LOCKED user, including one locked by real wrong logins, gets 403 `ACCOUNT_NOT_ACTIVE` on `/me` and change-password while logout still works; (b) CP-23 accepted as a pre-existing shared defect. Fresh run (previous attempt died), leftovers checked: none of qa34*/qa34b*, ports 18094-18099 free. `qa32-pg` and java pid 9177 (18081) untouched. QA-started jar on 18096 and container `qa34c-pg` (port 55446) were removed afterwards.

**Result: PASS.** Counts: 5 checks passed / 0 failed / 0 blocked.

| Check | Status | Evidence |
|---|---|---|
| R-1 `sh ./mvnw -B clean verify` x3 on a fresh rsync copy (`DOCKER_HOST=unix:///Users/nguyenngocbang/.kiri/run/docker.sock`) | PASS | 1019 tests, 0 failures, 0 errors, 0 skipped, BUILD SUCCESS each time (1:20, 1:17, 1:18); `ModuleBoundaryTest` ran. `qa-evidence/reverify-clean-verify-3x.txt` |
| R-2 QA-01: user locked by 5 real wrong logins (configured `max-failed-attempts: 5`), then still-valid access token: `/me` | PASS | 403 `ACCOUNT_NOT_ACTIVE`; before lock `/me` was 200. DB after lock: `LOCKED|failed=5|locked_until set`. `qa-evidence/reverify-locked-real-login.txt` |
| R-3 same user, `POST /auth/change-password` (right and wrong current password) | PASS | both 403 `ACCOUNT_NOT_ACTIVE`; psql before/after identical (status, counter, locked_until, md5(password_hash), password_changed_at, updated_at, 0/2 tokens revoked, event count 10) |
| R-4 same user, `POST /auth/logout` | PASS | 200, `revokedSessions=2`; DB: 2/2 tokens revoked, status unchanged |
| R-5 scope of change | PASS | `git diff` on V1-V4 empty, `db/migration` still V1-V4 only. Production files differing from HEAD are exactly the uncommitted 0034 feature set listed in the ticket Outcome (ErrorCode, SecurityConfig, BearerAuthenticationFilter, AuthController, UserRepository, User + 4 new classes); in `User.java` the only follow-up change is the class Javadoc (the `changePassword` counter reset belongs to the 0034 feature) |

Notes: the 423 `ACCOUNT_TEMPORARILY_LOCKED` on login with the right password while locked is expected (ADR 0019). CP-23 not re-run (accepted by Owner, no code change); still documented as an accepted finding for the separate ticket. Scripts: `qa-evidence/reverify-locked.py`.
