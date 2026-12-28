# Test cases — API CAPTCHA và Login v2.0

**Ticket:** [backlog/0035-identity-captcha-api.md](../../backlog/0035-identity-captcha-api.md) · **Source:** BA (PM), từ Acceptance Criteria của design CAPTCHA §10 + ADR 0023 · **Date:** 2026-12-27

## Scope
`POST /api/v1/auth/captcha` và tích hợp CAPTCHA vào `POST /api/v1/auth/login`, backend, HTTP thật, Postgres thật. Không gồm rate limiting, Redis, frontend.

## Test cases

| ID | Priority | Preconditions | Steps | Expected result |
|---|---|---|---|---|
| CAP-01 | P0 | App chạy | `POST /auth/captcha` có `X-Client-Message-Id` | 200; `data` chỉ có `captchaId`, `image`, `expiresIn`; có `timestamp` |
| CAP-02 | P0 | | Đọc `captchaId` | UUID hợp lệ |
| CAP-03 | P0 | | Đọc `image` | Bắt đầu `data:image/png;base64,`; giải mã Base64 ra PNG hợp lệ (magic bytes), kích thước > 0 |
| CAP-04 | P0 | | Đọc `expiresIn` | 300 |
| CAP-05 | P0 | | Kiểm response, headers, log ứng dụng | Không có đáp án ở body/header/URL/log; headers `Cache-Control: no-store, no-cache, must-revalidate`, `Pragma: no-cache`, `Expires: 0` |
| CAP-06 | P0 | | Gọi 20 lần | 20 `captchaId` khác nhau, 20 challenge riêng |
| CAP-07 | P0 | | Kiểm store sau generate | Không có đáp án plaintext; chỉ HMAC; HMAC khác nhau theo challenge dù đáp án trùng (hoặc kiểm không so được bằng hash thường) |
| CAP-08 | P0 | | Gọi thiếu `X-Client-Message-Id` | 400 `CLIENT_MESSAGE_ID_INVALID`; không tạo challenge |
| CAP-09 | P1 | | Gọi có body bất kỳ / sai method (GET) | Body bị bỏ qua hoặc 4xx theo chính sách hiện có, không 5xx; GET → 4xx (401 như `GET /auth/login`, do `denyAll` phương thức chưa mở; PM chấp nhận 2026-12-27) |
| CAP-10 | P0 | Có challenge | Login đúng user + mật khẩu + đáp án đúng | 200 như 0031 (token, cookie) |
| CAP-11 | P0 | Có challenge | Login với đáp án viết thường/hoa lẫn lộn của đáp án đúng | 200 (không phân biệt hoa/thường) |
| CAP-12 | P0 | | Login thiếu `captchaId` hoặc `captchaAnswer`, rỗng, `captchaId` không phải UUID | 400 `CAPTCHA_REQUIRED`; không tra user |
| CAP-13 | P0 | Có challenge | Login đáp án sai | 400 `CAPTCHA_INVALID`; `failed_login_attempts` không đổi; không khóa; không sự kiện bảo mật mới; không refresh token mới |
| CAP-14 | P0 | | Login với `captchaId` không tồn tại | 400 `CAPTCHA_INVALID` (cùng thông điệp với CAP-13) |
| CAP-15 | P0 | Challenge đã dùng ở CAP-10 | Login lại cùng `captchaId` + đáp án đúng | 400 `CAPTCHA_INVALID` |
| CAP-16 | P0 | Có challenge | Login CAPTCHA đúng nhưng mật khẩu sai | 401 `INVALID_CREDENTIALS` như 0031 (đếm sai tăng 1); dùng lại challenge đó → `CAPTCHA_INVALID` (đã bị tiêu thụ) |
| CAP-17 | P0 | Có challenge | Login CAPTCHA sai trước, rồi dùng lại challenge đó với đáp án đúng | Lần 1 `CAPTCHA_INVALID`; lần 2 `CAPTCHA_INVALID` (đã tiêu thụ dù sai) |
| CAP-18 | P0 | Challenge quá 300 giây (đồng hồ giả/chờ) | Login với đáp án đúng | 400 `CAPTCHA_INVALID`; store không còn challenge |
| CAP-19 | P0 | 1 challenge, đáp án đúng | Gửi đồng thời ≥ 10 login cùng `captchaId` + đáp án đúng | Tối đa một request qua bước CAPTCHA (còn lại `CAPTCHA_INVALID`) |
| CAP-20 | P0 | User đang LOCKED | Login CAPTCHA đúng | Đúng hành vi khóa 0031 (423/403 theo ADR 0019); CAPTCHA bị tiêu thụ |
| CAP-21 | P0 | Gửi sai CAPTCHA 20 lần cho một user thật | Kiểm `failed_login_attempts`, `status` | Không đổi, không khóa |
| CAP-22 | P0 | Store lỗi (mô phỏng) khi generate | `POST /auth/captcha` | 503 `SERVICE_UNAVAILABLE`, không trả ảnh |
| CAP-23 | P0 | Store lỗi khi verify | Login | 503 `SERVICE_UNAVAILABLE` |
| CAP-24 | P1 | Store đầy (trần thấp, challenge chưa hết hạn) | Generate thêm | 503; sau khi challenge hết hạn → 200 lại |
| CAP-25 | P1 | | Quét log sau toàn bộ test | Không có đáp án, secret, HMAC |
| CAP-26 | P0 | | Chạy toàn bộ test cũ của login/logout/`/me`/đổi mật khẩu | Vẫn xanh sau khi cập nhật theo CAPTCHA; V1–V4 không đổi, không migration mới |
| CAP-27 | P1 | Khởi động profile không phải dev/test, không đặt secret | Khởi động | Ứng dụng từ chối khởi động (ADR 0023 điểm 6) |

## Test data
Dữ liệu giả (ví dụ `captcha01`). Đáp án CAPTCHA trong test lấy qua hook test (không có trong API công khai).

## Out of scope
Rate limiting 429, Redis, CAPTCHA cho Register, frontend, độ khó chống OCR của ảnh.
