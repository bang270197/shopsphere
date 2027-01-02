# QA report — ticket 0045 `PATCH /api/v1/roles/{id}`

**Ticket:** [backlog/0045-identity-update-role-api.md](../../backlog/0045-identity-update-role-api.md) · **Spec:** [test-cases.md](test-cases.md), [use-case.md](use-case.md), [ADR 0031](../../decisions/0031-update-role-api-contract.md)
**Verdict:** PASS
**Date:** 2027-01-02
**Environment:** local only. Jar built with `./mvnw -DskipTests package` from an rsync copy of `../backend` (commit db5bfa7 tree) in the scratchpad. Run with `java -jar`, profile `dev`, port 18090, against a throwaway `postgres:16-alpine` container (`qa0045-pg`, port 55446). Flyway applied V1-V8 (all `success=true`). Black-box HTTP with Python `urllib`. Access tokens were signed with the documented dev key (claims `sub iss aud iat exp jti roles perms`), so login and CAPTCHA were not exercised. Real user rows were seeded for the ADMIN actor and a target user. The java process on port 18081 was not touched. The app and the container were removed afterwards.

## Result table

Evidence: `qa-evidence/run.log` (suite 1), `run2.log`, `run3.log`. Harness and scripts: `qa-evidence/qa-harness.py`, `qa-suite1.py`, `qa-suite2.py`, `qa-suite3.py`. The logs hold no tokens.

| ID | Status | Evidence | Notes |
|---|---|---|---|
| XRU-01 | PASS | run.log | 200; exactly 8 keys; name trimmed and inner whitespace kept; `code`/`isSystem` unchanged; `Cache-Control: no-store`; DB `version` 0→1; `updated_at` changed; no `version`/`deletedAt` in body |
| XRU-02 | PASS | run.log | name only, description only, isAssignable only; other fields untouched; `version` = 3 after 3 changes |
| XRU-03 | PASS | run.log | role:read-only, STAFF and CUSTOMER tokens: 403 FORBIDDEN, including for id `abc`, an unknown id and an invalid body (403 before 400/404); role unchanged |
| XRU-04 | PASS | run.log, run2.log | no token → MISSING_ACCESS_TOKEN; bad signature, garbage, wrong audience, wrong issuer → INVALID_ACCESS_TOKEN; expired → ACCESS_TOKEN_EXPIRED (see the retest note below); Basic scheme → 401. `UNSUPPORTED_TOKEN_TYPE` was not exercised (Not verified) |
| XRU-05 | PASS | run.log | `abc`, `1234`, 35-char and non-hex UUIDs → 400 INVALID_UUID even with a bad body; the message is neutral ("Mã định danh không đúng định dạng UUID") |
| XRU-06 | PASS | run.log | unknown UUID and soft-deleted role → 404 ROLE_NOT_FOUND |
| XRU-07 | PASS | run.log | ADMIN/STAFF/CUSTOMER, including a no-op body → 403 SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED; system role rows and event count unchanged |
| XRU-08 | PASS | run.log | no body, malformed JSON, array, string, `null`, duplicate key, `{}`, empty → 400 INVALID_REQUEST; role unchanged |
| XRU-09 | PASS | run.log | `code,id,isSystem,permissions,createdAt,updatedAt,deletedAt,foo,version` → 400 UNSUPPORTED_FIELD, also when sent with an invalid `name`; role unchanged |
| XRU-10 | PASS | run.log | `null`, `""`, blank, 101 chars, number/array/object/bool → 400 VALIDATION_ERROR; 100 chars → 200 |
| XRU-11 | PASS | run.log | `null`, `""` and whitespace all give 200 with `description: null` |
| XRU-12 | PASS | run.log | 256 chars, number and array → 400; 255 chars → 200 |
| XRU-13 | PASS | run.log | `null`, `"true"`, `"false"`, `1`, `0`, `[]`, `{}` → 400 VALIDATION_ERROR |
| XRU-14 | PASS | run.log | NUL, 0x01, 0x1F, 0x7F in `name` and `description`: 400 VALIDATION_ERROR in the middle and at the start or end of the string. Tab/LF/CR → 200. App log: 0 ERROR lines for these requests |
| XRU-15 | PASS | run.log | DB holds `"A   B"` and `"x  y"` |
| XRU-16 | PASS | run.log | no-op with the current values (after normalisation) → 200; `version` and `updated_at` unchanged; 0 new events |
| XRU-17 | PASS | run.log | exactly 1 ROLE_UPDATED; `actor_user_id` = ADMIN; SUCCESS; `user_id` NULL; `changes` has only `name` and `isAssignable` with `oldValue/newValue`; no token or secret |
| XRU-18 | PASS | run.log | `user_roles` row kept after true→false and false→true; an unassigned role is not auto-assigned |
| XRU-19 | PASS | run.log | 2, 4, 8 and 16 parallel threads × 10 rounds (same field), plus 8 threads × 10 rounds (different fields): 0 responses other than 200/409 (409 is ROLE_UPDATE_CONFLICT). Every round: `version` delta = audit rows = number of 200s, and the final name is one of the winners. Totals: 200 = 10/10/11/21/10, 409 = 10/30/69/139/70. A separate 16-thread burst: 2 winners, `version` 2, 2 audits, no lost update |
| XRU-20 | PASS | run.log | trigger failing the audit insert, then one failing the roles update: 500 INTERNAL_SERVER_ERROR envelope; role, `version` and audit rows unchanged (rolled back); after dropping the triggers → 200 |
| XRU-21 | PASS | run.log | 30 PATCHes while the role was soft-deleted (with `version`+1): only 200 (7) and 404 (23), no 500 |
| XRU-22 | PASS | run.log | POST/PUT/DELETE/GET `/roles/{id}` → 405 `Allow: PATCH`; PATCH/PUT/DELETE `/roles` → 405 `Allow: GET, POST`; without token 401, STAFF 403; `/roles/{id}/x` → 401 (never 405) |
| XRU-23 | PASS | run.log | missing or malformed `X-Client-Message-Id` → 400 CLIENT_MESSAGE_ID_INVALID, even with no token |
| XRU-24 | PASS | run2.log | Postgres `log_statement=all`: 0 statements touching `identity.roles` for no token, bad token, STAFF 403, bad id 400, unsupported field, `{}` and validation 400; the control valid PATCH touches it (3 statements) |
| XRU-25 | PASS | run.log | `GET /roles` shows the new name; no `version`/`deletedAt` |
| XRU-26 | PASS (partial) | run.log | Fresh DB V1→V8 all `success=true`; `version` is `bigint NOT NULL DEFAULT 0`; system roles are 0. Upgrade from a V7 DB with data and checksum rerun were not done (Not verified) |
| XRU-27 | PASS | run.log | `PATCH /users/abc` → 400 INVALID_UUID with the neutral message |
| XRU-28 | N/A | - | Deferred to 0036 per ADR 0031 |
| XRU-29 | PASS | run3.log | DB stopped: 503 SERVICE_UNAVAILABLE envelope after 30.0 s (Hikari timeout), nothing internal leaked. After the DB restarted the next PATCH → 200 |
| XRU-30 | PASS | run.log | POST 201 with `Location: /api/v1/roles/{id}`; PATCH 200; `GET /roles` shows the new name |
| XRU-31 | PASS (partial) | run.log | No token in the app log; only 2 ERROR lines, both from the intended XRU-20 trigger failures. `ModuleBoundaryTest`/ArchUnit not run (Not verified) |
| REG-ROLES | PASS | run.log | 0043 `GET /roles` (200, STAFF 403, no token 401); 0044 `POST /roles` (201 with a lower-case code, duplicate 409 ROLE_CODE_ALREADY_EXISTS, `isSystem` → 400 UNSUPPORTED_FIELD, `{}` → 400 VALIDATION_ERROR, STAFF 403) |
| REG-USERS | PASS | run.log | 0038-0042: `GET /users` 200/403; `GET /users/{id}` 200/404/400 INVALID_UUID; `PATCH /users/{id}` 200, `roles` field → 400 UNSUPPORTED_FIELD, self → 403 SELF_UPDATE_NOT_ALLOWED; `POST /users/{id}` → 405 with `Allow` = {GET, PATCH, DELETE}; `DELETE` bad id 400, unknown 404, self 403 SELF_DELETE_NOT_ALLOWED, STAFF 403, then 200, and `GET` of the deleted user 404; `GET /auth/me` without token 401 |

## Counts
133 checks executed (each HTTP or DB assertion counts once): 131 passed / 0 failed / 0 blocked after the re-runs below, plus 2 first-run failures that were errors in my harness, not in the product.

- **XRU-04 expired token:** my first token had `iat` after `exp`, so the decoder answered INVALID_ACCESS_TOKEN. The retest with `iat` < `exp` < now gave ACCESS_TOKEN_EXPIRED (`run2.log`). Not a product defect.
- **XRU-26:** my assertion required every role row to have `version` 0, but the harness's own earlier probe run had already edited a role. The query showed system roles are 0 and the column is `NOT NULL DEFAULT 0`. Not a product defect.

By test case: 29 P0/P1 cases passed (XRU-26 and XRU-31 only partly), 1 N/A (XRU-28), 0 failed, 0 blocked.

## FAIL details
None.

## Observations (not failures)
1. With the DB down, the 503 comes back only after about 30 s (default Hikari wait), so clients see a long hang first. Per ADR 0031 point 12 and XRU-29, 500 or 503 is accepted.
2. Under contention a lot of requests get 409 (for example 139 of 160 with 16 threads, and for different fields too). This is the documented ADR 0031 behaviour (point 8, and "two ADMINs editing different fields can still get 409"). It is a UX note for the frontend: retry after reload.
3. `XRU-21`: only 200 and 404 were seen. 409 was not observed in that run, which is allowed.

## Not verified
- Upgrade of a V7 database with existing data to V8, V1-V7 checksums, and a rerun of V8 (covered by the developer's `RoleVersionMigrationTest`, not re-run here).
- `UNSUPPORTED_TOKEN_TYPE` 401 (a refresh token used as Bearer) and real login/CAPTCHA flows. Tokens were minted with the dev key.
- ArchUnit `ModuleBoundaryTest`, and `./mvnw clean verify` (1791 tests per the ticket Outcome). Not re-run by QA.
- 429 (deferred, 0036).
- The test cases' claim that the logs contain no SQL or stack trace was checked by scanning for tokens and ERROR lines only, not by full log review.

## Notes on the spec
No contradictions between `test-cases.md`, `use-case.md` and ADR 0031 were found. The design-file examples for `ROLE_UPDATE_CONFLICT` are in English but the implementation message is Vietnamese (already flagged by java-api in the ticket Outcome).
