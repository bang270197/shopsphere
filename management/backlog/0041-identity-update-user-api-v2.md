# Backlog 0041: Identity — cập nhật API `PATCH /api/v1/users/{id}` theo design v2.0

**Status:** Awaiting Owner  ·  **Priority:** High  ·  **Surfaces:** java-api  ·  **Doc tier:** Full  ·  **Doc lead:** java-api  ·  **Test cases:** [docs/backlog-0041-identity-update-user-v2/test-cases.md](../docs/backlog-0041-identity-update-user-v2/test-cases.md)  ·  **Opened:** 2026-12-29
**Epic:** ShopSphere Identity & RBAC (quản lý user). **Mở rộng:** ticket 0040 (đã đóng, body bất biến nên mở ticket mới). **Phụ thuộc:** 0040, 0039.

## Context / problem
Owner viết lại design update user thành v2.0 ([design-update-user.md](../decisions/design-update-user.md)) và chốt bốn điểm (2026-12-29), ghi ở [ADR 0027](../decisions/0027-update-user-api-v2-contract.md). Cần chỉnh code, test và tài liệu của 0040 cho khớp. Mâu thuẫn thì ADR 0027 thắng. **Read first:** ADR 0026 và 0027, design v2.0, ticket 0040 (Outcome + `docs/backlog-0040-identity-update-user/`), `backend/documents/coding-conventions.md` mục 10F.

**Auto-persisted:** No — Owner viết lại design và chốt trực tiếp 4 điểm (response gọn, body rỗng → `INVALID_REQUEST`, thứ tự 404 → self → validate body, chỉ kiểm permission) qua hội thoại 2026-12-29.

## Thay đổi so với 0040
1. **Response gọn:** `data{id, username, email, status, updatedAt, revokedSessions}` (bỏ `roles`, `createdAt`, `lastLoginAt`, `passwordChangedAt`); `revokedSessions` đếm đúng số token bị thu hồi trong request (0 khi no-op, chỉ đổi username/email, hay hết phiên). Writer trả số này, DTO/mapper mới thay cho `UserDetailResponse` ở đường PATCH (không đổi `GET /users/{id}`).
2. **Body rỗng:** `{}` và không có body → `400 INVALID_REQUEST`; bỏ `EMPTY_UPDATE_REQUEST` (xóa khỏi `ErrorCode`, test, tài liệu nếu không còn nơi dùng).
3. **Thứ tự:** 401 → 403 `FORBIDDEN` → `INVALID_UUID` → `404` → `403 SELF_UPDATE_NOT_ALLOWED` → validate body → (transaction) khóa → trùng → ADMIN cuối → ghi. Cập nhật mọi test đã giả định "validate body trước 404 / self".
4. Giữ nguyên mọi điểm khác của 0040/ADR 0026 (xem ADR 0027 điểm 5). Không thêm migration.

## Việc cần làm (TDD)
1. Test đỏ trước cho từng thay đổi: response gọn (không có trường thừa; `revokedSessions` đúng 0/n), body rỗng → `INVALID_REQUEST`, thứ tự mới (body sai + self → 403; body sai + id không tồn tại → 404; body sai + id hợp lệ khác mình → 400), rồi sửa mã (`UpdateUserRequest`, writer/service, controller, DTO/mapper, `ErrorCode`).
2. Sửa test cũ của 0040 cho khớp v2 (UU-15, UU-07, UU-08, các ca kiểm `data`); hồi quy 0038/0039 và đua ghi (UU-38, UU-40) giữ xanh.
3. **Tài liệu:** `use-case.md`, `api-design-java-api.md` v2.0 ở `docs/backlog-0041-identity-update-user-v2/` (flowchart, sequence mới, bảng truy vết), cập nhật `coding-conventions.md` mục 10F, `01-overview.md`, `backend/README.md` (`curl`, response mẫu), `docs/INDEX.md`; ghi chú đầu `docs/backlog-0040-.../api-design-java-api.md` rằng đã được thay một phần bởi 0041 (không xóa nội dung cũ).

## Ngoài phạm vi
`429` (0036); gán/gỡ role, xóa mềm user; frontend; đồng nhất quy tắc username với đăng ký (CANDIDATES); migration.

## Verification
`sh ./mvnw -B clean verify` BUILD SUCCESS (số test ≥ mức hiện có, 0 lỗi, `ModuleBoundaryTest` xanh); `git diff` V1–V4 rỗng; chạy ứng dụng profile dev trên Postgres 16 thật và `curl` các ca mới (response gọn, `revokedSessions` 3 khi khóa user có 3 token, 0 khi no-op, `{}` → `INVALID_REQUEST`, self + body sai → 403, id lạ + body sai → 404). `qa` chạy test case mới, hồi quy 0040 (đua ghi, rollback), thử phá bản sao, 3 lần `clean verify`.
**Quy tắc agent:** như ticket 0040 (không lệnh git ghi, không sửa V1–V4, build trên bản sao rsync ở scratchpad, `DOCKER_HOST=unix://$HOME/.kiri/run/docker.sock`, dọn tiến trình, không đụng java cổng 18081, không sửa STATUS.md và ADR).

## Outcome
**Trạng thái:** java-api xong, chờ `qa` và PM kiểm. **Docs:** [use-case](../docs/backlog-0041-identity-update-user-v2/use-case.md) · [api-design-java-api](../docs/backlog-0041-identity-update-user-v2/api-design-java-api.md) (flowchart, 2 sequence, state diagram, bảng truy vết UV-01..29) · [test-cases](../docs/backlog-0041-identity-update-user-v2/test-cases.md); ghi chú "đã được thay một phần bởi 0041" ở đầu api-design 0040 (nội dung cũ giữ nguyên); cập nhật `backend/documents/coding-conventions.md` (mục 10F), `architecture/01-overview.md`, `backend/README.md` (mục User update, `curl`, response mẫu), `docs/INDEX.md`.

**Đã làm (TDD: test đỏ trước, chạy xác nhận đỏ rồi mới sửa mã):** bước đỏ có khung `UserUpdateResponse`/`UserUpdateMapper`/`requireUpdatable` rỗng và hành vi cũ: 19 test đỏ đúng lý do (`UpdateUserRequestTest` 5, `UserUpdateApiIntegrationTest` 5, `UserUpdateServiceTest` 3, `UserUpdateWriterTest` 2, `UserUpdateSecurityTest` 3, `UserUpdateErrorCodeTest` 1); sau đó sửa mã, xanh.
- **Response gọn:** `UserUpdateResponse(id, username, email, status, updatedAt, revokedSessions)` + `UserUpdateMapper` (MapStruct) thay `UserDetailResponse` ở đường PATCH; `GET /users/{id}` không đổi. Writer trả `revokedSessions` = `revokeActiveReturningFamilies(...).size()` (đếm **token**, không đếm family; metadata `ACCOUNT_LOCKED/DISABLED.revokedSessions` cùng giá trị). Hai request song song không đếm trùng: dòng user bị khóa nên request sau thấy `LOCKED` (no-op), và `UPDATE ... RETURNING` chỉ trả dòng do chính nó đổi.
- **Body rỗng:** `{}`, không body, chỉ khoảng trắng → `INVALID_REQUEST`; `EMPTY_UPDATE_REQUEST` xóa khỏi `ErrorCode` (grep mã nguồn/test chỉ còn chuỗi trong `UserUpdateErrorCodeTest.emptyUpdateRequestCodeIsGone`); thông điệp `INVALID_REQUEST` viết lại để bao cả body rỗng.
- **Thứ tự:** `UserUpdateService.requireUpdatable(actor, target)` (`@PreAuthorize user:update`, đọc không khóa `findByIdAndDeletedAtIsNull`, 404 rồi self 403, 503 cho lỗi hạ tầng) được controller gọi sau `StrictUuid.parse` và trước `UpdateUserRequest.parse`; writer vẫn kiểm lại 404/self dưới `FOR UPDATE`. Thứ tự khóa (dòng đích, rồi advisory) không đổi.
- **Test cũ sửa:** `UpdateUserRequestTest` (rỗng → `INVALID_REQUEST`), `UserUpdateApiIntegrationTest` (FIELDS 6 khóa; UU-15, UU-07/08 mở rộng; "body trước 404" thành "404/self trước body"; `data.roles` bỏ; so sánh GET chỉ các trường chung), `UserUpdateSecurityTest`, `UserUpdateWriterTest` (đếm token), `UserUpdateServiceTest` (constructor + `requireUpdatable`), `UserUpdateErrorCodeTest`. Test mới: UV-04..09, 13..18, 20..23 (integration, HTTP thật, trong đó đua song song 12 vòng `[0, 3]`), ordering ở tầng security (mock service), `requireUpdatable` 4 test, `revokedSessionsEqualsRowsRevokedByThisRequest`, `responseHasExactlySixComponents`. Hồi quy 0038/0039 và các test đua ghi/rollback của 0040 (UU-38, 40, 41, 42) giữ nguyên, xanh.

**Test:** `DOCKER_HOST=unix://~/.kiri/run/docker.sock sh ./mvnw -B clean verify` (bản sao rsync ở scratchpad, chạy 2 lần): `Tests run: 1518, Failures: 0, Errors: 0, Skipped: 0` · `BUILD SUCCESS` (trước đó 1497, +21); `ModuleBoundaryTest` 3, `ControllerRulesTest` 4, `LoggingRulesTest` 3, `UserHardDeleteRuleTest` 2, 0 lỗi. `git diff -- backend/src/main/resources/db` rỗng (V1–V4 nguyên vẹn, không migration).

**Chạy thật:** jar từ bản sao, profile `dev`, cổng 18086 trên Postgres 16-alpine thật (cổng 55441, container `qa41-pg` đã xóa; tiến trình java đã dừng; không đụng java 18081), dữ liệu giả, token HS256 tự ký bằng khóa dev. Kết quả: đổi email `200` `no-store` `data` đúng 6 khóa, `revokedSessions:0`; khóa user có 3 refresh token → `200 LOCKED`, `revokedSessions:3`, token ACTIVE 3 → 0; khóa lại (no-op) `200`, `revokedSessions:0`, `updatedAt` giữ nguyên; mở khóa `revokedSessions:0`; `{}` và không body → `400 INVALID_REQUEST`; self + `{"status":"FOO"}` → `403 SELF_UPDATE_NOT_ALLOWED`; UUID lạ + body sai → `404 USER_NOT_FOUND`; user khác + body sai → `400 VALIDATION_ERROR`; `abc` + body sai → `400 INVALID_UUID`; CUSTOMER + `abc` + body sai → `403 FORBIDDEN`; đổi email + vô hiệu hóa user có 2 token → `revokedSessions:2`; `GET /users/{id}` vẫn User Detail đầy đủ (`roles`, `createdAt`...). Log ứng dụng: 0 dòng chứa email, `Bearer` hay token.

**Điểm lệch / quyết định (mặc định an toàn theo ADR 0027, không sửa ADR/design/STATUS/0040):**
1. **`revokedSessions` đếm token (hàng), không đếm family** (ADR 0027 điểm 1: "số refresh token chuyển trạng thái"; v1.0 đếm family trong metadata sự kiện). Hiện hai cách chỉ khác khi một family có nhiều token (chưa có API refresh). Nếu Owner muốn đếm family cần quyết định riêng.
2. **Thông điệp `INVALID_REQUEST` đổi** ("Nội dung yêu cầu không hợp lệ: cần một đối tượng JSON đọc được và có ít nhất một trường cần cập nhật"); mã không đổi. Tìm không thấy tài liệu/test nào ghi chết thông điệp cũ.
3. **Bước đọc trước body là truy vấn không khóa**; chấp nhận TOCTOU vì writer kiểm lại dưới khóa dòng.
4. Không có mâu thuẫn cần Owner. Còn mở từ 0040: đồng nhất quy tắc username với đăng ký (`CANDIDATES.md`), `429` (0036).

**Harness delta:** None.
