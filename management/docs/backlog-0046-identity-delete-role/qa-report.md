# QA report — ticket 0046 `DELETE /api/v1/roles/{id}`

**Ticket:** [backlog/0046-identity-delete-role-api.md](../../backlog/0046-identity-delete-role-api.md) · **Spec:** [test-cases.md](test-cases.md), [use-case.md](use-case.md), [api-design-java-api.md](api-design-java-api.md), [design-delete-role.md](../../decisions/design-delete-role.md), [ADR 0032](../../decisions/0032-delete-role-api-contract.md)
**Verdict:** PASS
**Date:** 2027-01-02
**Environment:** local only. Jar built with `./mvnw -B -DskipTests package` from an rsync copy of `../backend` (working tree with the uncommitted 0046 code) in the scratchpad. Run with `java -jar`, profile `dev`, port 18091, against a throwaway `postgres:16-alpine` container (`qa0046-pg`, port 55447, `log_statement=all`). Flyway applied V1-V8 (all `success`, no V9). Black-box HTTP with Python `urllib` and one raw socket. Access tokens were signed with the documented dev key, so login and CAPTCHA were not exercised. Real user rows were seeded for the ADMIN actor and the users holding roles. Simulated assign = a separate `psql` session (`begin; select … for update; pg_sleep; insert into user_roles … where exists(role not deleted); commit`). Postgres triggers were created and dropped in my own container. The java process on port 18081 was not touched. The app and the container were removed afterwards.

## Result table

Evidence (text captures, no tokens): `qa-evidence/run1.log` (functional), `run2.log` (concurrency, rollback, SQL counting, Flyway), `run3.log` (regression and log hygiene), `run4.log` (DB down). Scripts: `qa-evidence/qa-harness.py`, `qa-suite1.py` … `qa-suite4.py`.

| ID | Status | Evidence | Notes |
|---|---|---|---|
| XRD-01 | PASS | run1 | 200; `data` keys exactly `id, deleted:true, deletedAt`; `Cache-Control: no-store`; `deleted_at = updated_at` (role had an old `updated_at`), `version` 0→1; body `deletedAt` equals the DB value to the millisecond |
| XRD-02 | PASS | run1 | 2 active `role_permissions` soft-deleted, 1 row soft-deleted earlier (2020) kept its `deleted_at`, no row removed, `permissions` table and other roles' `role_permissions` checksum unchanged |
| XRD-03 | PASS | run1 | role with 0 permissions: 200 |
| XRD-04 | PASS | run1 | STAFF, CUSTOMER, role:read-only: 403 FORBIDDEN, also with id `abc`, unknown id and a body (403 before 400/404); role untouched |
| XRD-05 | PASS | run1 | no token MISSING_ACCESS_TOKEN; expired ACCESS_TOKEN_EXPIRED; bad signature and garbage INVALID_ACCESS_TOKEN; Basic scheme 401. `UNSUPPORTED_TOKEN_TYPE` not reproduced (a refresh-like token gave INVALID_ACCESS_TOKEN), see Not verified. No DB query: see XRD-29 |
| XRD-06 | PASS | run1 | `abc`, `1234`, 35-char, non-hex → 400 INVALID_UUID, neutral message |
| XRD-07 | PASS | run1 | bodies `{}`, `{"a":1}`, `x`, space, `null`, `[]` → 400 INVALID_REQUEST; role unchanged, no audit. No body and raw `Content-Length: 0` → 200 |
| XRD-08 | PASS | run1 | unknown UUID → 404 ROLE_NOT_FOUND, no audit |
| XRD-09 | PASS | run1 | second DELETE → 404 ROLE_NOT_FOUND with the same message as the unknown id; no extra audit; `version`/`updated_at` unchanged |
| XRD-10 | PASS | run1 | ADMIN, STAFF, CUSTOMER → 403 SYSTEM_ROLE_DELETION_NOT_ALLOWED with no users, with a user holding STAFF, and after the user_roles were soft-revoked; system roles, `role_permissions` and audit checksums unchanged |
| XRD-11 | PASS | run1 | ACTIVE user → 409 ROLE_IN_USE; role, `role_permissions`, `user_roles`, audit unchanged |
| XRD-12 | PASS | run1 | LOCKED and DISABLED user → 409 ROLE_IN_USE |
| XRD-13 | PASS | run1 | only a soft-deleted user holds it → 200; `user_roles` row unchanged (still active, not deleted) |
| XRD-14 | PASS | run1 | only soft-deleted `user_roles` (user alive) → 200 |
| XRD-15 | PASS | run1 | one live + one soft-deleted user → 409 ROLE_IN_USE |
| XRD-16 | PASS | run1 | after the 409 the user still has the active `user_roles` row |
| XRD-17 | PASS | run1 | exactly one `ROLE_DELETED`: `user_id` NULL, `actor_user_id`=ADMIN, `SUCCESS`, metadata `roleId, roleCode, roleName, isSystem=false, deletedAt, clientMessageId` (+ `source: ADMIN_MANUAL`); no token or secret |
| XRD-18 | PASS | run1 | no `ROLE_DELETED` rows for the 404/403/409/400 roles |
| XRD-19 | PASS | run1 | `GET /roles` no longer lists the deleted role; no `deletedAt`/`version` |
| XRD-20 | PASS | run1 | POST with the same code and a lower-case variant → 409 ROLE_CODE_ALREADY_EXISTS; the old row remains with its code, still one row |
| XRD-21 | PASS (note) | run1 | PATCH of the deleted role → 404 ROLE_NOT_FOUND. `POST/PUT/PATCH /roles/{id}/restore` → **401 UNAUTHORIZED** (the multi-segment `denyAll` from XRD-27), not the 404/405 written in the case. No restore API exists. See Observations 1 |
| XRD-22 | PASS | run2 | 2/4/8/16 threads × 10 rounds (40 rounds, 300 DELETEs): each round exactly one 200, the rest 404 ROLE_NOT_FOUND (totals 40 × 200, 260 × 404); never 500 or 409; `version` +1 exactly; exactly 1 audit; all `role_permissions` soft-deleted |
| XRD-23 | PASS | run2 | (a) 40 rounds of 1 DELETE vs 3 PATCH: DELETE always 200, PATCH 409 ROLE_UPDATE_CONFLICT (120). (b) 40 rounds of 1 DELETE vs 1 PATCH with random offsets so both orders occur: PATCH 200 ×19 (then DELETE 200), 404 ×19, 409 ×2. Every round: no 500, `deleted_at = updated_at` (nothing wrote after the delete), `version = v0 + PATCH 200s + 1`, `ROLE_UPDATED` count = PATCH 200s and none after the `ROLE_DELETED`, exactly one `ROLE_DELETED` |
| XRD-24 | PASS | run2 | random race, 40 rounds (delay 0-0.7 s, hold 0-0.6 s): DELETE-after-assign 37 × 409 ROLE_IN_USE with the row inserted; DELETE-first 3 × 200 with no row inserted; 0 active `user_roles` of a live user on a deleted role in the whole DB. Deterministic: assign holds the lock 1.5 s, DELETE waited 0.83 s then 409 ROLE_IN_USE; assign after DELETE inserted 0 rows; assign holds the lock 6 s → DELETE 409 ROLE_DELETE_CONFLICT after 3.0 s with role, audit and `user_roles` intact; after release → 409 ROLE_IN_USE |
| XRD-25 | PASS | run2 | trigger failing the `ROLE_DELETED` audit insert → 500 INTERNAL_SERVER_ERROR envelope; `deleted_at` NULL, `version`, `role_permissions`, `user_roles` unchanged, no audit; body has no trigger text or internals; trigger dropped → 200 |
| XRD-26 | PASS | run2 | same for a trigger failing the `roles` update and one failing the `role_permissions` update: 500, full rollback in each case, 200 after dropping |
| XRD-27 | PASS (note) | run1 | `GET/POST/PUT /roles/{id}` → 405; `DELETE/PATCH/PUT /roles` → 405 `Allow: GET, POST`; GET without token 401, STAFF 403, role:read 405; `/roles/{id}/x`, `/x/y`, `/roles/a/b/c` → 401 UNAUTHORIZED for ADMIN and anonymous (never 405). The `Allow` header on `/roles/{id}` reads `DELETE, PATCH` (the set `{PATCH, DELETE}`, order reversed vs the text). See Observations 2 |
| XRD-28 | PASS | run1 | missing, empty, malformed and 200-char `X-Client-Message-Id` → 400 CLIENT_MESSAGE_ID_INVALID, with and without a token (400 before 401) |
| XRD-29 | PASS | run2 | `log_statement=all`: no token, bad token, STAFF 403, id `abc`, body `{}`, missing header → 0 statements touching `roles` (1 statement logged = my own marker); control valid DELETE: 3 statements touch `roles` |
| XRD-30 | PASS | run2 | `flyway_schema_history`: V1…V8, all `success=true`, no V9; `db/migration` lists only V1…V8. Checksums of V1-V8 not compared with a previous DB and `git diff` was not run (no git commands); see Not verified |
| XRD-31 | PASS | run3 | regression 0043 (list 200/403/401), 0044 (POST 201+Location, duplicate 409, `isSystem` 400, STAFF 403), 0045 (PATCH 200, `{}` 400, unsupported 400, system role 403, bad id 400, unknown 404, STAFF 403, `isAssignable`), users 0038-0042 (list, detail 200/400/404, PATCH 200, `roles` field 400, POST 405 `Allow` {GET, PATCH, DELETE}, self delete 403, DELETE user 200, `GET` deleted user 404, `DELETE /users` 405 `Allow: GET`), `/auth/me` without token 401. Interplay: user holds role → 409; after the user is soft-deleted via 0042 → role deletable 200 |
| XRD-32 | PASS | run1 | 5 users hold the role → 409; after soft-revoking all → 200; a second role after physically removing the `user_roles` rows → 200 |
| XRD-33 | PASS | run4 | DB container stopped: 503 SERVICE_UNAVAILABLE envelope after 30.0 s (Hikari wait), no internals; after restart the next DELETE → 200 |
| XRD-34 | N/A | - | rate limit deferred to 0036 |
| XRD-35 | PASS | run3, surefire | no JWT (`eyJ`) in the app log; 6 ERROR lines, all from my 3 deliberate trigger failures (stack traces server-side only; response bodies clean). In the scratchpad copy `ModuleBoundaryTest` 3/3, `RoleHardDeleteRuleTest` 2/2, `UserHardDeleteRuleTest` 2/2 pass |

## Counts
35 test cases: **33 passed / 0 failed / 0 blocked / 1 N/A (XRD-34)** (XRD-21, XRD-27 passed with a note, XRD-30 partly, see below). Underneath, 143 assertions ran (85 + 22 + 34 + 2): 143 passed / 0 failed. Four first-run assertion errors in my own harness (wrong key sort, a DELETE without body that legitimately deleted the role before the `Content-Length: 0` check, a DB-wide check that did not exclude soft-deleted users, a wrong PATCH field name for `/users`) were fixed in the scripts and the suites re-run from scratch; none was a product defect.

## FAIL details
None.

## Observations (not failures)
1. **XRD-21 wording vs `denyAll`.** The case expects 404/405 for a restore route, the ticket/XRD-27 say multi-segment paths stay `denyAll`, and `denyAll` answers 401 UNAUTHORIZED even for an authenticated ADMIN. The same happens for `/users/{id}/x` (pre-existing behavior). I read the two as compatible (no restore API exists) and recommend the BA accept 401 in XRD-21.
2. **`Allow` header order** on `/roles/{id}` is `DELETE, PATCH`. The ticket and docs write `PATCH, DELETE`; the existing tests compare it as a set. Harmless, but the text in the ticket Outcome claims the literal order.
3. `INVALID_REQUEST` for a DELETE with a body carries the shared message "…có ít nhất một trường cần cập nhật" (already raised by java-api as an Owner/PM decision).
4. DB-down 503 only after ~30 s (default Hikari wait); same as 0045.
5. With `lock_timeout` 3 s the wait is confirmed at 3.0 s; the response message is neutral (no SQL).

## Not verified
- `UNSUPPORTED_TOKEN_TYPE` 401 code (no usable token variant found at this layer).
- Flyway checksum equality of V1-V8 against a previous database and `git diff` of `db/migration` (no git commands were run; the directory holds exactly V1-V8).
- Login/CAPTCHA and `/auth/*` flows beyond `/auth/me` without a token.
- 429 (XRD-34, deferred).
- The full Maven suite (1849 tests) was not re-run; only the three ArchUnit/module tests.
