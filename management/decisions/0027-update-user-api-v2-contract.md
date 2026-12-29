# ADR 0027: Hợp đồng API `PATCH /api/v1/users/{id}` v2.0 (thay một phần ADR 0026)

**Status:** Accepted
**Date:** 2026-12-29
**Owner:** Owner (bang270197)
**Supersedes (một phần):** [ADR 0026](0026-update-user-api-contract.md) điểm 3 (thứ tự kiểm tra), điểm 5 (mã lỗi body rỗng), điểm 11 (response).

## Context
Ticket 0040 đã đóng theo design v1.0. Owner viết lại [design-update-user.md](design-update-user.md) thành v2.0 (Consolidated Design) và chốt bốn điểm (2026-12-29) khi PM hỏi lại. Mâu thuẫn thì ADR 0027 thắng.

## Decision
Triển khai đúng design v2.0, cộng các chốt của Owner:
1. **Response gọn** (thay `UserDetailResponse`): `data{id, username, email, status, updatedAt, revokedSessions}` + `timestamp`; bỏ `roles`, `createdAt`, `lastLoginAt`, `passwordChangedAt` (client cần thì gọi `GET /users/{id}`). `revokedSessions` = số refresh token chuyển từ còn hiệu lực sang thu hồi trong chính request; `0` khi no-op, khi chỉ đổi username/email, hoặc không còn phiên nào. `Cache-Control: no-store`.
2. **Body `{}` hoặc không có body → `400 INVALID_REQUEST`.** Bỏ mã `EMPTY_UPDATE_REQUEST` khỏi hợp đồng; xóa khỏi `ErrorCode` nếu không nơi nào khác dùng (tra cứu trước khi xóa).
3. **Thứ tự kiểm tra (design mục 9):** 401 → 403 `FORBIDDEN` (`user:update`) → `400 INVALID_UUID` → `404 USER_NOT_FOUND` → `403 SELF_UPDATE_NOT_ALLOWED` → validate body (trường lạ, `null`, rỗng, định dạng, enum, JSON hỏng) → transaction: khóa dòng user → trùng username/email → bảo vệ ADMIN cuối → ghi. Hệ quả có chủ đích: body sai gửi tới chính mình hoặc user không tồn tại ra `403`/`404`, không phải `400`. Việc đọc thân request thô (đến byte) vẫn cần thực hiện được trước/sau 404 miễn không làm lộ lỗi `400` sớm hơn 404 và self-403.
4. **Chỉ kiểm permission `user:update`** (claim `perms`), không kiểm thêm role ADMIN (ADR 0007, 0024).
5. **Giữ nguyên từ ADR 0026:** hoãn `429` sang 0036 (design vẫn liệt kê mã); bảng `refresh_tokens` thay cho `refresh_sessions`; mọi chuyển trạng thái giữa ACTIVE/LOCKED/DISABLED được phép (kể cả `DISABLED → LOCKED`, khóa tay `locked_until = NULL`); chuẩn hóa trim, so trùng `lower(...)` kể cả user xóa mềm; no-op không ghi sự kiện; sự kiện `USERNAME_CHANGED`, `EMAIL_CHANGED`, `ACCOUNT_LOCKED` (`source=ADMIN_MANUAL`), `ACCOUNT_DISABLED`, `ACCOUNT_ACTIVATED`; khóa advisory + `LastAdminGuard`; `INVALID_STATUS_TRANSITION` vẫn khai báo, chưa dùng; `500` thay vì `503` khi DB dừng thật chấp nhận.
6. Không migration (cần thì dừng và hỏi).

## Consequences
- Client đổi từ User Detail sang response gọn: chưa có frontend dùng nên không phá khách hàng nào; tài liệu 0040 (`use-case.md`, `api-design-java-api.md`, `test-cases.md`) là bản lịch sử v1.0, tài liệu v2.0 ở `docs/backlog-0041-identity-update-user-v2/`.
- Thứ tự mới làm người có `user:update` dò được user có tồn tại hay không trước khi gửi body hợp lệ: chấp nhận vì họ vốn xem được danh sách/chi tiết (`user:read`).
- Tiếp tục thiếu 429 và thu hồi access token ngay (ADR 0020/0024/0026).
