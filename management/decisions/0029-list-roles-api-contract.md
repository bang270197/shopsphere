# ADR 0029: Hợp đồng API `GET /api/v1/roles` (danh sách vai trò)

**Status:** Accepted
**Date:** 2026-12-30
**Owner:** Owner (bang270197)

## Context
Owner viết thiết kế [design-list-role.md](design-list-role.md) v1.0 (Design Baseline), mở nhóm API quản lý Role. Đối chiếu code và ADR 0013–0028: quyền `role:read` **chưa có** (V2 chỉ có `role:manage`), và dữ liệu seed lệch ví dụ trong design. PM chốt mặc định theo tiền lệ ADR 0024–0028; mâu thuẫn thì ADR 0029 thắng.

## Decision
Triển khai đúng design, cộng:
1. **Quyền `role:read` thêm bằng migration V6** (cùng mẫu V5): chèn `role:read` (`resource=role`, `action=read`) vào `identity.permissions`, cấp cho ADMIN; idempotent (`NOT EXISTS`); V1–V5 không sửa; `PermissionCode.ROLE_READ`; số quyền ADMIN 13 → 14, STAFF/CUSTOMER giữ 3. `role:read` độc lập với `role:manage`.
2. **Chỉ kiểm permission `role:read`** (claim `perms`), không kiểm thêm role ADMIN (như ADR 0027/0028). STAFF/CUSTOMER không có quyền nên bị 403. Token ADMIN cấp trước V6 chưa có `role:read` tới khi đăng nhập lại (tối đa 15 phút): chấp nhận.
3. **Thứ tự:** `X-Client-Message-Id` (400) → 401 → 403 `FORBIDDEN` → truy vấn. Query string bị bỏ qua (không 400), không echo.
4. **Dữ liệu trả đúng DB:** seed V2 đặt `ADMIN.is_assignable = true`, khác ví dụ trong design (`false`); API không sửa/ép giá trị, V2 bất biến. Đổi seed (nếu muốn ADMIN không gán được) thuộc ticket quản lý gán role sau.
5. Không phân trang/lọc; sắp xếp cố định `created_at ASC, code ASC`; trả toàn bộ role chưa xóa mềm; `data` là mảng (rỗng → `[]`, 200). Response DTO `RoleResponse` (`id, code, name, description, isSystem, isAssignable, createdAt, updatedAt`), không entity, không permissions/deletedAt; không JOIN `permissions`/`role_permissions`.
6. **Hoãn `429`** như ADR 0024–0028: gộp vào 0036. `Cache-Control: no-store`.
7. **405:** `/api/v1/roles` với method khác GET trả `405 METHOD_NOT_ALLOWED` + `Allow: GET` (sau 401, 403 theo mẫu 0039); các API role sau sẽ mở rộng tập `Allow`.
8. `500` thay vì `503` khi DB dừng giữa truy vấn chấp nhận như 0033–0042.

## Consequences
- Đổi quyền/vô hiệu hóa ADMIN chỉ có hiệu lực khi access token hết hạn (tối đa 15 phút).
- `role:read` cấp cho ADMIN; nếu sau này muốn cấm cấp cho role khác phải thêm vào tập "chỉ-ADMIN" (`PermissionCode`), chưa làm.
- Chưa giới hạn tần suất tới khi xong 0036.
