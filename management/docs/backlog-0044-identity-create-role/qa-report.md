**Verdict:** PASS

# QA report — ticket 0044: `POST /api/v1/roles` + migration V7 (`uq_roles_code` trên `UPPER(code)`)

- **Ticket:** [backlog/0044-identity-create-role-api.md](../../backlog/0044-identity-create-role-api.md) · [use-case](use-case.md) (UC-1, UC-2) · [test-cases](test-cases.md) (XC-01..35) · [api-design](api-design-java-api.md) · [ADR 0030](../../decisions/0030-create-role-api-contract.md) · [design](../../decisions/design-create-role.md)
- **Date:** 2026-12-31 · **Verifier:** qa (hộp đen, không sửa mã sản phẩm, không chạy lệnh git ghi)
- **Môi trường:** macOS, Java 21, Postgres 16.16 thật (Docker qua `~/.kiri/run/docker.sock`). Ứng dụng: jar profile `dev` build từ bản rsync của `backend/` (chưa commit) ở scratchpad, chạy ở cổng 18110 (DB chính), 18111/18112 (kiểm migration), 18113 (hồi quy 0043 trên DB mới), 18115/18116 (mutant). Flyway của chính ứng dụng áp V1–V7. JWT tự ký HS256 bằng khóa dev `<redacted-local-dev-secret>` (claim `perms` lấy từ DB thật), cộng đăng nhập thật có CAPTCHA (đọc ảnh bằng Read). Dữ liệu giả. Không đụng java cổng 18081. Container (`qa44-pg`, `qa44-pgm`, `qa44-pgf`) và tiến trình java của qa đã dọn.
- **Evidence:** [qa-evidence/](qa-evidence/) — script trong `scripts/` (`q.py`, `run1.py`..`run4.py`, `login1/2.py`, `mutchk44.py`, `mut44.py`, `migmut44.py`, `runmig.sh`...) và `regression/` (bộ hồi quy 0042/0043); output `run*-output.txt`, `run*-requests.log` (token đã thay `<redacted-token>`), `mig-*.txt`, `migdup-*.txt`, `mutation-results.txt`, `clean-verify-*.txt`, `log-scan.txt`, `app-main-run.log`.

## 1. `sh ./mvnw -B clean verify` x3 (bản rsync ở scratchpad, `DOCKER_HOST` Kiri)
| Lần | Tests | Failures | Errors | Skipped | Kết quả | Thời gian |
|---|---|---|---|---|---|---|
| 1 | 1717 | 0 | 0 | 0 | BUILD SUCCESS (exit 0) | 2:22 |
| 2 | 1717 | 0 | 0 | 0 | BUILD SUCCESS (exit 0) | 2:06 |
| 3 | 1717 | 0 | 0 | 0 | BUILD SUCCESS (exit 0) | 2:11 |

Khớp số dev báo (1717, +95 so với 1622). Mỗi lần: `RoleCreateApiIntegrationTest` 28, `CreateRoleRequestTest` 41, `RoleCreateSecurityTest` 12, `RoleCodeUniqueMigrationTest` 4, `RoleCreateServiceTest` 4, `RoleCreateWriterTest` 4, `RoleCreateErrorCodeTest` 2, `ModuleBoundaryTest` 3, `ControllerRulesTest` 4, `UserHardDeleteRuleTest` 2 đều xanh. Test flaky có sẵn `UserDetailSecurityTest.malformedIdIs400WithoutEcho` **không gặp** trong 3 lần (3/3 xanh, 21 test của lớp đó đều qua). `git diff HEAD` thư mục migration rỗng (V1–V6 không đổi), `git status` chỉ thêm `V7__identity_role_code_unique.sql`. Chi tiết: `qa-evidence/clean-verify-summary.txt`.

## 2. Migration V7 (Flyway thật của ứng dụng, Postgres 16)
- **DB mới V1→V7:** thành công; `roles_pkey` + `uq_roles_code ... USING btree (upper((code)::text))` (UNIQUE, không WHERE); `ux_roles_code` không còn. Checksum V1–V6 `-2001703358, 1225207720, 1765517362, 1891298917, -1945524663, -1704311835`, V7 `-494463159` (`mig-history-fresh.txt`).
- **DB đã ở V6 có dữ liệu** (4 user gồm 1 xóa mềm, 5 refresh token, 4 sự kiện, 3 role seed + `custom_lower`, `Legacy_Mixed` và `GONE_ROLE` đã xóa mềm; app chạy `SPRING_FLYWAY_TARGET=6` rồi chạy lại không target): lịch sử V1–V6 giống hệt trước, V7 `success=true`; băm md5 của `users, roles, user_roles, refresh_tokens, user_security_events, permissions, role_permissions` **trước = sau** (`SNAP-IDENTICAL`); chỉ mục cuối cùng **giống hệt** DB mới (`INDEX-SAME-AS-FRESH`), lịch sử giống hệt DB mới.
- **Chạy lại:** khởi động lại ứng dụng (Flyway no-op) và chạy tay file V7 hai lần với `ON_ERROR_STOP=1`: chỉ có NOTICE "already exists, skipping", snapshot y hệt, history vẫn 7 dòng.
- **Ràng buộc có hiệu lực:** chèn `order_manager` + `ORDER_MANAGER` → lỗi `uq_roles_code`; chèn `Gone_Role` khi `GONE_ROLE` đã xóa mềm → lỗi (không tái dùng code đã xóa mềm).
- **DB có hai code chỉ khác hoa/thường** (`dup_role`/`DUP_ROLE`, và `Gone2` đã xóa mềm/`GONE2` — V6 cho phép vì chỉ mục cũ phân biệt hoa/thường): ứng dụng **không khởi động**, lỗi rõ ràng `V7: identity.roles co hai code chi khac hoa/thuong (ke ca role da xoa mem); xu ly thu cong truoc khi migrate`; dữ liệu **nguyên** (md5 trước = sau), lịch sử vẫn 6 dòng (không có dòng V7 thất bại), `ux_roles_code` vẫn còn, `uq_roles_code` không tạo (transaction DDL của Postgres hoàn tác).
- => **XC-31, XC-32 PASS.** Evidence: `mig-*.txt`, `migdup-*.txt`.

## 3. Bảng kết quả XC-01..35 (HTTP thật)
| ID | Status | Evidence | Notes |
|---|---|---|---|
| XC-01 | PASS | run1, run4 | 201, `data` đúng 8 khóa (`id, code, name, description, isSystem, isAssignable, createdAt, updatedAt`), body gốc chỉ `success, data, timestamp`; `isSystem=false`, `isAssignable=true`; `Location=/api/v1/roles/{id}`; `Cache-Control: no-store`; DB đúng 1 dòng. Lặp lại với token đăng nhập thật (CAPTCHA) → 201 |
| XC-02 | PASS | run1 | 403 `FORBIDDEN`, không tạo role/audit: chỉ `role:read`, ADMIN thiếu `role:manage`, `perms` rỗng, `ROLE:MANAGE`, `role:manage2`, `role:*`, chỉ `user:*`+`role:read` |
| XC-03 | PASS | run1, run4 | STAFF (perms từ DB, và đăng nhập thật) → 403 |
| XC-04 | PASS | run1, run4 | CUSTOMER (perms từ DB, và đăng nhập thật) → 403 |
| XC-05 | PASS | run1 | 401 `MISSING_ACCESS_TOKEN`; Basic / `Bearer` / `Bearer ` rỗng → 401 |
| XC-06 | PASS | run1 | hết hạn `ACCESS_TOKEN_EXPIRED`; rác/sai chữ ký/iss lạ/chữ ký rỗng `INVALID_ACCESS_TOKEN`; chuỗi 43 ký tự dạng refresh token **và** token thiếu claim `perms` → `UNSUPPORTED_TOKEN_TYPE` |
| XC-07 | PASS | run1 | không body (có/không Content-Type), chuỗi rỗng, `{`, JSON dở, `[]`, `[{...}]`, `null`, `"abc"`, `123`, `true`, thừa ký tự sau object, hai object, nháy đơn → `400 INVALID_REQUEST`, không tạo role. Khóa JSON trùng (`code` hai lần) → `400 INVALID_REQUEST` |
| XC-08 | PASS | run1 | `{}` → `400 VALIDATION_ERROR` |
| XC-09 | PASS | run1 | thiếu/`null` `code` hoặc `name` → `400 VALIDATION_ERROR`; `details` chỉ nêu tên trường, không echo giá trị |
| XC-10 | PASS | run1 | `ORD`, 51 ký tự, `ORDER-MANAGER`, `ORDER MANAGER`, `ORDER@X`, `.`/`/`, Vietnamese, CJK, emoji, full-width, `ß`, `ı`, ligature `ﬁ`, Kelvin U+212A, `İ` U+0130, NUL, NBSP đầu, xuống dòng giữa, rỗng, toàn khoảng trắng → 400 `VALIDATION_ERROR`, số role không đổi; biên 4 và 50 ký tự → 201 |
| XC-11 | PASS | run1 | name 101/101 sau trim/toàn khoảng trắng/rỗng → 400; 100 ký tự (cả khi có đệm khoảng trắng) → 201, đã trim |
| XC-12 | PASS | run1 | description 256 → 400; 255 (cả khi đệm) → 201; vắng/`null`/`""`/toàn khoảng trắng → 201 với `"description":null` (khóa vẫn có, DB NULL) |
| XC-13 | PASS | run1 | `"  order_manager  "`/`"  Order Manager  "` (và `\t`, `\n`, `\r\n`) → 201, `ORDER_MANAGER`/`Order Manager` đã trim |
| XC-14 | PASS | run1 | chữ thường và Mixed → lưu UPPERCASE |
| XC-15 | PASS | run1, run3 | cùng code, chữ thường, Mixed, có đệm → `409 ROLE_CODE_ALREADY_EXISTS`; không thêm dòng/audit; thông điệp không echo `code`. Bật `log_statement=all`: đường 409 chỉ `BEGIN` + `select exists(... upper(code)=upper($1))` + `ROLLBACK` (4 dòng cuối `run3-pgstmts-409.txt`; `run3-output.txt` ghi FAIL ở dòng này là **lỗi cửa sổ thời gian của script qa** — `docker logs --since` lẫn cả giao dịch tạo role trước đó; đã kiểm tay) |
| XC-16 | PASS | run1 | role xóa mềm (cùng code, chữ thường) → 409; role system `CUSTOMER` xóa mềm → 409 |
| XC-17 | PASS | run1 | `ADMIN`/`admin`/`staff`/`Customer`/`STAFF`/`CUSTOMER`/`"  admin  "` → 409; `ADMIN` + name rỗng → 400 (kiểm tra trước 409) |
| XC-18 | PASS | run1 | `isSystem` (true/false), `isAssignable` (true/false), `is_system` → `400 UNSUPPORTED_FIELD`, `details` tên trường, không tạo |
| XC-19 | PASS | run1 | `permissions` (rỗng/có), `id`, `createdAt`, `updatedAt`, `deletedAt:null`, `version`, `foo`, `Code`, object lạ → `400 UNSUPPORTED_FIELD`; trường lạ + giá trị sai cùng lúc → UNSUPPORTED_FIELD (ưu tiên) |
| XC-20 | PASS | run2 | **54 vòng** đua (cùng code / biến thể hoa-thường / có đệm khoảng trắng; 2, 4, 8, 16, 16, 16 luồng, 3 vòng mỗi cỡ, rào chắn `Barrier`): mọi vòng đúng một 201, còn lại 409 `ROLE_CODE_ALREADY_EXISTS`, không có 5xx, đúng 1 role và 1 audit; thêm 16 luồng code khác nhau → cả 16 đều 201 |
| XC-21 | PASS | run1, run4 | đúng 1 `ROLE_CREATED`: `user_id` NULL, `actor_user_id` = `sub` của token (với đăng nhập thật = id ADMIN thật), `SUCCESS`, `description` "Quản trị viên tạo vai trò", metadata `roleId, roleCode, roleName, isSystem=false, clientMessageId`; không token/secret |
| XC-22 | PASS | run2 | trigger Postgres làm lỗi insert audit → 500 `INTERNAL_SERVER_ERROR` đúng envelope, không lộ SQL/trigger/stack; không role, không audit, số dòng không đổi; bỏ trigger → cùng code `201`. Tương tự với trigger insert role (BEFORE) và AFTER-insert role. Thêm: 8 luồng đua khi trigger audit lỗi → toàn 500, không còn dòng nào |
| XC-23 | N/A | — | hoãn sang 0036 theo test-cases/ADR 0030 điểm 10 |
| XC-24 | PASS | run3 | dừng DB: **503 `SERVICE_UNAVAILABLE`** đúng envelope, không lộ jdbc/postgres/SQL/stack; 401, 403, 400 (validation) vẫn đúng khi DB dừng; bật lại DB → 201 lại |
| XC-25 | PASS | run1, run4 | `role_permissions` của role mới = 0; `GET /roles` (200) có đúng object đó (so bằng nhau từng trường) |
| XC-26 | PASS | run1 | `createdAt`, `updatedAt`, `timestamp` ISO-8601 UTC `...Z`; `createdAt = updatedAt` (cả trong DB); id khớp |
| XC-27 | PASS | run1 | thiếu/rỗng/sai định dạng/quá dài/có khoảng trắng → `400 CLIENT_MESSAGE_ID_INVALID` trước 401 (kể cả không token, token rác, STAFF) |
| XC-28 | PASS | run1, run2 | không token, token rác, STAFF, CUSTOMER, chỉ `role:read`, thiếu header, 405 (PUT), JSON hỏng, validation, UNSUPPORTED_FIELD, kiểu sai: **0 truy vấn** chạm `roles`/`user_security_events` (`log_statement=all`, `run2-pgstmts.txt`); JSON hỏng/trường lạ/409 + STAFF → 403 trước |
| XC-29 | PASS | run1 | PUT/PATCH/DELETE: không token 401, STAFF 403, ADMIN 405 `METHOD_NOT_ALLOWED`, `Allow: GET, POST` (so theo tập), `no-store` |
| XC-30 | PASS | run1 | `text/plain`, form, `application/xml`, không Content-Type → `415 UNSUPPORTED_MEDIA_TYPE`, không tạo role; `application/json; charset=utf-8` → 201 |
| XC-31 | PASS | mục 2 | |
| XC-32 | PASS | mục 2 | |
| XC-33 | PASS | run1, reg43 | `GET` ADMIN 200, chỉ `role:read` 200, chỉ `role:manage` 403, STAFF 403, không token 401; `/roles/{id}`, `/roles/ADMIN`, `/roles/`, `/roles/{id}/permissions` mọi method (GET/POST/PUT/PATCH/DELETE, ADMIN đủ quyền) → 401/403/404, không 2xx/405. Chạy lại bộ 0043 (mục 5) |
| XC-34 | PASS | run1 | `code`: số, thực, bool, mảng, object; `name`: mảng, số, object, bool; `description`: object, số, mảng, bool → `400 VALIDATION_ERROR`, không ép kiểu |
| XC-35 | PASS | log-scan, mục 1 | log ứng dụng 5952 dòng: 0 `eyJ`, 0 `Bearer <token>`, 0 mật khẩu/secret; stack trace chỉ nằm trong log server (không vào response); `ModuleBoundaryTest`, `ControllerRulesTest`, `UserHardDeleteRuleTest` xanh 3/3 |

Use case: **UC-1** (tạo role, luồng chính + lỗi 400/401/403/409/500/503 + biên) — PASS; **UC-2** (hai ADMIN đồng thời cùng code: một 201, một 409, 54 vòng) — PASS.

## 4. Ca QA bổ sung (không đổi verdict)
| ID | Status | Notes |
|---|---|---|
| QA-01 | PASS | Unicode (tiếng Việt, 日本語) trong `name`/`description` lưu và trả lại nguyên vẹn |
| QA-02 | PASS | `name` 60 emoji (120 đơn vị UTF-16, 60 code point) → 201 (độ dài đếm theo code point, khớp `varchar(100)` của Postgres) |
| **QA-03** | **FAIL ở bản đầu, nay PASS (xem mục 10)** | `name` hoặc `description` chứa ký tự NUL (`"n\u0000x"`) → **`500 INTERNAL_SERVER_ERROR`** thay vì `400 VALIDATION_ERROR`. Nguyên nhân: Postgres từ chối `0x00` (`invalid byte sequence for encoding "UTF8": 0x00`, `DataIntegrityViolationException`) ở insert. Rollback đúng (không role, không audit), response đúng envelope không lộ nội bộ, nhưng kích hoạt `ERROR` + stack trace trong log với dữ liệu người dùng gửi (4 lần trong lúc test). `code` có NUL thì bị regex chặn 400 đúng. Đề nghị: chặn ký tự NUL (và có thể ký tự điều khiển) ở `name`/`description` → `VALIDATION_ERROR`. Xem mục 7 |
| QA-04 | PASS (ghi nhận) | surrogate đơn lẻ trong `name` (`\ud800`) → 201, ký tự bị thay khi lưu (không 500) |
| QA-05 | PASS (ghi nhận) | khóa JSON trùng (`"code"` hai lần) → `400 INVALID_REQUEST` (Jackson cấu hình chặn khóa trùng) |
| QA-06 | PASS | trường lạ ưu tiên hơn lỗi validation (`UNSUPPORTED_FIELD` trước `VALIDATION_ERROR`) |
| QA-07 | PASS | thứ tự: validation 400 trước 409 (`ADMIN` + name rỗng → 400) |
| QA-08 | PASS (ghi nhận) | `HEAD /roles` ADMIN 200; `OPTIONS` 200 `Allow: GET,HEAD,POST,OPTIONS`; `TRACE` 400 (hành vi Tomcat chung) |
| QA-09 | PASS | token chỉ `role:manage` (không có role ADMIN, hoặc role CUSTOMER), hoặc `perms` ADMIN nhưng `roles=[CUSTOMER]` → 201: **chỉ kiểm permission** (ADR 0030 điểm 3; cùng tinh thần harness-delta của 0043) |
| QA-10 | PASS (ghi nhận) | `roles` claim rỗng nhưng có `role:manage` → vẫn qua (chỉ kiểm permission) |
| QA-11 | PASS | 16 luồng, 16 code khác nhau → cả 16 đều 201 (không 409 giả) |
| QA-12 | PASS | đua 8 luồng khi trigger audit lỗi → toàn 500, không dòng nào; bỏ trigger → 201 |
| QA-13 | PASS | giao dịch thành công đúng 1 `BEGIN`, `select exists`, 2 `insert` (roles, user_security_events), `COMMIT` (`run2-pgstmts.txt`) |
| QA-14 | ghi nhận | code được `strip()` (Unicode whitespace) chứ không `trim()`: `　`/` ` hai đầu cũng được cắt (NBSP ` ` thì không và bị 400). Khác tinh vi so với chữ "trim" của design, vô hại |

## 5. Hồi quy 0038–0043 (cùng ứng dụng, V7)
- `reg5` (script 0042, GET `/users`, GET detail, PATCH, 405 matrix, thứ tự 401→403→405): **37/37 PASS**.
- `reg1` (script 0042, DELETE `/users/{id}`): **44/44 PASS**.
- Bộ 0043 (`reg43-run1`, `reg43-run2`) chạy trên DB mới V7: **các ca XR-01..19, 21..24 PASS** (19 PASS ở run1; 14 PASS ở run2 gồm XR-08..11, 14, 18, 23). Chênh lệch **có chủ đích** theo 0044: (a) XR-20 mong `Allow: GET` + POST bị 405 → nay POST hợp lệ với `Allow: GET, POST` (ADR 0030 điểm 9); (b) XR-10b "xóa mềm rồi tạo lại cùng code, hiện id mới" nay bị chặn (409) vì code không bao giờ dùng lại (ADR 0030 điểm 1) — script không còn dựng được ca đó (dùng bản vá `reg43-run2-patched.py` khôi phục thay vì tạo lại).
- Đăng ký/đăng nhập/CAPTCHA thật chạy bình thường sau V7 (`run4`: ADMIN 14 quyền gồm `role:manage`+`role:read`, STAFF/CUSTOMER 3 quyền).

## 6. Kiểm bằng mutant (`mut44.py`, `migmut44.py`; mỗi mutant build thật, chạy jar thật, `mutchk44.py` kiểm hơn 35 điều kiện)
**Ứng dụng: 22 mutant, 18 bị giết, 4 sống (đều tương đương hành vi quan sát được).**
| Mutant | Kết quả |
|---|---|
| M01 bỏ UPPER | KILLED (upper, flags, audit...) |
| M03 bỏ bắt unique-violation | KILLED (đua → 500) |
| M04 bỏ ghi audit | KILLED (audit, rollback...) |
| M05 bỏ `@Transactional` | KILLED (trigger audit lỗi để lại role mồ côi) |
| M06 `is_system=true` · M07 `is_assignable=false` | KILLED |
| M08 `POST` cần `role:read` · M19 bỏ matcher POST | KILLED (token chỉ `role:read` vào được) |
| M09 tắt `UNSUPPORTED_FIELD` | KILLED |
| M10 bỏ `Location` · M11 trả 200 thay 201 · M12 audit `user_id`=actor | KILLED |
| M13 bỏ trim · M14 name tối đa 101 · M15 description 256 · M16 code tối thiểu 3 · M17 description trống giữ `""` | KILLED |
| M23 viết hoa rồi mới kiểm regex (`ß`→`SS` lọt) | KILLED |
| **M02** kiểm trùng bỏ qua xóa mềm · **M18** kiểm trùng phân biệt hoa/thường · **M20** bỏ hẳn kiểm trùng | **SỐNG, tương đương**: chỉ mục `uq_roles_code` (UPPER, không WHERE) bắt vi phạm và `translate` đổi thành đúng `409 ROLE_CODE_ALREADY_EXISTS`, rollback sạch — hai lớp bảo vệ độc lập; API không phân biệt được |
| **M22** bỏ `@PreAuthorize` ở service | **SỐNG, tương đương**: `SecurityConfig` (`POST` cần `role:manage`) vẫn chặn trước |

(Không có mutant bỏ `no-store`: `Cache-Control: no-store` thêm 2 chỗ trong controller, patch trùng; Spring Security cũng tự thêm `no-store` như nhận xét ở 0042/0043.)

**Migration V7: 9 mutant, 6 bị giết hoàn toàn + 1 (MV9) bị giết, 2 sống tương đương.** MV1 chỉ mục trên `code` (không UPPER) · MV2 thêm `WHERE deleted_at IS NULL` · MV3 không xóa `ux_roles_code` · MV5 chỉ mục không unique · MV6 đổi tên chỉ mục · MV7 không idempotent · MV9 guard tự sửa dữ liệu thay vì thất bại → KILLED. **MV4** (bỏ khối `DO` guard) và **MV8** (guard bỏ qua bản xóa mềm) **SỐNG, tương đương về kết quả**: `CREATE UNIQUE INDEX` tự thất bại trên dữ liệu trùng (app không lên, dữ liệu nguyên, `ux_roles_code` còn); chỉ thông điệp lỗi rõ ràng của guard là mất — script không kiểm nội dung thông điệp (kiểm tay ở mục 2). Kết quả: `mutation-results.txt`.

## 7. Nhận xét / điểm cần PM
1. **QA-03 (ĐÃ SỬA, kiểm lại ở mục 10):** NUL trong `name`/`description` ra 500 + stack trace log. Không thuộc XC/UC nên không đổi verdict, nhưng nên chặn như `VALIDATION_ERROR` (ví dụ test `CreateRoleRequestTest`). Có thể tồn tại ở các API ghi khác (PATCH users) — chưa kiểm vì ngoài phạm vi.
2. **Thông điệp `INVALID_REQUEST`** hiển thị cho tạo role: "…cần một đối tượng JSON đọc được **và có ít nhất một trường cần cập nhật**" (lệch ngữ nghĩa với tạo mới; dev đã nêu ở Outcome điểm 1). Mã/trạng thái đúng như test-cases.
3. **Test-cases vs use case/ADR:** không có mâu thuẫn. Ghi nhận: XC-29 ghi `Allow: GET, POST` theo tập (đúng; header thực tế "GET, POST"); `PUT/PATCH/DELETE` với token chỉ có `role:manage` ra 403 (không phải 405) vì dòng chung cần `role:read` (dev Outcome điểm 4) — ADMIN có cả hai nên không ảnh hưởng.
4. **XC-30** thực tế là `415 UNSUPPORTED_MEDIA_TYPE` cho mọi Content-Type không phải JSON (và khi thiếu Content-Type) — khớp "415/400 theo quy ước chung".
5. V7 không thêm permission mới (ADMIN đã có `role:manage` từ V2) nên không cần đăng nhập lại như 0043/V6; qa không kiểm riêng token cấp trước V6 cho `POST`.
6. **Response 400 `CLIENT_MESSAGE_ID_INVALID` không có `no-store`** (như 0042/0043; không thuộc XC-01).
7. Flaky có sẵn `UserDetailSecurityTest.malformedIdIs400WithoutEcho` không tái hiện trong 3 lần `clean verify`.

## 8. Không kiểm được (Not verified)
- XC-23 (429): hoãn sang 0036.
- 500 khi DB dừng **giữa** transaction (chỉ dựng được "DB dừng trước truy vấn" = 503; ca còn lại do test của dev phủ).
- Chỉ ký bằng khóa dev và đăng nhập thật với dữ liệu giả; không có môi trường prod; không kiểm nhiều nút/ứng dụng cùng lúc (đua ghi chỉ trên một JVM, nhiều kết nối).
- Frontend không thuộc phạm vi.

## 9. Tổng kết
**Counts (XC-01..35):** 34 passed / 0 failed / 0 blocked (+1 N/A: XC-23 hoãn 0036). UC-1, UC-2: PASS. Ca QA bổ sung: 1 FAIL ngoài verdict ở bản đầu (QA-03 NUL → 500), đã sửa và PASS khi kiểm lại (mục 10); còn lại PASS/ghi nhận. `clean verify`: 3/3 xanh (1717 test). Hồi quy: 0042 37/37 và 44/44, 0043 đạt trừ các điểm đổi có chủ đích. Mutation: ứng dụng 18/22 bị giết (4 sống tương đương), migration 7/9 bị giết (2 sống tương đương).
Verdict rule: không có P0/P1 hay UC nào FAIL, không có ca BLOCKED → **PASS**.

## 10. Kiểm lại QA-03 (backend đã sửa: ký tự điều khiển C0 trừ tab/LF/CR, và DEL, ở `name`/`description`)
Bản rsync mới của `backend/` (chưa commit), dựng jar mới, DB Postgres 16 mới, cổng 18110. Evidence: `qa-evidence/rc-*`, `clean-verify-recheck-qa03.txt`, `scripts/run5-qa03.py`.
- **`clean verify` x1:** BUILD SUCCESS (exit 0), **1726 test**, 0 lỗi/0 fail/0 skipped, 2:07 (khớp số dev báo; +9 so với 1717: `CreateRoleRequestTest` 41→49, `RoleCreateApiIntegrationTest` 28→29). `ModuleBoundaryTest`, `ControllerRulesTest`, `UserHardDeleteRuleTest` xanh; flaky `UserDetailSecurityTest.malformedIdIs400WithoutEcho` không gặp (21/21 xanh).
- **HTTP thật, ADMIN, body JSON escape (`rc-run5-output.txt`, 37/37 PASS):**
  - Với từng trường `name` và `description` và từng giá trị: NUL ở đầu / giữa / cuối, chỉ có NUL, U+0001, U+0008, U+000B, U+000C, U+001B, U+001F, U+007F → **`400 VALIDATION_ERROR`**, `details` chỉ chứa tên trường đó với thông điệp cố định "Không được chứa ký tự điều khiển (kể cả ký tự NUL)", **không echo giá trị** (kiểm bằng marker `MARKERxyz`); số dòng `roles` và số `ROLE_CREATED` **không đổi** sau mỗi ca. Cả hai trường cùng lỗi → `details` có cả `name` và `description`.
  - Hợp lệ vẫn **201**: tab, LF, CR, CRLF ở giữa `name` và `description`; ở hai đầu thì được trim (`name`=`Nm`, `description`=`Dd`).
  - U+0080/U+009F (C1) và Unicode thường (Việt, 日本, emoji) → không 500 (ghi nhận, ngoài phạm vi sửa); `code` chứa NUL/U+0001/DEL vẫn 400.
  - **Log app trong lượt này: 0 dòng ERROR, 0 stack trace** (chỉ WARN nghiệp vụ); toàn log: 0 `invalid byte sequence`, 0 `eyJ`. (12 dòng ERROR còn lại là của ca trigger/DB dừng cố ý ở XC-22/XC-24.)
- **Hồi quy 0044 (XC-01..35) chạy lại trên bản mới:** `run1` **202/202 PASS** (gồm QA-03 nay PASS), `run2` 23 PASS (đua 54 vòng, rollback trigger, XC-28), `run3` XC-24 PASS (503 khi DB dừng, bật lại 201), `run4` 8/8 PASS (đăng nhập thật có CAPTCHA: ADMIN 201, STAFF/CUSTOMER 403, actor đúng). Hai dòng "FAIL XC-15 ... 409 path" của `run2`/`run3` vẫn là lỗi cửa sổ log của script qa (như mục 3); bốn dòng cuối `run3-pgstmts-409.txt` cho thấy `BEGIN`, `select exists`, `ROLLBACK`, không insert.
- **Hồi quy 0042:** `reg5` 37/37, `reg1` 44/44 PASS.
- **Cập nhật bộ 0043 cho ADR 0030** (`regression/reg43-run1-updated-0044.py`, `reg43-run2-updated-0044.py`):
  - `run2` XR-10b trước đây tạo lại cùng code sau xóa mềm và chờ id mới. Nay XR-10b khẳng định chèn lại (cùng hoa/thường và chữ thường) bị `uq_roles_code` từ chối và role vẫn vắng khỏi `GET /roles`; sau đó bỏ xóa mềm đúng dòng cũ để XR-10c tiếp tục. Kết quả: **15 PASS / 0 FAIL**.
  - `run1` XR-20 trước đây chờ `POST` ra 405 `Allow: GET`. Nay `PUT/PATCH/DELETE` ra 405 `Allow {GET, POST}` và `POST` rỗng/sai ra 400 mà không ghi. Kết quả: **20 PASS / 0 FAIL** (XR-20 hết FAIL).
- **Kết luận:** QA-03 **PASS**, không phát sinh lỗi mới. Verdict giữ **PASS**. Container/tiến trình của qa đã dọn; java cổng 18081 không đụng.
