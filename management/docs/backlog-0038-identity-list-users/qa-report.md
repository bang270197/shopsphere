# QA report — ticket 0038 `GET /api/v1/users`

**Ticket:** [backlog/0038-identity-list-users-api.md](../../backlog/0038-identity-list-users-api.md) · **Verdict:** PASS · **Date:** 2026-12-28
**Environment:** rsync copy of `backend/` in scratchpad (not built in `backend/`); `sh ./mvnw -B clean verify` with `DOCKER_HOST=unix://$HOME/.kiri/run/docker.sock`. Run phase: copy `-DskipTests package`, `java -jar` profile `dev`, port 18083, Postgres 16-alpine container `qa38-pg` (port 55438), fake data from `qa-evidence/seed.sql` (61 live users, 1 soft-deleted, ghost soft-deleted role, revoked links, 5 users with the same `createdAt`, 45 bulk users). Tokens: HS256 minted by the QA script with the dev signing secret (claims `sub/iss/aud/iat/exp/roles/perms` like `JwtTokenService`); the real-login path is covered only by the dev's integration test (not re-run via HTTP here). Containers and processes cleaned up; `qa32-pg` and java on 18081 untouched.

## 1. `clean verify` x3 (clean copy)
| Run | Tests | Failures/Errors/Skipped | Result | Time |
|---|---|---|---|---|
| 1 | 1202 | 0/0/0 | BUILD SUCCESS | 1:39 |
| 2 | 1202 | 0/0/0 | BUILD SUCCESS | 1:39 |
| 3 | 1202 | 0/0/0 | BUILD SUCCESS | 1:39 |

`ModuleBoundaryTest` 3/3 each run. 1202 > 1075 (+127). Evidence: `qa-evidence/clean-verify-run{1,2,3}-summary.txt`.
`git diff` / `git status` on `backend/src/main/resources/db` (V1–V4): empty (0 lines).

## 2. Test cases (real HTTP, real Postgres 16)
| ID | Status | Evidence / Notes |
|---|---|---|
| UL-01 | PASS | 200, `data.items` + `data.pagination`, 7 item fields |
| UL-02 | PASS | 401 `MISSING_ACCESS_TOKEN` (Basic scheme also MISSING) |
| UL-03 | PASS | garbage and wrong-signature token: 401 `INVALID_ACCESS_TOKEN` |
| UL-04 | PASS | expired token (iat<exp): 401 `ACCESS_TOKEN_EXPIRED`; expired + bad signature: INVALID (never leaks "expired"). Refresh-shaped token: `UNSUPPORTED_TOKEN_TYPE`. Note: my first token had iat>exp and gave INVALID (my script artifact, not a product bug) |
| UL-05 | PASS | CUSTOMER token: 403 `FORBIDDEN`, body has no user data; `perms: []` and `USER:READ` (wrong case) also 403 |
| UL-06 | PASS | page 0, size 20, 20 items, totalElements 61, totalPages 4 |
| UL-07 | PASS | `page=-1`, `abc`, `1.5`, `0x1`, `%2B1`, `1e1`: 400 VALIDATION_ERROR (details name only the field) |
| UL-08 | PASS | `size=0/101/abc/-5/2.5`: 400; `size=100` and `size=1` OK |
| UL-09 | PASS | |
| UL-10 | PASS | `keyword=example.com` |
| UL-11 | PASS | `CUSTOMER01` / `Customer01` / `customer01` same result |
| UL-12 | PASS | `status=LOCKED` -> only `customer02` |
| UL-13 | PASS | `FOO`, `active`, `DELETED`: 400 |
| UL-14 | PASS | `role=STAFF` -> `multi01` (roles CUSTOMER+STAFF, full list kept), `staff01` |
| UL-15 | PASS | `FOO`, `staff`: 400 (`role=GHOST` also 400) |
| UL-16 | PASS | soft-deleted `customer99` absent from keyword search and from all 61 listed |
| UL-17 | PASS | `["CUSTOMER","STAFF"]` sorted |
| UL-18 | PASS | `roles: []` |
| UL-19 | PASS | `lastLoginAt: null` present; non-null case ISO-8601 UTC |
| UL-20 | PASS | items [], total 0, totalPages 0, hasNext/hasPrevious false |
| UL-21 | PASS | `page=99`: 200, items [], totalElements 61, hasPrevious true |
| UL-22 | PASS | 7 pages of 10: 61 unique ids, `createdAt` DESC, ties by `id` DESC (5 same-createdAt users) |
| UL-23 | PASS | exactly 7 keys; no password/hash/failed/locked/deleted/phone/fullName in raw body |
| UL-24 | PASS (with note) | 200: `no-store`; 400/401/403 (Spring Security): `no-cache, no-store, max-age=0, must-revalidate` (contains no-store). See finding QA-02 |
| UL-25 | PASS | no `X-Client-Message-Id`: 400 `CLIENT_MESSAGE_ID_INVALID`, also with no token (before 401); malformed id also 400 |
| UL-26 | PASS | `keyword=a_b` -> only `a_b` (not `axb`); `%25` -> 0 results; `_` -> only `a_b`; `\` and `back\slash` match the user with a backslash |
| UL-27 | PASS | `%20customer01%20` and `+customer01+` same as untrimmed |
| UL-28 | PASS | `ghost01` (soft-deleted role GHOST) shows only CUSTOMER; `revoked01` (revoked link) `roles: []`; `role=STAFF` excludes both; `role=GHOST` 400 |
| UL-29 | PASS | AND filters; `role=CUSTOMER&status=ACTIVE&keyword=bulk&size=10&page=1`: total 45, 5 pages, hasNext+hasPrevious true |
| UL-30 | PASS | 45 users size 20: pages (20,next,!prev),(20,next,prev),(5,!next,prev), totalPages 3, 45 unique ids |
| UL-31 | PASS | `sort=password_hash`, `orderBy`, `;drop table` in sort: 200, same order; SQL meta in keyword: 200, 0 hits, table intact |
| UL-32 | PASS | `docker pause` DB: 503 `SERVICE_UNAVAILABLE` after 30 s (Hikari timeout), body without details; DB `stop`: 503 x3. See QA-03 |
| UL-33 | PASS | app log (1070 lines): 0 occurrences of `eyJ`, the garbage token, signing secret, hash; "Bearer"/"Authorization" appear only as class names in stack traces; keyword value not logged (log only says `[keyword]` field name) |
| UL-34 | PASS | `customer02` (`locked_until` in the past) still listed under `status=LOCKED` |

Counts: 34 passed / 0 failed / 0 blocked (UL-01..34). Extra QA cases below.

## 3. Dev's points (item 4)
| Point | Observed | Assessment |
|---|---|---|
| `page=2147483647` | 200, `items: []`, totalElements 61, hasPrevious true (also with size=100, `2147483646`). `2147483648` and 20-digit: 400 | OK, no 500 |
| keyword NUL (`%00`, `a%00b`, ` %00`) | 400 VALIDATION_ERROR | OK |
| Empty / blank `status`, `role`, `keyword` (`status=`, `%20`, `role=`) | 200, no filter (61 rows). Also `status=ACTIVE%20`, `role=%20STAFF` accepted after trim; `status=ACTIVE%09` too | **Deviation from the literal rule "invalid value -> 400" (QA-01)**. Common convention (empty = absent) and documented in use-case UC-3, ADR 0024 is silent. Not a failure by my rule; Owner decision. Recommend the contract/ADR states it explicitly |
| 403 before 400 | CUSTOMER token + `page=-1`, `size=500&status=foo`, `keyword=%00`, `page=abc`: all 403. No token: 401; expired token: 401 | OK |
| Logs without token | see UL-33 | OK |
| V1–V4 diff | empty | OK |

## 4. Extra QA cases
| ID | Status | Notes |
|---|---|---|
| QA-01 | OBSERVATION | Empty/whitespace status/role = no filter (see above) |
| QA-02 | OBSERVATION (inherited) | `400 CLIENT_MESSAGE_ID_INVALID` (CorrelationFilter, before Security) has no `Cache-Control`. Body has no personal data. Applies to every `/api/**`, not specific to this API; UL-24 wording "lỗi 4xx của API này" is satisfied for 400-validation/401/403 |
| QA-03 | OBSERVATION (P2) | Query killed mid-flight by DB shutdown (SQLSTATE 57P01 `admin_shutdown`, pooled connection broken) returned `500 INTERNAL_SERVER_ERROR` (1 of 2 `docker stop` trials; 5 other trials 503). Connection-level failure after the transaction started is not classified as 503. Retry works after DB returns (200). Likely same behavior as other endpoints |
| QA-04 | OBSERVATION | Duplicate params: `page=1&page=2` 400; `status=ACTIVE&status=LOCKED` 200 and applies the first (ACTIVE: 59 rows); `keyword=a&keyword=b` 200, merged "a,b" (0 hits). Silent but harmless |
| QA-05 | OBSERVATION | `keyword` of 5000 chars: 200 (0 hits); 100000 chars: Tomcat's HTML `400 Bad Request` (container header limit, not the JSON envelope). No keyword length cap (dev point 3). Low risk; consider `@Size` |
| QA-06 | PASS | POST/PUT/DELETE `/api/v1/users` without matching rules: 401 envelope (no 500) |
| QA-07 | PASS | Unicode keyword (`Đ`): 200 |
| QA-08 | PASS | Two `Authorization` schemes: Basic -> 401 MISSING |

## 5. Mutation testing (copy only; each mutant ran 1 targeted test group: UserList*, Pagination*, StrictIntegerEditor*, SecurityEnvelope*, AccessTokenVerifier*, BearerAuthentication*, ModuleBoundaryTest, ControllerRulesTest)
17 mutants; **11 killed**, 6 survived. Evidence: `qa-evidence/mutation-results.txt`.
- Killed: M2 `_` not escaped, M3 keyword ignores email, M6 status filter ignored, M7 no `id DESC` tie-break, M8 `createdAt ASC`, M11 hasNext off-by-one, M12 hasPrevious wrong, M14 `hasAuthority` removed from SecurityConfig, M15 no trim, M16 NUL guard removed, M17 overflow guard removed.
- Survived (all analysed as equivalent, not test gaps): M1 (drop `deletedAt is null` in spec), M4/M10 (ignore `user_roles.deleted_at`), M5/M9 (ignore `roles.deleted_at`) — `User`, `UserRole`, `Role` carry `@SQLRestriction("deleted_at IS NULL")`, so the explicit predicates are redundant defense in depth; M13 (drop controller `no-store`) — Spring Security then writes `no-cache, no-store, ...`, and the test asserts `contains("no-store")`. I did not run a second-level mutant (remove both the restriction and the predicate); the live HTTP checks UL-16/UL-28 prove the behavior today.

## Not verified
- Real login (ADMIN 200 / CUSTOMER 403) over HTTP with the real CAPTCHA flow: used minted tokens; real login is only in the dev's integration test.
- Performance on large tables (dev point 5: no trigram/sort index; no migration by rule).
- 429 (deferred to 0036), production-like proxy headers.

## Verdict: PASS
All UL-01..34 pass (34/0/0), 3x `clean verify` green with 1202 tests, V1–V4 unchanged, no token in logs. Follow-ups for PM/Owner: QA-01 (empty/blank filters), QA-03 (500 vs 503 mid-query), QA-05 (keyword length cap), and the 400-before-security `Cache-Control` gap (QA-02).

---

## 6. Hồi quy sau bổ sung `keyword` tối đa 100 ký tự (2026-12-28) — Verdict: PASS
**Phạm vi:** spec ticket 0038 (Outcome, khối Owner 2026-12-28), ADR 0024 điểm 7, UL-35..38. Môi trường: bản sao rsync mới ở scratchpad; `clean verify` 1 lần; chạy `java -jar` profile `dev` cổng 18084, Postgres 16-alpine `qa38b-pg` (cổng 55439), dữ liệu giả `qa-evidence/seed.sql` (61 user sống). Token HS256 tự ký bằng khóa dev (như lượt trước). Container và tiến trình đã dọn; java cổng 18081 không đụng.

### 6.1 `clean verify` (1 lần)
1204 test, 0 failure/error/skip, BUILD SUCCESS (1:39), `ModuleBoundaryTest` 3/3. Đúng kỳ vọng 1204. Bằng chứng: `qa-evidence/clean-verify-regress-summary.txt`.

### 6.2 Ca mới (HTTP thật, Postgres 16)
| ID | Status | Quan sát |
|---|---|---|
| UL-35 | PASS | 100 ký tự: 200. 100 ký tự có 2 khoảng trắng mỗi bên: 200 (đếm sau trim). 100 code point ngoài BMP (200 đơn vị UTF-16): 200. `" customer01 "` vẫn trim và khớp đúng `customer01` |
| UL-36 | PASS | 101 ký tự; 101 có khoảng trắng bao quanh; 101 có tab đầu: đều `400 VALIDATION_ERROR`, `details: {"keyword": "Dữ liệu không hợp lệ"}`, body không echo giá trị; 101 code point ngoài BMP: 400; 5000 ký tự: 400 (trước bổ sung là 200, QA-05 nay đã được xử lý). Log app: 0 lần xuất hiện chuỗi keyword, 0 `eyJ` |
| UL-37 | PASS (chỉ ghi nhận) | 100000 ký tự: Tomcat trả HTML `400 Bad Request`, không phải envelope JSON; giới hạn của container, đúng như tài liệu |
| UL-38 | PASS | `status=`, `role=`, `keyword=`, cả ba chỉ khoảng trắng (`%20`), và trộn tab/khoảng trắng: đều 200, totalElements 61 (không lọc) |

### 6.3 Hồi quy nhanh ca cũ (đều PASS)
CUSTOMER token + `page=-1` / `size=500&status=foo` / `keyword` 101: 403 (403 trước 400). Không token: 401 `MISSING_ACCESS_TOKEN`, kể cả khi `keyword` 101 (401 trước 400). Token hết hạn: 401 `ACCESS_TOKEN_EXPIRED`. Thiếu `X-Client-Message-Id`: 400. Mặc định: page 0, size 20, 61 phần tử, 4 trang. `page=99`: items rỗng; `size=101`, `page=abc`: 400. 7 trang x 10: 61 id duy nhất. Lọc: `status=LOCKED` chỉ `customer02`, `status=active` 400, `role=STAFF` gồm `multi01`+`staff01`, `role=FOO` 400, keyword không phân biệt hoa/thường, `a_b` thoát `_`, `%00` 400, tổ hợp `role+status+keyword+size+page` total 45/5 trang, hasNext+hasPrevious true. `keyword` 100 hợp lệ nhưng `page=-1`: 400.
Tổng kịch bản HTTP: 35 kiểm tra, 34 PASS cụ thể + 1 ghi nhận (UL-37), 0 FAIL. Bằng chứng: `qa-evidence/regress-run3.py`, `regress-run3-output.txt`.

### 6.4 Thử phá bản sao (chỉ chạy `UserListQueryTest` + `UserListApiIntegrationTest`, 64 test)
| Mutant (regex của `@Pattern` trên `UserListQuery.keyword`) | Kết quả |
|---|---|
| Control (không đổi) | 64/64 xanh |
| M-A: `{0,100}` đổi `{0,101}` | KILLED: `UserListQueryTest.keywordLengthCapIs100AfterTrim`, `UserListApiIntegrationTest.keywordLengthCapIs100` |
| M-B: `{0,100}` đổi `{0,99}` | KILLED: cùng hai test |
| M-C: bỏ trần (`[^\u0000]*`, giữ chặn NUL) | KILLED: cùng hai test |
Bằng chứng: `qa-evidence/regress-mutation-results.txt`. Bản sao đã bỏ; mã sản phẩm không bị sửa.

### 6.5 V1–V4
`diff -r` giữa `backend/src/main/resources/db` và bản sao: không khác biệt; `git status`/`git diff` trên thư mục này: 0 dòng.

### Counts
UL-35 PASS, UL-36 PASS, UL-37 PASS (ghi nhận), UL-38 PASS: 4 passed / 0 failed / 0 blocked. Hồi quy: tất cả pass. Mutant: 3/3 killed.

### Not verified (bổ sung)
Đăng nhập thật (CAPTCHA) qua HTTP vẫn chưa chạy (dùng token tự ký như lượt trước). QA-02, QA-03 (500 thay vì 503 giữa truy vấn khi DB dừng) giữ nguyên: Owner đã chấp nhận (ADR 0024 điểm 7), không chạy lại. QA-01 và QA-05 đã được Owner/bổ sung xử lý (xác nhận qua UL-38 và UL-36).
