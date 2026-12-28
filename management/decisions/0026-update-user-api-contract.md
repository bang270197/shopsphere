# ADR 0026: Hợp đồng API `PATCH /api/v1/users/{id}` (cập nhật user)

**Status:** Accepted
**Date:** 2026-12-28
**Owner:** Owner (bang270197)

## Context
Owner viết thiết kế [design-update-user.md](design-update-user.md) (Request/Response/Error Contract đã xác nhận). Đối chiếu với code và ADR 0015–0025, có các điểm design dùng tên/giả định khác code hiện có; PM chốt mặc định dưới đây (không đổi hợp đồng gửi ra ngoài). Mâu thuẫn thì ADR 0026 thắng; Owner xem lại khi bàn giao.

## Decision
Triển khai đúng design, trừ:
1. **Bảng phiên:** design nhắc `identity.refresh_sessions`; code dùng `identity.refresh_tokens` (V3, ADR 0020). Thu hồi mọi bản ghi còn hiệu lực của user bằng cơ chế sẵn có của logout/đổi mật khẩu; lý do thu hồi dùng mã tương ứng cột hiện có (không migration). Ý nghĩa nghiệp vụ không đổi.
2. **Hoãn `429 TOO_MANY_REQUESTS`** như ADR 0024/0025: gộp vào ticket 0036.
3. **Quyền `user:update` kiểm bằng claim `perms`** (ADR 0024 điểm 1); `403 FORBIDDEN` đến trước mọi truy vấn user đích, kể cả `INVALID_UUID`, `404` và validate body. Thứ tự: 401 → 403 `FORBIDDEN` → `400 INVALID_UUID` → đọc/validate body → `404 USER_NOT_FOUND` → `403 SELF_UPDATE_NOT_ALLOWED` → uniqueness → luật nghiệp vụ. (Design 7.1 xếp `404` trước self-update và validate body sau; PM thống nhất: lỗi định dạng body `400` trước, rồi tra user đích.)
4. **Tự cập nhật** (`{id}` = `sub`) bị chặn mọi trường hợp (kể cả chỉ đổi email) bằng `403 SELF_UPDATE_NOT_ALLOWED`, theo mục 2.3.
5. **Mã lỗi mới** thêm vào `ErrorCode`: `SELF_UPDATE_NOT_ALLOWED` (403), `LAST_ACTIVE_ADMIN_PROTECTED` (409), `EMPTY_UPDATE_REQUEST` (400), `UNSUPPORTED_FIELD` (400); `INVALID_STATUS_TRANSITION` (409) khai báo nhưng **chưa dùng**, vì mục 6.5 cho phép mọi chuyển đổi giữa ACTIVE/LOCKED/DISABLED. `DISABLED → LOCKED` được phép và đặt `locked_until = NULL` (khóa tay).
6. **`status` giống hiện tại là no-op**, không ghi sự kiện, không đổi `updatedAt`. Khi `status` tự động `LOCKED` có `locked_until` (khóa do đăng nhập sai) mà ADMIN đặt `LOCKED` lại: no-op; ADMIN đặt `ACTIVE`: mở khóa, sự kiện `ACCOUNT_ACTIVATED`.
7. **Trường lạ / dạng body:** trường không hỗ trợ (kể cả `roles`, `password`, `id`...) → `400 UNSUPPORTED_FIELD`; `{}` hoặc body rỗng → `400 EMPTY_UPDATE_REQUEST`; JSON hỏng, mảng, kiểu sai (ví dụ `status` là số), `null` → theo design: `INVALID_REQUEST` (JSON hỏng/mảng) hoặc `VALIDATION_ERROR` (null, rỗng, sai định dạng, `status` ngoài enum, sai chữ hoa). `details` nêu tên trường, **không echo giá trị** do client gửi.
8. **Chuẩn hóa:** `username` và `email` trim đầu/cuối, lưu theo cách người dùng gõ (không ép chữ thường), so sánh duy nhất bằng `lower(...)` (chỉ mục V4 đã chặn cả user xóa mềm). So sánh no-op không phân biệt hoa/thường? **Không**: đổi `Customer01` → `customer01` là thay đổi thật (đổi cách viết), vẫn hợp lệ vì cùng user, ghi `USERNAME_CHANGED`.
9. **Bảo vệ ADMIN cuối:** đếm ADMIN ACTIVE (status ACTIVE, chưa xóa mềm, liên kết vai trò còn hiệu lực, role ADMIN chưa xóa mềm) trong transaction sau khi khóa; cơ chế khóa do `java-api` chọn (advisory lock transaction hoặc `FOR UPDATE`), phải có test đua ghi. Chặn khi thao tác đưa số này về 0 (kể cả user đích là ADMIN duy nhất bị `LOCKED`/`DISABLED`). Tự khóa đã bị chặn bởi điểm 4.
10. **Sự kiện bảo mật:** `USERNAME_CHANGED`, `EMAIL_CHANGED` thêm vào `SecurityEventType` (cột `event_type` không có CHECK nên không migration); `ACCOUNT_LOCKED` với `metadata.source = ADMIN_MANUAL`; `ACCOUNT_DISABLED`, `ACCOUNT_ACTIVATED` dùng sẵn. `actor_user_id` = người gọi, `user_id` = đích; metadata ghi giá trị trước/sau của username/email/status (email là dữ liệu cá nhân: ghi vào audit được, **không ghi ra log ứng dụng**), không ghi mật khẩu/token.
11. **Response** = `UserDetailResponse` của 0039, `Cache-Control: no-store`; `status` theo cột DB; `roles` đọc lại sau ghi.
12. Không migration (cần thì dừng và hỏi); không trả Entity; `503` như 0038/0039; lỗi `500` thay vì `503` khi DB dừng giữa chừng chấp nhận như 0033–0039.

## Consequences
- Access token đã cấp của user bị khóa/vô hiệu vẫn dùng được tới khi hết hạn (tối đa 15 phút): cùng mức ADR 0020/0022/0024; refresh token thì bị thu hồi ngay.
- Đổi `username`/`email` không đổi JWT đang sống (claim không chứa hai trường này).
- Chưa có giới hạn tần suất: ADMIN (hoặc token bị đánh cắp) có thể khóa hàng loạt user cho tới khi xong 0036.
- Các API gán/gỡ role và xóa mềm user sau này phải tuân cùng bất biến "ADMIN cuối" và dùng chung cơ chế khóa.
