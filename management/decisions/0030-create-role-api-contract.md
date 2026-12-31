# ADR 0030: Hợp đồng API `POST /api/v1/roles` (tạo custom role)

**Status:** Accepted
**Date:** 2026-12-31
**Owner:** Owner (bang270197)

## Context
Owner viết [design-create-role.md](design-create-role.md) v1.0 (Design Baseline). Đối chiếu code và ADR 0013–0029: `role:manage` đã có (V2, ADMIN đã được cấp), `ROLE_CREATED` và `UNSUPPORTED_FIELD` đã có, `fail-on-unknown-properties` đã bật; còn thiếu mã lỗi `ROLE_CODE_ALREADY_EXISTS` và chỉ mục duy nhất đúng như design (V2 chỉ có `ux_roles_code ON roles(code) WHERE deleted_at IS NULL`). PM chốt mặc định, mâu thuẫn thì ADR 0030 thắng.

## Decision
Triển khai đúng design, cộng:
1. **Migration V7** thay chỉ mục: tạo `uq_roles_code ON identity.roles (UPPER(code))` **không** điều kiện `deleted_at`, rồi xóa `ux_roles_code` của V2 (V2 bất biến, chỉ V7 đổi). Idempotent/an toàn với dữ liệu hiện có (3 role seed viết hoa); nếu dữ liệu đang có hai code trùng không phân biệt hoa/thường (kể cả đã xóa mềm) thì migration thất bại rõ ràng, không tự sửa dữ liệu. Không đổi bảng/cột khác, không quyền mới (ADMIN đã có `role:manage`).
2. **Mã lỗi mới `ROLE_CODE_ALREADY_EXISTS`** (409): trùng role hiện có, đã xóa mềm, hay system role. Thông điệp không echo giá trị `code`.
3. **Chỉ kiểm permission `role:manage`** (claim `perms`), không kiểm thêm role ADMIN (như ADR 0027–0029). STAFF/CUSTOMER bị 403.
4. **Thứ tự:** `X-Client-Message-Id` (400) → 401 → 403 `FORBIDDEN` → đọc body (thiếu/không đọc được → `400 INVALID_REQUEST`; trường lạ → `400 UNSUPPORTED_FIELD`; `{}`/sai giá trị → `400 VALIDATION_ERROR`) → chuẩn hóa → transaction (kiểm trùng, ghi, audit). Khác `PATCH /users` (body rỗng → `INVALID_REQUEST`), ở đây `{}` là `VALIDATION_ERROR` đúng design. Trường lạ không im lặng bỏ qua, kể cả `isSystem`, `isAssignable`, `permissions`, `id`, `createdAt`...
5. **Chuẩn hóa/kiểm tra:** `code` trim + UPPERCASE (Locale.ROOT), regex `^[A-Z0-9_]{4,50}$`; `name` trim, 1–100; `description` trim, rỗng → `null`, tối đa 255. Kiểu sai (số/mảng/object cho chuỗi) → `VALIDATION_ERROR`, không ép kiểu.
6. **Chống đua:** kiểm trùng bằng truy vấn rồi insert; vi phạm `uq_roles_code` từ request đồng thời được bắt và đổi thành `409 ROLE_CODE_ALREADY_EXISTS` (không 500); transaction hỏng không để lại role hay audit.
7. **Ghi:** `id` do backend sinh, `is_system=false`, `is_assignable=true`, không tạo `role_permissions`. Audit `ROLE_CREATED` (`user_id` NULL, `actor_user_id` = người gọi, `result=SUCCESS`, metadata `roleId, roleCode, roleName, isSystem=false` + `clientMessageId` như các audit trước) trong cùng transaction.
8. **Response:** `201` `data` = `RoleResponse` dùng chung với 0043 (8 trường), header `Location: /api/v1/roles/{id}` và `Cache-Control: no-store`. `GET /roles/{id}` vẫn chưa có (đường con vẫn chặn); `Location` chỉ là URI định danh.
9. **405:** `/api/v1/roles` cho method khác GET/POST trả `405` với `Allow: GET, POST` (so theo tập), sau 401 → 403; `GET` vẫn `role:read` (ADR 0029), `POST` cần `role:manage`.
10. **Hoãn rate limit 429** (10/phút/user, 30/phút/IP) sang 0036 như ADR 0024–0029: hợp đồng đã khai báo mã lỗi.
11. `500` thay vì `503` khi DB dừng giữa chừng chấp nhận như 0033–0043; `503` ánh xạ như trước.

## Consequences
- Code của role (kể cả đã xóa mềm) không bao giờ dùng lại; không đổi tên code sau khi tạo.
- Đổi quyền ADMIN chỉ có hiệu lực khi access token hết hạn (tối đa 15 phút).
- Chưa giới hạn tần suất tạo role tới khi xong 0036.
- Role mới chưa có permission và chưa gán được cho user cho tới khi có các API tương ứng.
