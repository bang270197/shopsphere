**Verdict:** PASS

# QA report — ticket 0043: `GET /api/v1/roles` + migration V6 `role:read`

- **Ticket:** [backlog/0043-identity-list-roles-api.md](../../backlog/0043-identity-list-roles-api.md) · [use-case](use-case.md) · [test-cases](test-cases.md) (XR-01..24) · [api-design](api-design-java-api.md) · [ADR 0029](../../decisions/0029-list-roles-api-contract.md) · [design](../../decisions/design-list-role.md)
- **Date:** 2026-12-30 · **Verifier:** qa (hộp đen, không sửa mã sản phẩm, không chạy lệnh git ghi)
- **Môi trường:** macOS, Java 21, Postgres 16.16 thật (Docker qua `~/.kiri/run/docker.sock`). Ứng dụng: jar profile `dev` build từ bản rsync của `backend/` (chưa commit) ở scratchpad, chạy ở cổng 18093 (DB chính), 18094 (DB mới/đăng nhập thật), 18095/18096 (mutant). Flyway của chính ứng dụng áp V1–V6. JWT tự ký HS256 bằng khóa dev `<redacted-local-dev-secret>` (claim `perms` lấy từ DB thật), cộng đăng nhập thật có CAPTCHA (đọc ảnh bằng Read). Dữ liệu giả. Không đụng java cổng 18081. Container (`qa43-pg`, `qa43-pgf`) và tiến trình java của qa đã dọn.
- **Evidence:** [qa-evidence/](qa-evidence/) — script `q.py`, `run1.py`, `run2.py`, `cap.py`, `mutchk.py`, `mut43.py`, `migmut.py`; output `run*-output.txt`, `run*-requests.log` (token đã thay `<redacted-token>`), `mig-*.txt`, `mutation-results.txt`, `clean-verify-*.txt`, `log-scan.txt`, `app-main-run.log`.

## 1. `sh ./mvnw -B clean verify` x3 (bản rsync ở scratchpad, `DOCKER_HOST` Kiri)
| Lần | Tests | Failures | Errors | Skipped | Kết quả | Thời gian |
|---|---|---|---|---|---|---|
| 1 | 1622 | 0 | 0 | 0 | BUILD SUCCESS (exit 0) | 2:12 |
| 2 | 1622 | 0 | 0 | 0 | BUILD SUCCESS (exit 0) | 2:10 |
| 3 | 1622 | 0 | 0 | 0 | BUILD SUCCESS (exit 0) | 2:11 |

Khớp số dev báo (1622, +35 so với 1587). Mỗi lần: `RoleListApiIntegrationTest` 15, `RoleListSecurityTest` 7, `RoleReadMigrationTest` 4, `RoleListServiceTest` 6, `RoleMapperTest` 3, `ModuleBoundaryTest` 3, `ControllerRulesTest` 4 đều xanh. Test flaky có sẵn `UserDetailSecurityTest.malformedIdIs400WithoutEcho` **không gặp** trong 3 lần (3/3 xanh). Chi tiết: `qa-evidence/clean-verify-summary.txt`, `clean-verify-exit-codes.txt`. `git diff HEAD` của V1–V5 rỗng; `git status` chỉ thêm `V6__identity_role_read_permission.sql`.

## 2. Migration V6 (Flyway thật của ứng dụng, Postgres 16)
- **DB đã ở V5 có dữ liệu** (4 user gồm 1 đã xóa mềm, role, 5 refresh token, 4 sự kiện; app chạy với `SPRING_FLYWAY_TARGET=5` rồi chạy lại không target): lịch sử V1–V5 checksum không đổi (`-2001703358, 1225207720, 1765517362, 1891298917, -1945524663`), V6 `success=true` (checksum `-1704311835`). Băm md5 `users, roles, user_roles, refresh_tokens, user_security_events` **trước = sau**; `permissions` 13→14, `role_permissions` 19→20. ADMIN 14 quyền (gồm `role:read`), STAFF 3, CUSTOMER 3; `role:read` có đúng 1 bản (`resource=role`, `action=read`).
- **Chạy lại:** khởi động lại ứng dụng (Flyway no-op) và chạy tay file V6 hai lần: snapshot y hệt, không lỗi, history vẫn 6 dòng (`mig-rerun-result.txt`).
- **DB mới V1→V6:** thành công, ADMIN 14, STAFF 3, CUSTOMER 3, `role:read` 1 bản.
- **Ca biên (QA):** V5 đã chèn tay `role:read` + cấp ADMIN → V6 không lỗi, vẫn 1 quyền, 1 bản cấp; V5 có `role:read` đã xóa mềm → V6 thêm bản mới hiệu lực, ADMIN có đúng 1 bản cấp hiệu lực (`mig-edge-cases.txt`).
- => **XR-21 PASS.** Evidence: `mig-history-*.txt`, `mig-snap-*.txt`, `mig-*roleperms.txt`, `mig-edge-cases.txt`.

## 3. Bảng kết quả XR-01..24 (HTTP thật)
| ID | Status | Evidence | Notes |
|---|---|---|---|
| XR-01 | PASS | run1 | 200, 3 phần tử `ADMIN, CUSTOMER, STAFF`, bằng đúng kết quả truy vấn DB (so cả giá trị). Test-cases hiện đã ghi đúng thứ tự này (xem mục 7) |
| XR-02 | PASS | run1 | 403 `FORBIDDEN` cho: token ADMIN cũ không `role:read`, chỉ `role:manage`, `perms` rỗng, `ROLE:READ`, `role:read2`, `role:*` |
| XR-03 | PASS | run1, run4 | STAFF (perms từ DB, và đăng nhập thật) → 403 |
| XR-04 | PASS | run1, run4 | CUSTOMER (perms từ DB, và đăng nhập thật) → 403 |
| XR-05 | PASS | run1 | 401 `MISSING_ACCESS_TOKEN`, `no-store` |
| XR-06 | PASS | run1 | 401 `ACCESS_TOKEN_EXPIRED` |
| XR-07 | PASS | run1 | rác/sai chữ ký → `INVALID_ACCESS_TOKEN`; chuỗi dạng refresh token → `UNSUPPORTED_TOKEN_TYPE`; thêm: iss lạ → 401 INVALID, Basic/`Bearer`/`Bearer ` rỗng → 401 MISSING |
| XR-08 | PASS | run2 | xóa mềm hết role → 200 `{"success":true,"data":[]}`, `no-store`; khi đó STAFF vẫn 403, không token vẫn 401 |
| XR-09 | PASS | run2 | custom role (`isSystem=false`, `isAssignable=false`) cùng 3 role seed (`isSystem=true`) |
| XR-10 | PASS | run2 | role custom và role system (CUSTOMER) xóa mềm không có trong kết quả; tạo lại cùng `code` chỉ hiện bản mới (id mới); đổi tên/`updated_at` hiện ngay (không cache cũ) |
| XR-11 | PASS | run2 | cùng `created_at` → `code ASC`; `created_at` khác nhau thì `created_at` trội hơn `code` (`ZZ_EARLY` đầu, `AA_LATE` cuối) |
| XR-12 | N/A | — | hoãn sang 0036 theo test-cases/ADR 0029 điểm 6 |
| XR-13 | PASS | run1, run2 | mỗi phần tử đúng 8 khóa; body gốc chỉ `success, data, timestamp`; không `permissions/deletedAt/version` |
| XR-14 | PASS | run2 | `description` NULL → `"description":null` (khóa vẫn có); chuỗi rỗng giữ `""` |
| XR-15 | PASS | run1 | `createdAt/updatedAt/timestamp` khớp ISO-8601 UTC `...Z` |
| XR-16 | PASS | run1 | `Cache-Control: no-store` ở 200; 401, 403, 405 cũng `no-store` (403/401 do Spring Security: `no-cache, no-store, max-age=0, must-revalidate`) |
| XR-17 | PASS | run1 | thiếu/rỗng/sai định dạng `X-Client-Message-Id` → 400 `CLIENT_MESSAGE_ID_INVALID` trước 401 (kể cả không token, token rác, POST). Ghi nhận: response 400 này không có `no-store` (XR-16 chỉ yêu cầu 200/403) |
| XR-18 | PASS | run2 | bật `log_statement=all`: 5 request 401/403 (không token, rác, STAFF, CUSTOMER, ADMIN cũ) + 4 request POST/DELETE bị chặn 401/403 + thiếu header: 0 truy vấn chạm `roles` (còn 2 dòng `statement` do chính helper psql của qa) |
| XR-19 | PASS | run1 | `?page=1&keyword=x&sort=name`, `page=-1&size=abc`, `size=0`, `id=1' or 1=1--`, `code=ADMIN`, `%00`, 3000 ký tự, `<script>`: đều 200 bằng không tham số, không echo |
| XR-20 | PASS | run1 | POST/PUT/PATCH/DELETE (có/không body) ADMIN → 405 `METHOD_NOT_ALLOWED`, `Allow: GET`, `no-store`; không token → 401, STAFF → 403 (đúng 401→403→405); bảng `roles` không đổi |
| XR-21 | PASS | mục 2 | |
| XR-22 | PASS | run4 | **Thật:** DB ở V5, ADMIN đăng nhập thật (CAPTCHA) → JWT `perms` 13 quyền không `role:read`; nâng app lên V6 (cùng khóa ký) → token cũ **403**; đăng nhập lại → JWT 14 quyền có `role:read` → 200 3 role. STAFF/CUSTOMER đăng nhập thật → perms không có `role:read` → 403 |
| XR-23 | PASS | run2 | mỗi lần ADMIN gọi: đúng 1 truy vấn trên `roles` (8 cột, `deleted_at IS NULL`, `order by created_at, code`), không JOIN, không đụng `permissions`; 303 role vẫn 1 truy vấn, đủ 303 phần tử, ~5–10 ms |
| XR-24 | PASS | run3, log-scan | dừng DB: **503 `SERVICE_UNAVAILABLE`** dạng bao, `no-store`, không lộ jdbc/postgres/SQL/stack; 401/403 vẫn đúng khi DB dừng; khởi động lại DB thì 200 lại. Quét log ứng dụng (1194 dòng): 0 `eyJ`, 0 `Bearer`, 0 mật khẩu/secret, 0 stack trace; 2 dòng ERROR đều là lỗi DB cố ý, chỉ ghi tên lớp exception. `ModuleBoundaryTest` xanh (mục 1) |

## 4. Ca QA bổ sung (không đổi verdict)
- **QA-01** role có `role:read` nhưng không có role ADMIN (token CUSTOMER+`role:read`) → 200 (chỉ kiểm permission, ADR 0029 điểm 2) — PASS.
- **QA-02** token không có claim `perms` → 401 `UNSUPPORTED_TOKEN_TYPE`; `perms` kiểu chuỗi → 401 `INVALID_ACCESS_TOKEN` (hành vi của bộ xác thực chung) — ghi nhận.
- **QA-03** route lân cận: `/roles/`, `/roles/{uuid}`, `/roles/ADMIN`, `/roles//`, `/roles/permissions`, `/Roles`, `/api/v2/roles`, `/roles`, `/roles;x=1`, `/roles.json` → đều 401 `UNAUTHORIZED` (cả với token ADMIN đủ quyền), không 405, không lộ dữ liệu (khớp "401/403/404, không 405" trong api-design). `HEAD` ADMIN 200, `OPTIONS` 200 `Allow: GET,HEAD,OPTIONS` (ghi nhận, 405 vẫn `Allow: GET`). `Accept` `text/xml`/`text/html`/`*/*` đều trả JSON 200 (`run1.routes`, `run1-output.txt`).
- **QA-04** thứ tự cùng `created_at` đi theo collation của DB (`en_US.utf8`: `aaa_lower` đứng trước `AAA_QA`, `Bbb_mixed` giữa `ADMIN` và `CUSTOMER`), không phải thứ tự byte; với mã role chữ hoa của seed không ảnh hưởng. Ghi nhận.
- **QA-05** mốc thời gian có phần giây nguyên được serialize không có phần lẻ (`2020-01-01T00:00:00Z`), còn lại có mili giây (`.192Z`); DB lưu micro giây nên API cắt về mili giây. Cả hai đều ISO-8601 UTC hợp lệ; frontend nên parse chuẩn, không dựa vào độ dài chuỗi.
- **QA-06** seed `ADMIN.isAssignable=true` (khác ví dụ design `false`), API trả đúng DB — đúng ADR 0029 điểm 4.

## 5. Hồi quy 0038–0042 (cùng ứng dụng, V6)
- `reg-run5` (script 0042): **37/37 PASS** — GET `/users` (401/403/200, status sai 400); GET detail; PATCH (email, tự sửa 403, khóa có token → `revokedSessions`, status sai 400, quyền riêng lẻ, khóa ADMIN cuối 409); 405 của `/users` và `/users/{id}`; thứ tự 401→403→405.
- `reg-run1` (script 0042, DELETE `/users/{id}`): **44/44 PASS** — xóa mềm, `revokedSessions`, sự kiện `ACCOUNT_DELETED`, tự xóa 403, ADMIN cuối 409, 401/403/400/404, body bị bỏ qua…
- Đăng nhập/đăng ký/CAPTCHA thật chạy bình thường sau V6 (mục XR-22). Chi tiết: `reg5-output.txt`, `reg42-output.txt`.

## 6. Kiểm bằng mutant (`mut43.py`, `migmut.py`; mỗi mutant build thật trên bản sao, chạy jar thật, `mutchk.py` kiểm hơn 25 điều kiện)
**Ứng dụng: 20 mutant, 18 bị giết, 2 sống (đều tương đương).**
| Mutant | Kết quả |
|---|---|
| M01b bỏ lọc `deleted_at` (cả JPQL lẫn `@SQLRestriction`) | KILLED (role xóa mềm xuất hiện) |
| M02 `created_at DESC` · M03 chỉ `code` · M04 bỏ `code` tiebreak · M05 `code DESC` | KILLED (thứ tự) |
| M06 SecurityConfig đòi `role:manage` | KILLED (token chỉ `role:read` bị 403); *lần chạy đầu sống vì checker của qa thiếu ca này, đã bổ sung* |
| M07 SecurityConfig `authenticated()` (còn `@PreAuthorize`) · M09 `permitAll` | KILLED chỉ bởi thứ tự 405 sau 403 (lớp thứ hai `@PreAuthorize` vẫn chặn 403 cho GET) |
| M08 bỏ cả SecurityConfig lẫn `@PreAuthorize` | KILLED (STAFF/CUSTOMER/ADMIN cũ vào được) |
| M10 SecurityConfig chỉ GET (405 thành 401/403) · M11 bỏ matcher Bearer cho `/roles` | KILLED |
| M12 thêm trường `permissions` vào `RoleResponse` | KILLED ngay khi biên dịch (MapStruct: `Unmapped target property`) |
| M13 hoán đổi `isSystem`/`isAssignable` · M17 hoán đổi `createdAt`/`updatedAt` · M18 `name`=`code` | KILLED (so với DB) |
| M14 `description` null → `""` | KILLED |
| M15 cắt còn 2 phần tử · M19 danh sách rỗng → 503 | KILLED |
| **M01a** bỏ `where deleted_at is null` chỉ ở JPQL | **SỐNG, tương đương**: entity `Role` còn `@SQLRestriction("deleted_at IS NULL")` (SQL sinh ra có điều kiện hai lần), M01b bỏ cả hai thì bị bắt |
| **M16** bỏ header `no-store` ở controller | **SỐNG, tương đương**: Spring Security tự thêm `Cache-Control: no-cache, no-store, ...` cho mọi response (như nhận xét ở 0042) |

**Migration V6: 5 mutant, 5 bị giết** (kiểm trên DB mới và DB V5 có sẵn `role:read` chèn tay): MV1 cấp thêm cho STAFF · MV2 bỏ `NOT EXISTS` (ứng dụng không khởi động được ở ca V5+chèn tay) · MV3 sai mã `role:view` · MV4 không cấp cho ADMIN · MV5 cấp nhầm CUSTOMER. Kết quả: `mutation-results.txt`.

## 7. Nhận xét / điểm cần PM
1. **Test-cases vs use case:** không có mâu thuẫn còn lại. Ticket (Outcome) nhắc `test-cases.md` XR-01 ghi thứ tự "CUSTOMER/STAFF/ADMIN", nhưng bản hiện tại đã ghi đúng "ADMIN, CUSTOMER, STAFF"; qa đã kiểm đúng thứ tự này (ADR 0029: `created_at ASC, code ASC`).
2. **503 thay vì 500:** khi dừng DB (không có truy vấn đang chạy) ứng dụng trả **503 `SERVICE_UNAVAILABLE`** đúng thiết kế (api-design chỉ cho phép 500 khi DB dừng giữa truy vấn, như 0033–0042; ca "giữa truy vấn" không dựng được hộp đen).
3. **Token ADMIN cấp trước V6 nhận 403 tới khi đăng nhập lại** (xác nhận bằng token thật: 13 quyền → 403; đăng nhập lại → 14 quyền → 200). Frontend/ops cần ghi vào ghi chú nâng cấp.
4. `/api/v1/roles/{id}` và các đường dẫn con trả 401 `UNAUTHORIZED` ngay cả với ADMIN (route chưa tồn tại, `denyAll`), khớp thiết kế hiện tại; khi mở API role chi tiết sau này cần mở matcher.
5. Response 400 `CLIENT_MESSAGE_ID_INVALID` không có `Cache-Control: no-store` (như 0042; XR-16 chỉ yêu cầu 200/403). Không phải lỗi của 0043; có thể thống nhất ở ticket chung.
6. Flaky có sẵn `UserDetailSecurityTest.malformedIdIs400WithoutEcho` không tái hiện trong 3 lần `clean verify`; vẫn nên mở bug nhỏ như dev đề xuất.

## 8. Không kiểm được (Not verified)
- XR-12 (429): hoãn sang 0036.
- 500 khi DB dừng **giữa** truy vấn (chỉ dựng được "DB dừng trước truy vấn" = 503; ca còn lại do test của dev phủ).
- Chỉ ký bằng khóa dev và đăng nhập thật với dữ liệu giả; không có môi trường prod. Không kiểm đồng thời nhiều nút/ứng dụng.
- Frontend không thuộc phạm vi.

## 9. Tổng kết
**Counts (XR-01..24):** 23 passed / 0 failed / 0 blocked (+1 N/A: XR-12 hoãn 0036). Ca QA bổ sung: không có FAIL (6 ghi nhận). `clean verify`: 3/3 xanh (1622 test). Hồi quy 0038–0042: 37/37 và 44/44. Mutation: ứng dụng 18/20 bị giết (2 sống tương đương), migration 5/5.
Verdict rule: không có P0/P1 hay UC nào FAIL, không có ca BLOCKED → **PASS**.
