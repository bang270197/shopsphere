# ADR 0028: Hợp đồng API `DELETE /api/v1/users/{id}` (xóa mềm user)

**Status:** Accepted
**Date:** 2026-12-29
**Owner:** Owner (bang270197)

## Context
Owner viết thiết kế [design-delete-user.md](design-delete-user.md) v1.0 (Approved). Đối chiếu với code và ADR 0015–0027: một số tên/giả định khác code; PM hỏi Owner hai điểm (2026-12-29), phần còn lại PM chốt mặc định. Mâu thuẫn thì ADR 0028 thắng.

## Decision
Triển khai đúng design, cộng:
1. **Quyền `user:delete` thêm bằng migration V5 (Owner chốt):** V5 chèn quyền `user:delete` (`resource=user`, `action=delete`) vào `identity.permissions` và cấp cho role ADMIN trong `role_permissions`; thêm `USER_DELETE` vào `PermissionCode`. V1–V4 **không sửa**. V5 phải idempotent an toàn với dữ liệu hiện có (chạy được trên DB đã có user/role), không đụng quyền khác. ADMIN từ 12 lên 13 quyền; cập nhật mọi test/tài liệu nêu "12 quyền".
2. **Sự kiện audit dùng `ACCOUNT_DELETED` có sẵn (Owner chốt)**, thiết kế gọi là `USER_DELETED`; không thêm giá trị enum. Metadata: `source=ADMIN_MANUAL`, `oldStatus`, `deletedAt`, `revokedSessions`; không lưu username/email/mật khẩu/token.
3. **Chỉ kiểm permission `user:delete`** (claim `perms`), không kiểm thêm role ADMIN (như ADR 0027 điểm 4). Token ADMIN đã cấp **trước V5** chưa có `user:delete` trong `perms` cho tới khi đăng nhập lại (tối đa 15 phút với access token): chấp nhận.
4. **Thứ tự kiểm tra:** 401 → `403 FORBIDDEN` (`user:delete`) → `400 INVALID_UUID` → `404 USER_NOT_FOUND` → `403 SELF_DELETE_NOT_ALLOWED` → transaction: khóa dòng user đích (`FOR UPDATE`, đọc lại, đã xóa → 404) → advisory lock + `LastAdminGuard` (`409 LAST_ACTIVE_ADMIN_PROTECTED`) → `markDeleted` → thu hồi refresh token → ghi sự kiện. Thứ tự khóa theo coding-conventions mục 10F (dòng user đích trước, advisory sau).
5. **Không có body:** body nếu client gửi kèm bị bỏ qua (không đọc, không echo); không có trường `reason`.
6. **Hoãn `429 TOO_MANY_REQUESTS`** như ADR 0024–0027: gộp vào 0036.
7. **Thu hồi phiên:** bảng `identity.refresh_tokens` (V3) thay cho `refresh_sessions`; V3 không có cột lý do thu hồi, nên lý do `USER_DELETED` của design chỉ ghi ở metadata audit (không migration cột). `revokedSessions` = số refresh token chuyển trạng thái trong chính request (đếm token như ADR 0027).
8. **Response:** `200` `data{id, deleted:true, deletedAt, revokedSessions}`, không có username/email; `Cache-Control: no-store`. `deletedAt` = giá trị ghi vào cột `deleted_at`; `updated_at` cũng cập nhật.
9. **Sau khi xóa:** username/email không tái sử dụng (V4); `user_roles` và `roles` giữ nguyên; user xóa mềm không được tính ADMIN ACTIVE; `GET /users`, `GET /users/{id}`, `PATCH` đều coi là không tồn tại (404/vắng); đăng nhập bị từ chối như user không tồn tại.
10. `Allow` của 405 trên `/users/{id}` thành `GET, PATCH, DELETE` (so theo tập); `DELETE /users` (không id) vẫn 405.
11. Lỗi `500` thay vì `503` khi DB dừng giữa chừng chấp nhận như 0033–0041; `503` ánh xạ như 0038–0041.

## Consequences
- Access token đã cấp của user bị xóa vẫn dùng được tới khi hết hạn (tối đa 15 phút), ADR 0020/0024; refresh token thì bị thu hồi ngay.
- Không khôi phục được user trong MVP; username/email bị "đốt" vĩnh viễn.
- Chưa có giới hạn tần suất: token ADMIN bị đánh cắp xóa hàng loạt user cho tới khi xong 0036.
- Mọi API sau này làm giảm số ADMIN ACTIVE (gỡ role ADMIN) phải dùng chung `LastAdminGuard` và thứ tự khóa.
