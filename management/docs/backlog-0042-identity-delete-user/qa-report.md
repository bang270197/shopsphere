**Verdict:** PASS

# QA report — ticket 0042: `DELETE /api/v1/users/{id}` (xóa mềm) + migration V5 `user:delete`

- **Ticket:** [backlog/0042-identity-delete-user-api.md](../../backlog/0042-identity-delete-user-api.md) · [use-case](use-case.md) · [test-cases](test-cases.md) (XD-01..38) · [ADR 0028](../../decisions/0028-delete-user-api-contract.md)
- **Date:** 2026-12-29 · **Verifier:** qa (black-box, không sửa mã sản phẩm, không lệnh git ghi)
- **Môi trường:** macOS, Java 21, Postgres 16.16 thật (Docker qua `~/.kiri/run/docker.sock`). Ứng dụng: jar profile `dev` build từ bản sao rsync của `backend/` (cổng 18092), JWT tự ký HS256 bằng khóa dev `<redacted-local-dev-secret>`, claim `roles`/`perms` (có `user:delete`), dữ liệu giả. Không đụng java cổng 18081. Container/tiến trình của qa đã dọn.
- **Evidence:** [qa-evidence/](qa-evidence/) (script `q.py`, `run1/2/3/5.py`, `cap.py`, `mut42.py`; output `run*-output.txt`, `mutation-results.txt`, `mig-*.txt`, `clean-verify-*.txt`, `app-main-run.log`).

## 1. `sh ./mvnw -B clean verify` x3 (bản sao rsync ở scratchpad)
| Lần | Tests | Failures | Errors | Skipped | Kết quả | Thời gian |
|---|---|---|---|---|---|---|
| 1 | 1587 | 0 | 0 | 0 | BUILD SUCCESS (exit 0) | 2:09 |
| 2 | 1587 | 0 | 0 | 0 | BUILD SUCCESS (exit 0) | 2:04 |
| 3 | 1587 | 0 | 0 | 0 | BUILD SUCCESS (exit 0) | 2:09 |

`ModuleBoundaryTest` (3), `UserHardDeleteRuleTest` (2), `UserDeleteMigrationTest` (4) xanh. Khớp số dev báo (1587). Chi tiết: `qa-evidence/clean-verify-summary.txt`, `clean-verify-exit-codes.txt`. => **XD-36 PASS**.

## 2. Migration V5 (Flyway thật, Postgres 16)
- `git diff HEAD` V1–V4 rỗng (cả 4 file bằng HEAD); `git status` chỉ thêm `V5__identity_user_delete_permission.sql`.
- **DB đã ở V4 có dữ liệu** (4 user gồm 1 đã xóa mềm, role, 5 refresh token gồm 1 đã thu hồi, 4 sự kiện; `SPRING_FLYWAY_TARGET=4`) rồi lên V5 bằng chính app: V1–V4 checksum không đổi (`-2001703358, 1225207720, 1765517362, 1891298917`), V5 `success=t`. Băm md5 các bảng `users, roles, user_roles, refresh_tokens, user_security_events` **trước = sau** (nguyên vẹn); `permissions` 12→13, `role_permissions` 18→19. ADMIN 13 quyền gồm `user:delete`; STAFF 3, CUSTOMER 3 (không đổi). Chạy lại Flyway: không lỗi, snapshot y hệt, history vẫn 5 dòng.
- **DB mới V1→V5:** thành công, ADMIN đúng 13 quyền (`...,user:delete,user:read,user:update`), STAFF/CUSTOMER 3.
- Thêm (QA): DB đã chèn tay `user:delete` + cấp ADMIN ở V4 rồi lên V5 → không lỗi, vẫn đúng 1 quyền, 1 bản cấp (idempotent).
- **XD-27 PASS, XD-28 PASS.** Evidence: `mig-history-*.txt`, `mig-snap-*.txt`, `mig-fresh-roleperms.txt`.

## 3. Bảng kết quả XD-01..38 (HTTP thật)
| ID | Status | Evidence | Notes |
|---|---|---|---|
| XD-01 | PASS | run1 | 200, 4 khóa đúng, `no-store`, `deleted_at`/`updated_at` đặt |
| XD-02 | PASS | run1 | LOCKED 200, `oldStatus=LOCKED` |
| XD-03 | PASS | run1 | DISABLED 200 |
| XD-04 | PASS | run1 | 404, không thêm sự kiện (cả user xóa bằng SQL) |
| XD-05 | PASS | run1 | 403 `SELF_DELETE_NOT_ALLOWED`, dữ liệu nguyên |
| XD-06 | PASS | run1 | 409, không đổi, token không bị thu hồi |
| XD-07 | PASS | run1 | `data.deletedAt` = `deleted_at` = `updated_at` (mili giây) |
| XD-08 | PASS | run1 | 3 ACTIVE + 1 đã thu hồi → `revokedSessions=3`; ca thêm: token hết hạn chưa thu hồi / cùng family → đếm theo token |
| XD-09 | PASS | run1 | 0 |
| XD-10 | PASS | run1 | `user_roles` y nguyên, không soft-delete liên kết |
| XD-11 | PASS | run1 | đúng 1 `ACCOUNT_DELETED`, actor/user/result/metadata đúng |
| XD-12 | PASS | run1 | không xóa vật lý |
| XD-13 | PASS | run3 | trigger Postgres: lỗi ghi sự kiện / UPDATE refresh_tokens / UPDATE users → 500 dạng bao, snapshot không đổi (deleted_at NULL, token, 0 sự kiện, roles), không lộ chi tiết; gỡ trigger thì xóa lại 200 |
| XD-14 | PASS | run2 | 2 và 6 request song song x40: luôn 1x200 + 404, đúng 1 sự kiện, `revokedSessions` đúng 3; 4 user khác nhau song song: tổng đúng |
| XD-15 | PASS | run1 | không có trong `GET /users`; GET/PATCH detail 404 |
| XD-16 | PASS | run4 | đăng nhập thật (CAPTCHA đọc bằng Read): xóa bằng token ADMIN thật → `revokedSessions=1`, token ACTIVE 0; đăng nhập lại user đã xóa = 401 `INVALID_CREDENTIALS` cùng thông điệp với user không tồn tại, không cookie. Không có endpoint refresh trong ứng dụng nên "dùng lại refresh token" chỉ kiểm được ở DB (đã thu hồi) |
| XD-17 | PASS | run1 | 5 dạng token → đúng mã 401, `no-store`, không đổi dữ liệu |
| XD-18 | PASS | run1 | 4 loại token x (id thật/lạ/`abc`) = 12 tổ hợp đều 403 `FORBIDDEN` |
| XD-19 | PASS | run1 | 7 dạng sai → 400 `INVALID_UUID`. Ghi nhận: `{uuid}` bị Tomcat từ chối 400 HTML trước ứng dụng, giống GET/PATCH (không do 0042) |
| XD-20 | PASS | run1 | 404 |
| XD-21 | PASS | run1 | self + id đã xóa → 404; self + id không tồn tại → 404 |
| XD-22 | PASS | run1 | PATCH sang username/email đã xóa (kể cả khác hoa/thường) → 409; register với username/email cũ → 409 |
| XD-23 | PASS | run2 | 2 ADMIN xóa nhau x40: luôn (200,409), còn 1 ADMIN; 3 ADMIN vòng tròn x40: 2x200 + 409; 3 ADMIN do bên ngoài xóa x40: 2x200 + 409; 5 ADMIN 10 luồng x15: luôn còn 1 ADMIN ACTIVE; không 500 |
| XD-24 | PASS | run1 | 200, còn 1 ADMIN |
| XD-25 | PASS | run2 | xóa A vs khóa B x40 luôn (200,409); 4 thao tác trộn x40: luôn ≥1 ADMIN ACTIVE, không 500 |
| XD-26 | PASS | run1, QA-11 | ADMIN LOCKED/DISABLED → 200, kể cả khi không còn ADMIN ACTIVE khác |
| XD-27 | PASS | mig-* | mục 2 |
| XD-28 | PASS | mig-* | mục 2 |
| XD-29 | PASS | run4 | ADMIN đăng nhập thật sau V5: JWT `roles=[ADMIN,CUSTOMER]`, 13 `perms` gồm `user:delete` |
| XD-30 | PASS | run1 | body `{reason,userId}`, JSON hỏng, text/plain, mảng: đều 200, bỏ qua, không echo, `userId` trong body không đổi đích |
| XD-31 | PASS | run1 | response không có username/email/hash/token; metadata sự kiện không có `@`/token; lỗi đều `no-store` |
| XD-32 | PASS | run1 | thiếu hoặc sai `X-Client-Message-Id` → 400 `CLIENT_MESSAGE_ID_INVALID` (trước cả 401). Ghi nhận: response 400 này không có `no-store` (đúng ngoại lệ test-case) |
| XD-33 | PASS | run1, run5 | POST/PUT `/users/{id}` → 405 `Allow` = {GET, PATCH, DELETE}; `DELETE /users` → 405 `Allow: GET`; thứ tự 401→403→405 đúng |
| XD-34 | PASS | run3 | dừng container DB: 500 dạng bao (ADR 0028 điểm 11 chấp nhận), không lộ jdbc/postgres; khởi động lại → xóa lại 200. Ánh xạ 503 chỉ kiểm bằng test của dev (xem Not verified) |
| XD-35 | PASS | app log | 4924 dòng log: 0 email, 0 username đã xóa (0/705), 0 hash token (0/…), 0 `eyJ`/`Bearer`/mật khẩu; metadata 694 sự kiện xóa: 0 chứa `@`/password/token; 5 dòng ERROR đều là lỗi cố ý (4 trigger + DB dừng) |
| XD-36 | PASS | mục 1 | ArchUnit, ModuleBoundary, hồi quy trong 3 lần verify |
| XD-37 | PASS | run4 | access token của user đã xóa còn dùng được tới `exp` (`GET /users` 200); `/auth/me` với token đó cho 403 `ACCOUNT_NOT_ACTIVE`. Ghi nhận theo ADR 0028 |
| XD-38 | PASS | run2 | DELETE vs PATCH email/username/status cùng user x40: DELETE luôn 200, PATCH 200 (thắng trước) hoặc 404, đúng 1 sự kiện xóa, token ACTIVE = 0, không 500; 2 delete + 2 patch x20 ổn |

## 4. Ca QA bổ sung (không đổi verdict)
QA-01 TOCTOU: user bị xóa mềm bởi transaction khác sau pre-read → 404, 0 sự kiện · QA-02 đọc lại trạng thái sau khi chờ khóa dòng (`oldStatus=LOCKED`) · QA-03 token bị thu hồi bởi tx khác trong lúc chờ → `revokedSessions=2` · QA-04 ADMIN kia bị khóa (commit) lúc đang chờ → 409, đích nguyên · QA-05 400/403 không chờ khóa dòng · QA-06 chờ khóa 6 giây vẫn hoàn tất · QA-10 xóa STAFF/CUSTOMER khi không còn ADMIN ACTIVE → 200 · QA-11 xóa ADMIN LOCKED/DISABLED khi không còn ADMIN ACTIVE khác → 200 · XD-18b chỉ kiểm permission (token CUSTOMER có `user:delete` xóa được; ADMIN thiếu `user:delete` bị 403). Tất cả PASS (run1, run3).

## 5. Hồi quy 0038–0041 (`run5.py`): 37/37 PASS
GET `/users` (401/403/200, status sai 400); GET detail (200, `abc` 400, lạ 404, đã xóa 404, 403, 401); PATCH (email 200, tự sửa 403, khóa có token → `revokedSessions=2`, status sai 400, chỉ `user:update` 200, chỉ `user:read` 403, khóa ADMIN cuối 409); 405 POST/PUT `/users/{id}` với `Allow` = {GET, PATCH, DELETE} và `/users` với POST/PUT/DELETE/PATCH `Allow: GET`; thứ tự 401→403→405.

## 6. Kiểm khung đua bằng mutant (`mut42.py`, 27 mutant trên bản sao, build thật; đua ghi + run1 + run3 chạy trên từng mutant)
**KILLED 23 / 28 dòng kết quả** (D17 chạy lại sau khi bổ sung ca QA-11 → KILLED, nên thực tế 24 killed, 4 sống):
D01b bỏ kiểm self (cả hai nơi) · D02 bỏ LastAdminGuard · D03 đảo thứ tự self/404 · D04 bỏ thu hồi token · D05 `revokedSessions` luôn 0 · D06 đếm đôi · D07a/c/d bỏ hoặc đổi `hasAuthority('user:delete')` · D08 xóa user đã xóa trả 200 · D09 DELETE vật lý · D10 bỏ ghi sự kiện · D11 ghi sự kiện hai lần · D12 bỏ cập nhật `updated_at` · D13 lộ username · D15 bỏ khóa advisory · D17 guard cả với ADMIN không ACTIVE · D18 guard cả với đích không phải ADMIN · D19 đảo actor/user · D20 `oldStatus` cố định · D21 bỏ `@Transactional` · D22 `deleted=false` · D23 metadata lộ email. Mutant bỏ khóa advisory (D15) bị bắt bởi XD-23/25 (kiểm khung đua có hiệu lực).

**Mutant sống (4), đều phân tích là tương đương, không phải lỗ hổng test:**
| Mutant | Lý do |
|---|---|
| D01a bỏ kiểm self ở writer | `requireDeletable` ở service vẫn chặn trước (phòng thủ hai lớp), hành vi quan sát được không đổi; D01b (bỏ cả hai) bị bắt bởi XD-05 |
| D07b bỏ `@PreAuthorize` ở service | `SecurityConfig` vẫn chặn trước controller; D07c (bỏ cả hai) bị bắt bởi XD-18 |
| D14 bỏ `no-store` ở controller | Spring Security tự thêm `Cache-Control: no-cache, no-store...` cho mọi response nên header vẫn có (kiểm cả 200 lẫn lỗi); đo được là phần dư, không phải lỗi sản phẩm |
| D16 `findById` thay `FOR UPDATE` | `softDelete` là một UPDATE có điều kiện `deleted_at IS NULL` nên hai lần xóa không thể cùng thành công, và guard ADMIN cuối dùng khóa advisory (D15 bị bắt); các vòng đua DELETE/PATCH/lock x8 vẫn đúng. Khóa dòng chỉ làm kết quả tuần tự hóa chặt hơn (đọc `oldStatus` mới nhất, QA-02). Không phân biệt được bằng hộp đen với ROUNDS=8; ghi nhận là tương đương thực tế, khóa vẫn nên giữ |

## 7. Đánh giá các điểm dev nêu
1. `LAST_ACTIVE_ADMIN_PROTECTED` dùng chung thông điệp "Không thể khóa hoặc vô hiệu hóa quản trị viên đang hoạt động cuối cùng" khi **xóa** (quan sát ở XD-06): đúng hợp đồng (mã lỗi/HTTP 409 đúng) nhưng thông điệp gây hiểu nhầm cho thao tác xóa. Đề xuất (không chặn): đổi thông điệp trung tính ("không thể làm mất quản trị viên hoạt động cuối cùng") ở một ticket nhỏ, vì là thay đổi hợp đồng.
2. `deletedAt` cắt mili giây: quan sát `data.deletedAt` = `deleted_at` = `updated_at` = metadata `deletedAt`, khớp tuyệt đối (XD-07). Chấp nhận.
3. Token ADMIN cấp trước V5 chưa có `user:delete`: do cơ chế đọc `perms` từ JWT (ADR 0028 điểm 3); token ADMIN tự ký thiếu quyền bị 403 `FORBIDDEN` (XD-18); ADMIN đăng nhập mới có đủ 13 quyền (XD-29). Chấp nhận, hạn tối đa 15 phút.
4. Phát hiện thêm: user đã xóa dùng access token cũ gọi `/auth/me` nhận 403 `ACCOUNT_NOT_ACTIVE` (không phải 401); các API quản trị vẫn dùng được tới `exp` (XD-37, theo ADR). Chưa có 429 (đã hoãn sang 0036).

## 8. Không kiểm được (Not verified)
- Ánh xạ `503 SERVICE_UNAVAILABLE` (chỉ giả lập được ở tầng repository, test của dev); hộp đen ra 500 khi dừng DB, được ADR 0028 điểm 11 chấp nhận.
- Dùng lại refresh token cũ qua endpoint refresh: ứng dụng chưa có endpoint đó; chỉ kiểm trạng thái thu hồi ở DB.
- Giới hạn tần suất (429): ngoài phạm vi.
- Chỉ ký khóa dev; không có môi trường prod.

## 9. Tổng kết
**Counts (XD-01..38):** 38 passed / 0 failed / 0 blocked. Ca QA bổ sung: tất cả PASS. Hồi quy 0038–0041: 37/37. `clean verify`: 3/3 xanh (1587 test). Mutation: 24 killed, 4 sống (tương đương).
Verdict rule: không có P0/P1 hay UC nào FAIL, không có ca BLOCKED → **PASS**.
