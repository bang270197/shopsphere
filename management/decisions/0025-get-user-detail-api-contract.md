# ADR 0025: Hợp đồng API `GET /api/v1/users/{id}` (chi tiết user)

**Status:** Accepted
**Date:** 2026-12-28
**Owner:** Owner (bang270197)

## Context
Owner viết thiết kế [design-get-detail-user.md](design-get-detail-user.md) (Approved). Đối chiếu với code và ADR 0015–0024: một số mã lỗi chưa có, một số điểm phụ thuộc cơ chế đã có từ 0038. Mâu thuẫn thì ADR 0025 thắng.

## Decision
Triển khai đúng design, trừ các mặc định PM chốt (không đổi hợp đồng; Owner xem lại khi bàn giao):
1. **Mã lỗi mới** `INVALID_UUID` (400) và `USER_NOT_FOUND` (404) thêm vào `ErrorCode`. `USER_NOT_FOUND` hiện chỉ là lý do log ở login, không phải mã trả client.
2. **Hoãn `429 TOO_MANY_REQUESTS`**: như ADR 0024, không cài ở ticket này; gộp vào ticket rate limiting chung (0036).
3. **Quyền `user:read` kiểm bằng claim `perms`** (ADR 0024 điểm 1), không đọc DB mỗi request; 403 đến trước 400 `INVALID_UUID` và 404, nên người không có quyền không dò được sự tồn tại của user.
4. **Kiểm token:** dùng bộ xác thực Bearer hiện có (chữ ký, issuer, `aud`, hạn, loại token; `aud` đã kiểm từ ADR 0020), không thêm gì ở ticket này.
5. **`updatedAt`** lấy từ cột `updated_at` của user; `passwordChangedAt` từ `password_changed_at` (null nếu chưa đổi); `lastLoginAt` từ `last_login_at`.
6. **`status` trả theo cột DB** (như ADR 0024 điểm 3): user khóa tạm đã hết `locked_until` vẫn hiện `LOCKED` tới lần đăng nhập kế.
7. **`Cache-Control: no-store`** cho cả `200` và lỗi do controller/Spring Security; riêng `400 CLIENT_MESSAGE_ID_INVALID` từ `CorrelationFilter` chưa có (đã ghi ở CANDIDATES từ 0038).
8. **Bắt buộc `X-Client-Message-Id`** như mọi `/api/**` (ADR 0018); thiếu → 400 `CLIENT_MESSAGE_ID_INVALID` trước 401.
9. Không migration (cần thì dừng và hỏi); không trả Entity; roles lấy qua truy vấn sẵn có của 0038.
10. **Bổ sung sau QA (Owner chốt 2026-12-28):** (a) method sai trên `/api/v1/users` và `/api/v1/users/{id}` trả `405 METHOD_NOT_ALLOWED` dạng bao kèm header `Allow`, không còn `401` do `denyAll`; thứ tự: không token → 401, thiếu `user:read` → 403, rồi mới 405 (người chưa xác thực/không quyền không biết route tồn tại); (b) lỗi `500` thay vì `503` khi DB dừng thật (QA F-1) được chấp nhận như 0033/0034/0038, không sửa.

## Consequences
- Đổi quyền hoặc vô hiệu hóa/xóa một ADMIN chỉ có hiệu lực sau khi access token hết hạn (tối đa 15 phút), cùng mức ADR 0024.
- Chưa có giới hạn tần suất: ADMIN (hoặc token bị đánh cắp) dò từng id không giới hạn tốc độ cho tới khi xong 0036.
- `404` chỉ phân biệt được với người có `user:read`, nên không lộ sự tồn tại user cho người không có quyền.
