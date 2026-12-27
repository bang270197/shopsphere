# ADR 0022: Hợp đồng API `POST /api/v1/auth/change-password`

**Status:** Accepted
**Date:** 2026-12-25
**Owner:** Owner (bang270197)

## Context
Owner viết thiết kế [design-change-password.md](design-change-password.md) (v1.0, Design Approved). Đối chiếu với code và ADR 0013–0021, PM tìm ra các điểm lệch giữa thiết kế và mô hình dữ liệu/quy ước thực tế; Owner chốt hai điểm (rate limiting, phạm vi) ngày 2026-12-25, các điểm còn lại là mặc định theo quy ước đã có. Mâu thuẫn thì ADR 0022 thắng, phần còn lại theo design.

## Decision
Triển khai đúng design-change-password.md, trừ:
1. **Không có bảng `refresh_sessions`.** Dùng `identity.refresh_tokens` (V3, không sửa): thu hồi bằng `revoked_at` (không có `status`, `revocation_reason`, `updated_at`). Dùng lại `RefreshTokenRepository.revokeActiveReturningFamilies` của 0032; `revokedSessions` = số `family_id` thực sự bị thu hồi lần này. Lý do `PASSWORD_CHANGED` ghi trong metadata sự kiện.
2. **Sự kiện `PASSWORD_CHANGED`** (đã có trong `SecurityEventType`): `result = SUCCESS`, `user_id = actor_user_id = sub`, metadata `revokedSessions`, IP, user agent; không lưu mật khẩu, hash, token, cookie. Sai mật khẩu hiện tại: không ghi sự kiện, không đụng `failed_login_attempts`.
3. **Mã lỗi.** Mới: `INVALID_CURRENT_PASSWORD` (401), `NEW_PASSWORD_SAME_AS_CURRENT` (400). Dùng lại `PASSWORD_MISMATCH`, `ACCOUNT_NOT_ACTIVE` (0033) và các mã token (0032). Với mật khẩu mới ngắn/dài/sai, dùng lại `@ValidPassword` và các mã của đăng ký (`PASSWORD_TOO_SHORT`, `PASSWORD_TOO_LONG`, `PASSWORD_INVALID`, `FIELD_REQUIRED`), cùng cơ chế lỗi `VALIDATION_ERROR` của bao lỗi hiện tại; không gộp thành một mã mới. Thông điệp tiếng Việt.
4. **Chỉ `status = ACTIVE` và chưa xóa mềm mới được đổi mật khẩu**, đúng design mục 2.1. User bị khóa do đăng nhập sai 5 lần cũng nhận `403 ACCOUNT_NOT_ACTIVE`: code thật (`User.recordFailedAttempt`, ADR 0019) đặt `status = LOCKED` cùng `locked_until`, không chỉ đặt `locked_until` như Javadoc cũ của `User` ghi (Javadoc đã sửa; Owner chốt 2026-12-25 sau khi QA phát hiện). Đổi mật khẩu thành công đặt `password_changed_at` và `failed_login_attempts = 0` như design.
5. **Bắt buộc `X-Client-Message-Id`** như mọi `/api/**` (ADR 0018); thiếu → 400 trước 401. Bộ xác thực Bearer (ADR 0020) mở rộng cho `POST /api/v1/auth/change-password`; bộ lọc không tra trạng thái user.
6. **Một transaction, khóa dòng user (`SELECT ... FOR UPDATE`)** trước khi kiểm mật khẩu hiện tại; update + thu hồi + sự kiện cùng commit; tách writer `@Transactional` để lỗi mở/commit cũng ra 503 (mẫu `LogoutWriter`). Thứ tự kiểm tra: xác thực JWT → validate body → tải user (401/403) → mật khẩu hiện tại (401) → mật khẩu mới khác hiện tại (400) → mã hóa và ghi. BCrypt `matches` ngoài khóa nếu có thể, nhưng kiểm lại sau khi lấy khóa.
7. Thành công: `200`, `Cache-Control: no-store`, `Set-Cookie` xóa `refresh_token` cùng thuộc tính như lúc login/logout (ADR 0020), không cấp token mới.
8. **Hoãn (Owner chốt 2026-12-25):** rate limiting 429 theo User ID và IP (gộp ticket rate limiting chung) và frontend. Rủi ro đã biết: người giữ access token bị đánh cắp có thể dò mật khẩu hiện tại không giới hạn số lần cho tới khi có rate limiting; không khóa tài khoản theo thiết kế.
9. Kiểm thử đồng thời Refresh và Change Password (design mục 9.2) chờ API refresh (lát 6b); trong ticket này chỉ kiểm phía đổi mật khẩu (hai request đổi mật khẩu đồng thời, token cũ bị thu hồi trong DB).

## Consequences
- Access token cũ còn dùng được tối đa 15 phút sau khi đổi mật khẩu (design mục 4.4, chấp nhận trong MVP).
- `INVALID_CURRENT_PASSWORD` dùng HTTP 401: frontend phải phân biệt mã này với 401 token để không kích hoạt luồng refresh/đăng xuất.
