# Use cases — Identity: API sinh CAPTCHA `POST /api/v1/auth/captcha` và Login v2.0

**Ticket:** [backlog/0035-identity-captcha-api.md](../../backlog/0035-identity-captcha-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-27

## Summary
Thêm lớp bảo vệ cho đăng nhập: client lấy một CAPTCHA ảnh (PNG Base64), người dùng đọc 6 ký tự và gửi `captchaId` + `captchaAnswer` cùng form đăng nhập. Mỗi challenge dùng một lần, sống 5 phút, đáp án chỉ lưu dạng HMAC. CAPTCHA tăng chi phí cho bot, **không thay** rate limiting hay khóa tài khoản. Hợp đồng: [ADR 0023](../../decisions/0023-captcha-api-contract.md) (thắng khi mâu thuẫn với [design CAPTCHA](../../decisions/ShopSphere_Generate_CAPTCHA_API_Design_v1.0.md)); test case: [test-cases.md](test-cases.md).

## Actors
- **Người dùng / frontend**: lấy CAPTCHA, hiển thị ảnh, gửi đáp án cùng đăng nhập; khi lỗi thì tải CAPTCHA mới.
- **Bot / kẻ tấn công**: gọi login hàng loạt, đoán đáp án, dùng lại challenge, gọi tạo CAPTCHA liên tục để làm đầy bộ nhớ (rủi ro đã biết, giảm nhẹ bằng trần kích thước, chờ rate limiting).
- **Kẻ muốn khóa tài khoản nạn nhân**: gửi login với CAPTCHA sai; không thể khóa vì CAPTCHA được kiểm trước và không tính đếm sai.

## Use cases

### UC-1 — Lấy CAPTCHA
- **Actor:** người dùng/frontend · **Preconditions:** có `X-Client-Message-Id` hợp lệ · **Trigger:** mở trang đăng nhập hoặc làm mới CAPTCHA.
- **Main flow:** (1) `POST /api/v1/auth/captcha`, không body. (2) `CorrelationFilter` kiểm mã tương quan. (3) `CaptchaService` sinh đáp án (`SecureRandom`, 6 ký tự), `captchaId` UUID, ảnh PNG, HMAC; lưu vào store với hạn 300 giây. (4) Chỉ sau khi lưu xong, trả `200 {captchaId, image, expiresIn: 300}` kèm header chống cache.
- **Business rules:** đáp án không bao giờ ra body/header/URL/log; mỗi request một challenge mới; body gửi kèm bị bỏ qua.
- **Postconditions:** store có đúng một challenge mới (HMAC, không plaintext).

### UC-2 — Đăng nhập với CAPTCHA đúng
- **Main flow:** (1) `POST /api/v1/auth/login` với `identifier`, `password`, `captchaId`, `captchaAnswer`. (2) Kiểm cấu trúc body. (3) Verify-and-consume CAPTCHA (không phân biệt hoa/thường). (4) Tra user, BCrypt, khóa dòng, phát token như 0031. (5) `200` + cookie refresh.
- **Postconditions:** challenge đã bị xóa khỏi store; dùng lại → `CAPTCHA_INVALID`.

### UC-3 — CAPTCHA thiếu hoặc sai định dạng
- Thiếu/rỗng `captchaId` hoặc `captchaAnswer`, hoặc `captchaId` không phải UUID → `400 CAPTCHA_REQUIRED`. Không tra user, không tiêu thụ challenge nào.

### UC-4 — CAPTCHA sai, hết hạn, đã dùng hoặc không tồn tại
- Một mã duy nhất `400 CAPTCHA_INVALID` (thông điệp không nêu lý do). Challenge (nếu có) bị tiêu thụ ngay, đúng hay sai. **Không** tăng `failed_login_attempts`, không khóa, không ghi `user_security_events`, không cấp refresh token. Frontend luôn hiển thị "CAPTCHA không đúng hoặc đã hết hạn" và tải CAPTCHA mới.

### UC-5 — CAPTCHA đúng nhưng thông tin đăng nhập sai hoặc tài khoản bị khóa
- Mật khẩu sai → `401 INVALID_CREDENTIALS` (đếm sai +1 như 0031); tài khoản đang khóa tạm và đúng mật khẩu → `423`. CAPTCHA đã bị tiêu thụ trong cả hai trường hợp: lần thử kế tiếp cần CAPTCHA mới.

### UC-6 — Hai request đồng thời cùng challenge
- Nhiều login cùng `captchaId` + đáp án đúng: bước lấy-và-xóa nguyên tử cho đúng một request đi tiếp, còn lại `CAPTCHA_INVALID`.

### UC-7 — Hạ tầng lưu trữ có sự cố
- Store lỗi hoặc đầy (sau khi dọn challenge hết hạn) khi sinh → `503 SERVICE_UNAVAILABLE`, không trả ảnh. Store lỗi khi verify trong login → `503`.

```mermaid
flowchart TD
  A[POST /auth/captcha] --> B{X-Client-Message-Id hợp lệ?}
  B -- không --> B1[400 CLIENT_MESSAGE_ID_INVALID]
  B -- có --> C[Sinh đáp án, UUID, PNG, HMAC]
  C --> D{Lưu vào store được?}
  D -- không: đầy hoặc lỗi --> D1[503 SERVICE_UNAVAILABLE]
  D -- có --> E[200 captchaId + image + expiresIn]
```

```mermaid
flowchart TD
  L[POST /auth/login] --> M{Mã tương quan hợp lệ?}
  M -- không --> M1[400 CLIENT_MESSAGE_ID_INVALID]
  M -- có --> N{Body hợp lệ? identifier, password}
  N -- không --> N1[400 VALIDATION_ERROR]
  N -- có --> O{captchaId là UUID và captchaAnswer không rỗng?}
  O -- không --> O1[400 CAPTCHA_REQUIRED]
  O -- có --> P[Lấy và xóa challenge nguyên tử]
  P --> Q{Store lỗi?}
  Q -- có --> Q1[503 SERVICE_UNAVAILABLE]
  Q -- không --> R{Có, chưa hết hạn, HMAC khớp?}
  R -- không --> R1[400 CAPTCHA_INVALID - không đụng DB user]
  R -- có --> S[Tra user, BCrypt, khóa dòng như 0031]
  S --> T{Kết quả}
  T -- đúng --> T1[200 + token + cookie]
  T -- sai mật khẩu --> T2[401 INVALID_CREDENTIALS]
  T -- đang khóa --> T3[423 ACCOUNT_TEMPORARILY_LOCKED]
```

### Vòng đời một challenge
```mermaid
stateDiagram-v2
  [*] --> Active: generate (đã lưu)
  Active --> Consumed: login dùng (đúng hoặc sai)
  Active --> Expired: quá 300 giây
  Expired --> [*]: dọn khỏi store hoặc bị take
  Consumed --> [*]
```
