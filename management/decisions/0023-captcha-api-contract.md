# ADR 0023: Hợp đồng API CAPTCHA (`POST /api/v1/auth/captcha`) và tích hợp Login v2.0

**Status:** Accepted
**Date:** 2026-12-27
**Owner:** Owner (bang270197)

## Context
Owner viết thiết kế [ShopSphere_Generate_CAPTCHA_API_Design_v1.0.md](ShopSphere_Generate_CAPTCHA_API_Design_v1.0.md) (Request/Response/Error đã chốt; Login v2.0 chưa thiết kế). Đối chiếu với quy ước đã có (ADR 0015, 0018, 0019), PM nêu bốn điểm lệch và Owner chốt ngày 2026-12-27. Mâu thuẫn thì ADR 0023 thắng, phần còn lại theo design.

## Decision
Triển khai đúng design CAPTCHA, trừ:
1. **Rate limiting theo IP (429 + `Retry-After`) hoãn**, gộp ticket rate limiting chung như register/login/logout/`/me`/đổi mật khẩu. `TOO_MANY_REQUESTS` đã khai báo sẵn nhưng endpoint này chưa trả. Rủi ro đã biết: bot gọi tạo CAPTCHA không giới hạn, làm đầy bộ nhớ ở store in-memory; giảm nhẹ bằng giới hạn kích thước store (xem điểm 6).
2. **Phạm vi gồm cả Login v2.0** (Owner chốt): `POST /api/v1/auth/login` nhận thêm `captchaId` (UUID) và `captchaAnswer`, **bắt buộc**. Đây là thay đổi hợp đồng Login đã chốt ở ADR 0019: các test login cũ phải được cập nhật để lấy CAPTCHA.
3. **Quy ước dự án thay cho tài liệu:** thông điệp lỗi tiếng Việt; dùng `ErrorCode` hiện có (`INTERNAL_SERVER_ERROR`, `SERVICE_UNAVAILABLE`); bao `{success,data|error,timestamp}` và `X-Client-Message-Id` bắt buộc như mọi `/api/**` (ADR 0018, thiếu → 400 `CLIENT_MESSAGE_ID_INVALID`). `INVALID_REQUEST` của design không tạo mới: body không được hỗ trợ dùng lỗi hiện có của bao lỗi (xem cách đã làm ở 0028/0031).
4. **Lưu trữ:** interface `CaptchaStore` + bản in-memory (map đồng bộ, dọn challenge hết hạn). **Không làm Redis** (để sau, đổi bản cài đặt không đụng service).
5. **Mã lỗi mới cho Login (HTTP 400, hai mã):**
   - `CAPTCHA_REQUIRED`: thiếu/rỗng `captchaId` hoặc `captchaAnswer`, hoặc `captchaId` không phải UUID (lỗi validate).
   - `CAPTCHA_INVALID`: sai đáp án, hết hạn, đã dùng, hoặc không tồn tại. **Gộp một mã** để bot không phân biệt được các trường hợp. Thông điệp tiếng Việt, không nêu lý do chi tiết.
6. **Quy tắc CAPTCHA:** đáp án 6 ký tự chữ + số sinh bằng `SecureRandom`; không phân biệt hoa/thường (chuẩn hóa chữ hoa khi băm và so); nên bỏ ký tự dễ nhầm (`0/O`, `1/I/L`) trong bộ ký tự, ghi rõ trong api-design. Lưu **HMAC-SHA256** của đáp án bằng secret phía server (`app.captcha.hmac-secret`, đọc từ biến môi trường; dev/test có thể sinh ngẫu nhiên mỗi lần khởi động, profile production phải đặt, thiếu thì không khởi động). So HMAC bằng so sánh thời gian hằng. TTL 300 giây, server giữ `expiresAt` là nguồn đúng. Store có trần số challenge đang giữ (cấu hình được); đầy thì xóa các challenge hết hạn trước, vẫn đầy → `503 SERVICE_UNAVAILABLE`. Chỉ trả `200` sau khi đã lưu thành công.
7. **Verify-and-consume nguyên tử:** thao tác lấy-và-xóa challenge theo `captchaId` đồng bộ; challenge bị tiêu thụ ngay khi có lần xác thực, đúng hay sai; hai request đồng thời cùng challenge đúng → tối đa một thành công.
8. **Thứ tự trong Login:** `X-Client-Message-Id` → validate body (gồm `CAPTCHA_REQUIRED`) → **verify-and-consume CAPTCHA** → tra user, mật khẩu, khóa tài khoản như 0031. CAPTCHA sai trả `400 CAPTCHA_INVALID` **trước khi đụng DB user**: không tăng `failed_login_attempts`, không khóa tài khoản, không ghi sự kiện bảo mật (tránh kẻ xấu khóa tài khoản nạn nhân bằng CAPTCHA sai, và không cần migration). CAPTCHA đã bị tiêu thụ kể cả khi sau đó mật khẩu sai hoặc tài khoản đang khóa. Store lỗi khi verify → `503 SERVICE_UNAVAILABLE`.
9. **Không log/echo** đáp án, secret, hash đáp án; log chỉ có `captchaId` rút gọn nếu cần. Response `Cache-Control: no-store, no-cache, must-revalidate`, `Pragma: no-cache`, `Expires: 0`. Endpoint `POST /auth/captcha` public, không đọc body; `SecurityConfig` mở đúng endpoint này, còn lại `denyAll`.
10. **Hoãn:** rate limiting, Redis, CAPTCHA cho Register (design 1.1: không bắt buộc), giới hạn theo browser/session, frontend (hiển thị ảnh, làm mới khi hết hạn).

## Consequences
- Client login hiện có (và test) vỡ cho tới khi gửi CAPTCHA: phải cập nhật test login 0031 và mọi test gọi login (0032, 0033, 0034).
- In-memory: mất dữ liệu khi khởi động lại, không chia sẻ giữa nhiều instance; chấp nhận cho MVP một instance.
- Gộp `CAPTCHA_INVALID` làm frontend không biết nguyên nhân: luôn hiển thị "CAPTCHA không đúng hoặc đã hết hạn" và tự tải CAPTCHA mới.
