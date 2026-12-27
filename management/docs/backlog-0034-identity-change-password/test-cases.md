# Test cases — backlog 0034 (`POST /api/v1/auth/change-password`)

Nguồn: [design-change-password.md](../../decisions/design-change-password.md) mục 12, [ADR 0022](../../decisions/0022-change-password-api-contract.md). Mọi request qua HTTP thật có `X-Client-Message-Id`. "Session" = `family_id`. Rate limiting (design #16) và Refresh vs Change Password (design 9.2) ngoài phạm vi.

| TC | Tình huống | Kết quả mong đợi |
|---|---|---|
| CP-01 | Đổi mật khẩu hợp lệ, user có 3 session | 200; `revokedSessions=3`; `passwordChangedAt` khớp DB; `Cache-Control: no-store`; `Set-Cookie` xóa đúng thuộc tính (Path, HttpOnly, SameSite, Max-Age=0, Secure theo cấu hình); body không có token/hash |
| CP-02 | Sau CP-01: đăng nhập bằng mật khẩu cũ / mật khẩu mới | cũ 401 `INVALID_CREDENTIALS`; mới 200 |
| CP-03 | Sau CP-01: DB | `password_hash` là BCrypt mới (khác cũ, `matches` đúng mật khẩu mới), `password_changed_at` được đặt, `failed_login_attempts=0`, cả 3 token `revoked_at` khác null |
| CP-04 | Không có session ACTIVE | 200, `revokedSessions=0`, vẫn đổi mật khẩu và ghi sự kiện |
| CP-05 | Sai mật khẩu hiện tại | 401 `INVALID_CURRENT_PASSWORD`; hash không đổi; session không bị thu hồi; không có sự kiện `PASSWORD_CHANGED`; `failed_login_attempts` không tăng; lặp 10 lần vẫn không khóa tài khoản |
| CP-06 | `newPassword` ≠ `confirmNewPassword` | 400 `PASSWORD_MISMATCH`; không đổi gì |
| CP-07 | Mật khẩu mới trùng mật khẩu hiện tại | 400 `NEW_PASSWORD_SAME_AS_CURRENT`; không đổi gì |
| CP-08 | Thiếu từng trường / null / rỗng / body rỗng / JSON hỏng | 400 theo mã hiện có (`FIELD_REQUIRED`...); không đổi gì |
| CP-09 | Mật khẩu mới 7 ký tự; đúng 8 ký tự | 7 → 400 `PASSWORD_TOO_SHORT`; 8 → 200 |
| CP-10 | Mật khẩu mới đúng 72 bytes UTF-8; 73 bytes; 72 ký tự nhưng vượt 72 bytes (ký tự đa byte) | 72 → 200; 73 và đa byte vượt → 400 `PASSWORD_TOO_LONG` |
| CP-11 | Mật khẩu có khoảng trắng đầu/cuối, ký tự Unicode | không trim, không normalize: đăng nhập lại bằng đúng chuỗi đó thành công |
| CP-12 | Thiếu Authorization / không phải Bearer | 401 `MISSING_ACCESS_TOKEN` |
| CP-13 | JWT sai chữ ký, `alg:none`, rác, sai `iss`/`aud`, thiếu/không phải UUID `sub` | 401 `INVALID_ACCESS_TOKEN` |
| CP-14 | JWT hết hạn (đồng hồ cố định) | 401 `ACCESS_TOKEN_EXPIRED` |
| CP-15 | Refresh token hoặc JWT không phải access token trong Bearer | 401 `UNSUPPORTED_TOKEN_TYPE` |
| CP-16 | JWT hợp lệ, user không tồn tại | 401 `INVALID_ACCESS_TOKEN` |
| CP-17 | User LOCKED / DISABLED / đã xóa mềm | 403 `ACCOUNT_NOT_ACTIVE`; không đổi gì |
| CP-18 | User bị khóa do đăng nhập sai 5 lần (đi qua API login thật: status LOCKED + `locked_until`), còn access token hợp lệ | 403 `ACCOUNT_NOT_ACTIVE`; không đổi gì (ADR 0022 điểm 4) |
| CP-19 | Body chứa `userId`, `passwordHash`, `status`, `roles`, `lockedUntil` | bị bỏ qua hoặc 400 theo cấu hình JSON chặt của dự án; không bao giờ đổi user khác hay các trường đó |
| CP-20 | Lỗi khi cập nhật mật khẩu | rollback, 500, không thu hồi session, không sự kiện |
| CP-21 | Lỗi khi thu hồi session | rollback, 500, mật khẩu không đổi, không sự kiện |
| CP-22 | Lỗi khi ghi sự kiện | rollback, 500, mật khẩu không đổi, session còn nguyên |
| CP-23 | DB tạm thời không khả dụng (dừng DB / lỗi mở transaction) | 503 `SERVICE_UNAVAILABLE`, không lộ chi tiết. Ngoại lệ đã chấp nhận (Owner 2026-12-25): request đầu ngay sau khi DB dừng đột ngột có thể ra 500 do kết nối cũ trong pool (lỗi chung của login/logout/`/me`/đổi mật khẩu, sửa ở ticket riêng) |
| CP-24 | Hai request đổi mật khẩu đồng thời cùng mật khẩu hiện tại | tuần tự hóa: đúng một cái 200, cái kia 401 `INVALID_CURRENT_PASSWORD`; đúng 1 sự kiện; hash cuối khớp mật khẩu của request thành công |
| CP-25 | Refresh token cũ sau khi đổi | `revoked_at` khác null ở DB (HTTP refresh chờ lát 6b) |
| CP-26 | Sự kiện `PASSWORD_CHANGED` | `result=SUCCESS`, `user_id = actor_user_id = sub`, metadata `revokedSessions`, IP, user agent; không có mật khẩu, hash, token, cookie |
| CP-27 | Log ứng dụng (cả đường thành công và lỗi) | không có mật khẩu cũ/mới, hash, token, cookie, Authorization; có `userId` MDC và được dọn sau request |
| CP-28 | Thiếu/sai `X-Client-Message-Id` | 400 `CLIENT_MESSAGE_ID_INVALID` trước cả 401 |
| CP-29 | Mọi 4xx/5xx | cùng cấu trúc bao JSON, thông điệp tiếng Việt, không lộ chi tiết nội bộ |
| CP-30 | Phương thức khác (GET/PUT/DELETE) tới `/auth/change-password` | không phải 200; không đổi dữ liệu |
| CP-31 | Hồi quy: login/register/logout/`/me` (TC của 0031–0033) vẫn đúng; endpoint khác vẫn đóng; ArchUnit xanh | xanh |
| CP-32 | Token cũ (access) sau khi đổi mật khẩu | vẫn dùng được tối đa 15 phút (ghi nhận hành vi, design 4.4), `/me` vẫn 200 |
