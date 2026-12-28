# QA report — ticket 0039 `GET /api/v1/users/{id}`

**Ticket:** [backlog/0039-identity-get-user-detail-api.md](../../backlog/0039-identity-get-user-detail-api.md) · **Date:** 2026-12-28
**Verdict:** PASS

**Environment:** rsync copy of `backend/` in scratchpad (no build inside `backend/`); `sh ./mvnw -B clean verify` with `DOCKER_HOST=unix://$HOME/.kiri/run/docker.sock`. Run phase: separate copy, `-DskipTests package`, `java -jar` profile `dev`, port 18084, Postgres 16-alpine container `qa39-pg` (port 55439), fake data from `qa-evidence/seed.sql` (same as 0038) plus `customer01` with non-null `updated_at`/`last_login_at`/`password_changed_at`, and `order01` (roles inserted STAFF, CUSTOMER, ADMIN). Tokens: HS256 minted by the QA script with the dev signing key (`<redacted-local-dev-secret>`), claims `sub/iss/aud/iat/exp/roles/perms`, iat < exp. The real-login path was not re-run over HTTP here. Containers and processes cleaned up; java on port 18081 untouched.

## 1. `clean verify` x3 (clean copy)
| Run | Tests | Failures/Errors/Skipped | Result | Time |
|---|---|---|---|---|
| 1 | 1290 | 0/0/0 | BUILD SUCCESS | 1:44 |
| 2 | 1290 | 0/0/0 | BUILD SUCCESS | 1:37 |
| 3 | 1290 | 0/0/0 | BUILD SUCCESS | 1:42 |

`ModuleBoundaryTest` 3/3 each run (UD-28). 1290 matches the dev's figure (1202 at 0038, +88). Evidence: `qa-evidence/clean-verify-run{1,2,3}-summary.txt`.
`git status` / `git diff HEAD` on `backend/src/main/resources/db` (V1–V4): empty (0 lines); only V1..V4 files exist.

## 2. Test cases (real HTTP, real Postgres 16)
| ID | Status | Evidence / Notes |
|---|---|---|
| UD-01 | PASS | 200, exactly 9 data keys + `success` + `timestamp`, `Cache-Control: no-store` (`ud-run1-output.txt`) |
| UD-02 | PASS | LOCKED -> 200 `status: LOCKED` |
| UD-03 | PASS | DISABLED -> 200 `status: DISABLED` |
| UD-04 | PASS | 401 `MISSING_ACCESS_TOKEN`. `Basic ...` and `Token x` schemes also `MISSING_ACCESS_TOKEN` |
| UD-05 | PASS | garbage and wrong-signature token: 401 `INVALID_ACCESS_TOKEN`; extra: `alg=none` token 401 INVALID (QA-01) |
| UD-06 | PASS | expired token (iat < exp): 401 `ACCESS_TOKEN_EXPIRED` |
| UD-07 | PASS | refresh-shaped opaque 43-char string: 401 `UNSUPPORTED_TOKEN_TYPE`. JWT missing `roles` or `perms` claim also `UNSUPPORTED_TOKEN_TYPE`; missing `aud`/`iss`/`sub` or wrong `iss`: `INVALID_ACCESS_TOKEN` (`ud-run2-output.txt`). Note: this verifier does check `aud` |
| UD-08 | PASS | CUSTOMER token: 403 `FORBIDDEN`, body has no user data, no id. `perms: []`, `USER:READ`, `user:update`, `"user:read "` also 403 |
| UD-09 | PASS | `abc`, `123`, 35-char UUID, 32 hex without dashes: 400 `INVALID_UUID`, message does not echo the value |
| UD-10 | PASS | random UUID and all-zero UUID: 404 `USER_NOT_FOUND`, id not echoed |
| UD-11 | PASS | soft-deleted `customer99`: 404 with message identical to the random-UUID 404 (no "ever existed" signal) |
| UD-12 | PASS | `multi01` -> `["CUSTOMER","STAFF"]` |
| UD-13 | PASS | `norole01` -> `roles: []` |
| UD-14 | PASS | `lastLoginAt: null`, key present |
| UD-15 | PASS | `passwordChangedAt: null`, key present |
| UD-16 | PASS | strict key whitelist on 5 users incl. the LOCKED one (DB has `failed_login_attempts=3`, `locked_until` set, a fake bcrypt hash): no extra keys, none of `$2a`, `FAKEHASH`, `failedLogin`, `lockedUntil`, `deletedAt`, `version`, `refresh`, `accessToken`, `session` in any body. (The word "password" only occurs in the key `passwordChangedAt`.) |
| UD-17 | PASS | `Cache-Control` has `no-store` on 200 (`no-store`), 400, 401 (missing and expired), 403, 404 (`no-cache, no-store, max-age=0, must-revalidate`). Exception, as in ADR 0025 point 7: 400 `CLIENT_MESSAGE_ID_INVALID` has no `Cache-Control` |
| UD-18 | PASS | CUSTOMER: `abc`, random UUID, real id all give 403 with an identical message (no probing) |
| UD-19 | PASS | no token + `abc`: 401 `MISSING_ACCESS_TOKEN`; expired + `abc`: 401 `ACCESS_TOKEN_EXPIRED` |
| UD-20 | PASS | `ghost01` (soft-deleted role GHOST + revoked STAFF link) -> `["CUSTOMER"]`; `revoked01` (only a revoked link) -> `[]` |
| UD-21 | PASS | `createdAt 2026-12-03T00:00:00Z`, `updatedAt 2026-12-20T10:11:12Z` (matches DB, differs from createdAt), `lastLoginAt`, `passwordChangedAt`: ISO-8601 UTC with `Z` |
| UD-22 | PASS | missing `X-Client-Message-Id`: 400 `CLIENT_MESSAGE_ID_INVALID`, both with and without a token (before 401); malformed value also 400 |
| UD-23 | PASS | POST/PUT/PATCH/DELETE `/users/{id}`: 401 `UNAUTHORIZED` for admin and anonymous; never 200; `users` table unchanged (62 rows, `customer01.updated_at` unchanged). See finding F-2 (401, not 405) |
| UD-24 | PASS | lowercase, UPPERCASE and mixed-case UUID: 200 with the canonical lowercase id. Braces, leading/trailing space, `+`, `1-1-1-1-1`, Arabic-Indic digit, full-width digit, `urn:uuid:`, tab, trailing `.`, `g`, 5000 chars: 400 `INVALID_UUID`. `%2d` (encoded dash) decodes to a valid UUID: 200 (correct, the path is decoded first). `%00`, `%2F`, `..%2F`: Tomcat HTML 400 (F-3). Trailing newline `%0A`, `;x=1`, `%252d`, trailing `/`: 401 `UNAUTHORIZED` envelope (F-4). Never 200 for a malformed id and never 5xx |
| UD-25 | PASS | `?id=<other>&status=LOCKED&roles=x` ignored, path id used, 200 |
| UD-26 | PASS (with finding F-1) | As written ("simulated at the repository") covered by the dev's `UserDetailApiIntegrationTest.databaseFailuresAre503Or500WithoutDetails` (green in 3 clean runs; mutants M1/M1b/M9 confirm it runs). Real outage black-box: DB stopped/paused -> 503 `SERVICE_UNAVAILABLE` envelope after the 30 s Hikari wait, bad id and 403 still answered without the DB, recovery to 200 after restart. First request that hits a stale pooled connection after `docker stop` returns 500 (F-1; identical on 0038 baseline) |
| UD-27 | PASS | Dev-run app log (`app-log-dev-run.txt`, 1578 lines): 0 JWTs (`eyJ`), 0 `Authorization`/Bearer values, 0 emails, 0 signing key, 0 hashes (the 4 `password_hash` hits are column names in the SQL text of the F-1 stack traces). Error bodies never echo the id. Access-log decision: see F-5 |
| UD-28 | PASS | ArchUnit + `ModuleBoundaryTest` green x3 (inside `clean verify`); 0038 HTTP regression below |
| UD-29 | PASS | token with ADMIN claims whose `sub` is a LOCKED user (and a `sub` of a nonexistent user): 200 until `exp`, as ADR 0024/0025. Recorded |

Counts: 29 passed / 0 failed / 0 blocked (UD-01..29). Extra QA cases: QA-01 PASS (`alg=none`), QA-02 PASS (0038 regression, section 4), QA-03 PASS (mutation, section 3).

## 3. Mutation (copy of the code, tests run: `UserDetail*`, `StrictUuidTest`, `UserListSecurityTest`, `SecurityEnvelopeTest`; 96 tests)
Full output: `qa-evidence/mutation-results.txt`, script `mutants.py`.
| Mutant | Result |
|---|---|
| M1 soft-delete condition dropped (reader uses `findById`) | KILLED by unit tests that stub the method name. Behavior-equivalent: `@SQLRestriction("deleted_at IS NULL")` on `User` still filters |
| M1b M1 + `@SQLRestriction` removed from `User` | KILLED `softDeletedUserIs404` |
| M2a revoked-link filter (`ur.deletedAt`) dropped | SURVIVED, **equivalent**: `@SQLRestriction` on `UserRole` |
| M2b soft-deleted-role filter (`r.deletedAt`) dropped | SURVIVED, **equivalent**: `@SQLRestriction` on `Role` |
| M2c M2a + `@SQLRestriction` removed from `UserRole` | KILLED `deletedRoleOrRevokedAssignmentIsIgnored` |
| M2d M2b + `@SQLRestriction` removed from `Role` | KILLED `deletedRoleOrRevokedAssignmentIsIgnored`, `effectiveRolesIgnoreRevokedAndDeleted` |
| M3 `USER_NOT_FOUND` 404 -> 200 | KILLED (6 tests) |
| M4 `hasAuthority` and `@PreAuthorize` removed | KILLED (6 tests) |
| M5 `hasAuthority` removed in `SecurityConfig` only (403 would come after the UUID check) | KILLED `forbiddenComesBeforeUuidAndNotFound` (integration + security) |
| M5b `@PreAuthorize` removed only | KILLED `preAuthorizeMatchesPermissionCode` |
| M6 sensitive getter `getPasswordHash()` serialized | KILLED `adminGets200WithContractFields` (first attempt by changing the record signature was a compile error, redone as a getter) |
| M7 `no-store` header removed from the controller | SURVIVED, **equivalent for the contract**: Spring Security then emits `no-cache, no-store, max-age=0, must-revalidate`, still containing `no-store` (HTTP check in `mutant-http-checks.txt`); only the exact value differs |
| M8a `StrictUuid` format check removed | KILLED (35 tests) |
| M8b `StrictUuid` strips whitespace | KILLED `rejectsMalformed`, `malformedIdIs400` |
| M8c `matches()` -> `lookingAt()` | KILLED `rejectsMalformed`, `malformedIdIs400` |
| M9 wrong authority `user:update` | KILLED (35 tests) |
| M10 roles `ORDER BY` removed | **SURVIVED**, not provably equivalent: Postgres `DISTINCT` happened to return sorted rows even with `order01` inserted STAFF, CUSTOMER, ADMIN (HTTP check, `mutant-http-checks.txt`); the order is a planner choice, so no test pins it. Weak spot (F-6) |
| M11 `lastLoginAt` mapped from `updatedAt` | KILLED (3 tests) |
| M12 non-ACTIVE users treated as 404 | KILLED `lockedAndDisabledReturn200` |

Equivalent (ignored with reason): M1 (behavior), M2a, M2b (`@SQLRestriction`), M7 (Spring Security default header).

## 4. Regression 0038 `GET /users` and security change
Output: `qa-evidence/regress-0038-output.txt`.
- List still OK: admin 200 (20 items, total 61, `no-store`), no token 401, CUSTOMER 403, filters (`status=LOCKED&role=CUSTOMER&keyword=customer` -> `customer02`), `page=-1` 400 `VALIDATION_ERROR`, expired 401, no `X-Client-Message-Id` 400. POST/PUT/DELETE `/users` stay 401.
- Reasonableness of the `UserListSecurityTest` edit (diff read): the old assertion `GET /users/{uuid}` isIn(401,403) is no longer true by design (now open for `user:read`), so it was changed to `GET /users/{uuid}/roles`, which must still be 401/403. Over HTTP: `/users/{id}/roles`, `/users/x/y`, `/users/search/x` are 401 for admin and anonymous; `/orders` 401. The edit is sound and does not hide a hole. The added `@MockitoBean UserDetailService` in both test classes is needed only because the new controller bean needs a service.
- Baseline comparison (HEAD jar, 0038 only): `/users/`, `/users;x=1`, `/users/{id}`, `/users/x/y` were all 401. Now `/users/{id}` is 200/4xx as designed, `/users;x=1`, `/users/x/y` still 401, but **`/api/v1/users/` (empty segment) is now 404 `NOT_FOUND`** for ADMIN (anonymous still 401, CUSTOMER 403) because the pattern `/api/v1/users/*` matches the empty segment. Harmless (no data, still gated by `user:read`), noted as F-7.

## 5. Developer's points
- **Wrong method gives 401, not 405** (F-2): consistent with the existing `anyRequest().denyAll()` baseline (0038 `POST /users` is also 401). Not a leak, no data change, but a client sees "401 UNAUTHORIZED" for a valid ADMIN token; acceptable under the current design, document it.
- **Wrong id appears in the `CorrelationFilter` access log** (F-5): it is the request URI exactly as sent (percent-encoded, so `%0A` cannot forge log lines; the 5000-char id was truncated to a ~200-char line; query string is not logged; no tokens). It is never returned to the client. Not a leak in the sense of UD-27 (client message). It does hold user-supplied text in the log, and for valid ids the id of the viewed user is in the log (a useful audit trail, together with the `Xem chi tiết user: targetId=...` line, which has only id and status). Risk: low; no action required.
- **`%00` gives Tomcat HTML 400** (F-3): `%00`, `%2F` and `..%2F` are rejected by Tomcat before the app (content-type `text/html`, no envelope, no `Cache-Control`). Allowed by UC-2 alternative. Never 200/5xx.

## Findings (none blocks PASS)
| # | Severity | Finding |
|---|---|---|
| F-1 | P2, pre-existing, shared with 0038 | After the DB is killed (`docker stop`), the **first** request that takes a stale pooled connection returns `500 INTERNAL_SERVER_ERROR` (log: `JpaSystemException: Unable to rollback against JDBC Connection`, not in the types mapped to 503); next requests give 503 after 30 s. Same on HEAD `GET /users` (`base-0038-db-down.txt`). Candidate for a ticket: map `JpaSystemException`/`TransactionException` caused by connection loss to 503, and shorten the Hikari `connectionTimeout`. |
| F-2 | info | Wrong method on `/users/{id}`: 401 `UNAUTHORIZED` even with a valid ADMIN token, not 405 (denyAll baseline). |
| F-3 | info | `%00`, `%2F`, `..%2F` in `{id}`: Tomcat HTML 400, no envelope. |
| F-4 | info | Paths rejected by Spring Security's firewall (`;x=1`, `%0A`, `%252d`) give the 401 `UNAUTHORIZED` JSON envelope (the 400 from the firewall is turned into 401 by the `/error` dispatch and `denyAll`), also with a valid ADMIN token; trailing `/` after the id: 401. UD-24 says "400 `INVALID_UUID`" for these edge shapes; none returns 200 or 5xx and none leaks data. |
| F-5 | info | Wrong id in the access log, see section 5. |
| F-6 | P2 | No test pins the `roles` ordering (M10 survived); ordering relies on a query clause that no test would notice losing. Suggest a repository test with many roles and a planner-hostile insertion order, or sort in Java. |
| F-7 | info | `GET /api/v1/users/` now 404 `NOT_FOUND` instead of 401 for ADMIN (security matcher `/users/*` matches an empty segment). |

## Not verified
- Real login to obtain a token (tokens were minted with the dev key); `429` (deferred by ADR 0025 to ticket 0036); the CORS behavior; production profile; concurrency/load; the exact JSON spelling of `timestamp`; `aud` enforcement beyond the claim-missing cases already tested.

## Counts
29 passed / 0 failed / 0 blocked (UD-01..29); QA-01..03 passed. `clean verify` 1290 passed x3.

## Evidence (`qa-evidence/`)
`clean-verify-run{1,2,3}-summary.txt`, `ud-run1-output.txt`, `ud-run2-output.txt`, `ud-run3-db-down-output.txt`, `base-0038-db-down.txt`, `regress-0038-output.txt`, `mutation-results.txt`, `mutant-http-checks.txt`, `app-log-dev-run.txt`, `seed.sql`, scripts `ud-helper.py`, `run1-UD-main.py`, `run2-UD07-16-26-29.py`, `run3-db-down.py`, `mutants.py`, `mutant-http-check.py` (the scripts import the helper as `ud`; the helper holds `<redacted-local-dev-secret>` as the signing key, set `QA_SECRET` to run them). In `ud-run2-output.txt` the first UD-26 attempt shows `FAIL` because of the F-1 behavior; it was rated as above. In `mutation-results.txt` the first M6 line (compile error, mutant defined badly) is followed by the corrected M6 run.
