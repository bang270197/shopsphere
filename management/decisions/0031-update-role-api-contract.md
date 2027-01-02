# ADR 0031: Hợp đồng API `PATCH /api/v1/roles/{id}` (sửa custom role)

**Status:** Accepted
**Date:** 2026-12-31
**Owner:** Owner (bang270197)

## Context
Owner viết [design-update-role.md](design-update-role.md) v1.0 (Approved). Đối chiếu code và ADR 0013–0030: `ROLE_UPDATED` đã có trong `SecurityEventType`; chưa có cột `version` ở `identity.roles`, chưa có mã lỗi `ROLE_NOT_FOUND`, `SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED`, `ROLE_UPDATE_CONFLICT`; `/api/v1/roles/{id}` đang `denyAll`; thông điệp `INVALID_UUID` đang nói "mã người dùng". File design bị cắt ở cuối (mục 11 "Audit & Transaction" dừng giữa chừng), phần thiếu suy từ mục 8, 9. PM chốt mặc định theo tiền lệ; mâu thuẫn thì ADR 0031 thắng.

## Decision
Triển khai đúng design, cộng:
1. **Migration V8:** `ALTER TABLE identity.roles ADD COLUMN version bigint NOT NULL DEFAULT 0` (đúng design 7.1); an toàn trên dữ liệu có sẵn; V1–V7 không sửa. `Role` thêm `@Version`.
2. **Mã lỗi mới:** `ROLE_NOT_FOUND` (404), `SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED` (403), `ROLE_UPDATE_CONFLICT` (409). Thông điệp không echo giá trị.
3. **Chỉ kiểm permission `role:manage`** (claim `perms`), không kiểm thêm role ADMIN (như ADR 0027–0030). STAFF/CUSTOMER bị 403.
4. **Thứ tự đúng design 6.2** (khác `PATCH /users`): `X-Client-Message-Id` (400) → 401 → 403 `FORBIDDEN` → `400 INVALID_UUID` → đọc/validate body (`INVALID_REQUEST` / `UNSUPPORTED_FIELD` trước mọi validation giá trị / `VALIDATION_ERROR`) → `404 ROLE_NOT_FOUND` → `403 SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED` → transaction. Hệ quả chấp nhận: body sai trên role không tồn tại/system role ra 400 trước 404/403; quyền được kiểm trước khi truy vấn role đích.
5. **Body (presence-aware, đọc JSON thô như `UpdateUserRequest.parse`):** chỉ `name`, `description`, `isAssignable`. Không có body/hỏng/không phải object/khóa trùng/`{}` → `400 INVALID_REQUEST` (design bảng 6 và 3.4: "body rỗng"). Trường lạ (`code`, `id`, `isSystem`, `permissions`, mốc thời gian, …) → `400 UNSUPPORTED_FIELD`. `name`: không `null`/rỗng/toàn khoảng trắng, trim, 1–100; `description`: `null`, rỗng hay toàn khoảng trắng → `null`, trim, ≤ 255; `isAssignable`: chỉ boolean thật, không `null`, không ép kiểu. Kiểu sai/giá trị sai → `VALIDATION_ERROR`. NUL và ký tự điều khiển C0 (trừ tab, LF, CR) cùng DEL bị chặn ở `name`/`description` như ticket 0044.
6. **No-op:** sau chuẩn hóa không khác dữ liệu hiện tại → không UPDATE, không đổi `updated_at`/`version`, không audit, vẫn `200` với role hiện tại (kiểm system role trước, nên system role no-op vẫn 403).
7. **Có thay đổi:** `updated_at` và `version` tăng; audit `ROLE_UPDATED` (`user_id` NULL, `actor_user_id` = người gọi, `result=SUCCESS`, metadata `roleId`, `roleCode`, `changes{field:{oldValue,newValue}}` chỉ gồm trường đổi, kèm `clientMessageId` như các audit trước; không token/secret) trong cùng transaction; audit hỏng → rollback.
8. **Khóa lạc quan (design 7.3):** client không gửi version; hai request đồng thời cùng đọc một `version`, request ghi sau bị `ObjectOptimisticLockingFailureException` → `409 ROLE_UPDATE_CONFLICT` (không `500`, không ghi đè). Phạm vi bảo vệ là hai transaction chồng nhau, không phải ghi từ trạng thái cũ do client giữ lâu; thêm `If-Match`/version trong request để sau.
9. **`isAssignable`:** chỉ đổi cờ; không thu hồi/gán role của user; việc API gán role kiểm cờ thuộc ticket sau.
10. **`SecurityConfig`:** `PATCH /api/v1/roles/*` cần `role:manage`; `/roles/{id}` với method khác PATCH: 401 → 403 (cần `role:read`, như `/roles` ở 0044) → `405` với `Allow: PATCH`; `GET /roles/{id}` vẫn chưa có (405). Đoạn nhiều tầng (`/roles/x/y`) vẫn `denyAll`.
11. **`INVALID_UUID` đổi thông điệp trung tính** ("Mã định danh không đúng định dạng UUID") vì dùng chung cho user và role; cập nhật test cũ; mã và status không đổi.
12. **Hoãn `429`** (10/phút/user, 30/phút/IP) sang 0036 như ADR 0024–0030. `500` thay vì `503` khi DB dừng giữa transaction chấp nhận như 0033–0044.

## Consequences
- Role có `code` bất biến; đổi tên/mô tả không ảnh hưởng token đã cấp (JWT chỉ chứa mã vai trò).
- Đặt `isAssignable=false` chưa có tác dụng chặn gán cho tới khi có API gán role.
- Người dùng nhận `409 ROLE_UPDATE_CONFLICT` có thể gọi lại; hai ADMIN sửa đồng thời khác trường cũng có thể bị 409.
- Chưa giới hạn tần suất tới khi xong 0036.
