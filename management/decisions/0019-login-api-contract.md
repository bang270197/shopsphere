# ADR 0019: Hợp đồng API đăng nhập (`POST /api/v1/auth/login`), chính sách khóa tài khoản và cookie refresh token

**Status:** Accepted
**Date:** 2026-12-24
**Owner:** <the Owner>
**Căn cứ:** thiết kế của Owner [design-login.md](design-login.md) (v1.0), [ADR 0013](0013-identity-security-principles-and-jwt.md), [ADR 0015](0015-register-api-contract-and-api-conventions.md), [ADR 0018](0018-logging-log4j2-and-request-correlation.md).

## Context
Owner soạn thiết kế login và yêu cầu review, triển khai "cho phù hợp dự án". PM đối chiếu với các quyết định đã chốt. Owner chốt qua hội thoại (2026-12-24): **mã lỗi và thông điệp làm giống dự án, không cần giống 100% tài liệu**; mật khẩu dưới 8 ký tự bị chặn bằng 400 (đúng tài liệu); rate limiting để sau thành ticket riêng; IP dùng `getRemoteAddr()`; JWT chứa cả `roles` và `perms`.

## Decision
Giữ nguyên thiết kế của Owner trừ các điểm lệch dưới đây.

### Giữ nguyên từ design-login.md
1. `POST /api/v1/auth/login`, public, `identifier` (username hoặc email, không phân biệt hoa/thường, cắt khoảng trắng, 1–255) và `password` (8 ký tự trở lên, tối đa 72 byte UTF-8, không cắt, không chuẩn hóa; vi phạm → 400 `VALIDATION_ERROR` với `PASSWORD_TOO_SHORT`/`PASSWORD_TOO_LONG`, request này không tính vào bộ đếm khóa và không ghi sự kiện). Thành công `200`: `accessToken`, `tokenType=Bearer`, `expiresIn=900`, `user{id, username, email, status, roles}`; **refresh token chỉ trong cookie HttpOnly**, không có trong JSON.
2. Khóa **5 lần sai liên tiếp → khóa 15 phút** (cấu hình được), mở khóa tự động kiểu lazy khi nhận request, reset bộ đếm khi mở khóa. Bảng trạng thái mục 8.4 của tài liệu giữ nguyên: ACTIVE đúng → 200; sai → 401; sai lần 5 → 401 + `LOCKED`; `LOCKED` còn hạn: đúng mật khẩu → **423**, sai → 401; hết hạn → mở khóa rồi xác thực tiếp; `DISABLED` và đã xóa mềm → 401 với mọi mật khẩu (không tự mở).
3. Chống dò tài khoản: username/email không tồn tại, sai mật khẩu, xóa mềm, `DISABLED` cùng một phản hồi 401; chạy BCrypt giả khi không tìm thấy user. Không trả `lockedUntil`.
4. Sự kiện: `LOGIN_SUCCESS`, `LOGIN_FAILED`, `ACCOUNT_LOCKED` (lần sai thứ 5, ghi thêm), `ACCOUNT_UNLOCKED` (một lần khi mở khóa tự động). Không ghi mật khẩu hay token.
5. Counter an toàn khi đồng thời; không cấp token khi thất bại; chỉ tin `X-Forwarded-For` khi qua proxy tin cậy.
6. Cookie: `refresh_token`, `HttpOnly`, `Path=/api/v1/auth`, `SameSite=Lax`, `Max-Age` theo cấu hình (7 ngày); `Secure` bật bằng cấu hình (tắt ở local HTTP, bật khi có HTTPS). Refresh token là chuỗi ngẫu nhiên (≥ 256 bit), chỉ lưu SHA-256 trong `identity.refresh_tokens` (V3), mỗi lần login tạo `family_id` mới.

### Lệch tài liệu có chủ ý (theo dự án)
7. **Mã lỗi và thông điệp:** giữ `VALIDATION_ERROR` + `details` theo trường cho lỗi dữ liệu đầu vào (thay `INVALID_IDENTIFIER`, `INVALID_PASSWORD_FORMAT`, `INVALID_REQUEST`); thêm vào `ErrorCode`: `INVALID_CREDENTIALS` (401), `ACCOUNT_TEMPORARILY_LOCKED` (423), `TOO_MANY_REQUESTS` (429, khai báo sẵn cho ticket rate limiting), `SERVICE_UNAVAILABLE` (503). Thông điệp tiếng Việt, dạng bao của ADR 0015. Mã trường mới: `IDENTIFIER_INVALID` (rỗng/chỉ khoảng trắng/quá dài), `PASSWORD_TOO_SHORT`, `PASSWORD_TOO_LONG`, `PASSWORD_INVALID` (đã có).
8. **JWT chứa cả `roles` và `perms`** (ADR 0013, Owner đã chọn), cộng `sub`, `iss=shopsphere`, `aud=shopsphere-api`, `iat`, `exp`, `jti`. Ký HS256 bằng `JWT_SECRET` (≥ 32 byte; ứng dụng không khởi động nếu thiếu hoặc ngắn ở profile không phải test). Hạn 15 phút lấy từ cấu hình; đổi `JWT_EXPIRATION_MINUTES` 60 → 15 và thêm `REFRESH_TOKEN_EXPIRATION_DAYS` (mặc định 7), `REFRESH_COOKIE_SECURE`. Response chỉ trả `user.roles` như tài liệu.
9. **Dùng bảng và index có sẵn:** `refresh_tokens` đã có từ V3 (không thêm migration); truy vấn tìm user dùng `LOWER(username)`/`LOWER(email)` qua `@SQLRestriction` (xóa mềm tự lọc); tên index của dự án là `ux_users_*`.
10. **`X-Client-Message-Id` bắt buộc** như mọi `/api/**` (ADR 0018). Thêm `userId` vào MDC cho các dòng log sau khi xác thực thành công.
11. **Xử lý đồng thời:** BCrypt chạy **ngoài** transaction; sau đó transaction ngắn khóa dòng user (`SELECT ... FOR UPDATE`), kiểm lại trạng thái, rồi cập nhật bộ đếm, sự kiện và (khi thành công) lưu refresh token. Sự kiện thất bại được commit dù phản hồi là 401 (không ném ngoại lệ qua ranh giới transaction để rollback).
12. **Ghi log/audit:** identifier không tồn tại **không** được ghi vào log hay bảng (kể cả bản băm), chỉ ghi lý do bằng mã; sự kiện của user tồn tại có `metadata` `{"reason":"BAD_PASSWORD|DISABLED|LOCKED",...,"clientMessageId":...}`. IP lấy `getRemoteAddr()`.

### Các điểm Owner đã chốt thêm (2026-12-24)
13. **Mật khẩu ngắn hơn 8 ký tự → 400** theo tài liệu mục 2.2 (PM từng đề xuất 401 và tính vào bộ đếm, Owner không chọn). Hệ quả chấp nhận: lộ chính sách độ dài tối thiểu, và kẻ tấn công thử mật khẩu ngắn sẽ không bị tính vào bộ đếm khóa (mật khẩu ngắn không thể là mật khẩu đúng vì đăng ký bắt buộc ≥ 8).
14. Đang `LOCKED` còn hạn mà sai mật khẩu: 401, ghi `LOGIN_FAILED`, **không** tăng bộ đếm và **không** kéo dài khóa (mặc định của PM, Owner chưa phản đối).
15. **Rate limiting không làm trong ticket này.** Tách thành ticket riêng (ghi `CANDIDATES.md`); khi làm, độc lập với khóa tài khoản như mục 10 của tài liệu. Hệ quả: tiêu chí "Có Rate Limiting độc lập" của tài liệu mục 14 chưa đạt ở ticket login; không có giới hạn tần suất nào ngoài khóa tài khoản cho tới khi ticket đó xong, và kẻ tấn công vẫn có thể cố tình khóa tài khoản người khác.
16. IP dùng `getRemoteAddr()`; `X-Forwarded-For` bị bỏ qua. Danh sách proxy tin cậy làm cùng lúc cấu hình Nginx (`ops`, ghi `CANDIDATES.md`).

### Ngoài phạm vi
Rate limiting; refresh, logout, kiểm tra access token ở request khác và `@PreAuthorize` (lát 4 và 6); đổi mật khẩu (lát 7); quản lý nhiều thiết bị; thu hồi access token tức thời.

## Alternatives considered
- **Dùng nguyên mã lỗi trong tài liệu:** tách riêng login khỏi quy ước chung, client phải xử lý hai kiểu lỗi dữ liệu; Owner chọn theo dự án.
- **Không chặn mật khẩu ngắn, trả 401 và đếm:** không lộ chính sách nhưng lệch tài liệu; Owner chọn theo tài liệu.
- **Cập nhật bộ đếm bằng một câu `UPDATE` nguyên tử thay vì khóa dòng:** nhanh hơn nhưng khó giữ nhất quán với sự kiện `ACCOUNT_LOCKED`/`ACCOUNT_UNLOCKED` và quyết định khóa; khóa dòng đơn giản hơn ở quy mô hiện tại.
- **RS256:** hữu ích khi nhiều dịch vụ cùng xác minh; monolith dùng HS256 là đủ, đổi sau khi tách dịch vụ.

## Consequences
- Frontend phải gửi `credentials: include` và backend bật `allowCredentials` cho đúng origin trong danh sách (không wildcard); form login dùng một ô `identifier`.
- Cookie refresh token chỉ gửi tới `/api/v1/auth/**`; refresh/logout (lát 6) cần thêm CSRF phù hợp (SameSite=Lax là lớp đầu).
- Access token 15 phút mang `roles`/`perms` có thể cũ tối đa 15 phút (ADR 0013).
- `.env.example` đổi tên biến thời hạn và thêm hai biến mới (báo trong ticket).
