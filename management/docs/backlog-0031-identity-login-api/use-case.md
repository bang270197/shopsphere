# Use cases — Identity: API đăng nhập `POST /api/v1/auth/login`

**Ticket:** [backlog/0031-identity-login-api.md](../../backlog/0031-identity-login-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-24

> **Cập nhật (ticket 0035, ADR 0023):** từ Login v2.0, mọi luồng đăng nhập thêm bước 0: kiểm và tiêu thụ CAPTCHA (`captchaId` + `captchaAnswer`) trước khi tra user; xem [use-case 0035](../backlog-0035-identity-captcha/use-case.md).

## Summary
Người dùng đã đăng ký đăng nhập bằng username hoặc email cùng mật khẩu, nhận access token JWT (15 phút) trong JSON và refresh token trong cookie `HttpOnly`. Sai mật khẩu 5 lần liên tiếp khóa tài khoản 15 phút; mọi thất bại xác thực dùng chung một phản hồi để không lộ tài khoản có tồn tại hay không. Hợp đồng gốc: [design-login.md](../../decisions/design-login.md); bản cuối: [ADR 0019](../../decisions/0019-login-api-contract.md).

## Actors
- **Khách chưa đăng nhập (client web):** gọi endpoint công khai, gửi `X-Client-Message-Id` (tiền tố `anonymous`).
- **Kẻ tấn công:** thử mật khẩu, dò tài khoản, cố tình khóa tài khoản người khác (chưa có rate limiting, ADR 0019 điểm 15).
- **Hệ thống (lazy unlock):** mở khóa khi nhận request sau khi hết hạn khóa; không có job nền.

## Use cases

### UC-1 — Đăng nhập thành công
- **Actor:** khách đã đăng ký · **Preconditions:** tài khoản `ACTIVE`, chưa xóa mềm, không bị khóa · **Trigger:** gửi `{identifier, password}`.
- **Main flow:** 1. Kiểm cấu trúc (400 nếu sai). 2. Tìm user theo username/email (không phân biệt hoa/thường, đã cắt khoảng trắng). 3. BCrypt so mật khẩu (ngoài transaction). 4. Transaction ngắn: khóa dòng, kiểm lại trạng thái, đặt bộ đếm 0, `last_login_at`, nạp roles/perms, lưu refresh token (hash), ghi `LOGIN_SUCCESS`. 5. Phát JWT, đặt cookie, trả 200.
- **Alternative / error flows:** xem UC-2..UC-5.
- **Postconditions:** 1 dòng `refresh_tokens` (family mới), 1 sự kiện `LOGIN_SUCCESS`, bộ đếm 0.
- **Business rules:** refresh token chỉ trong cookie; JWT chứa `roles` và `perms` nạp từ DB (không xóa mềm).

```mermaid
flowchart TD
  A[POST /auth/login] --> V{Cấu trúc hợp lệ?}
  V -- không --> E400[400 VALIDATION_ERROR]
  V -- có --> F{Tìm thấy user?}
  F -- không --> D[BCrypt giả] --> E401[401 INVALID_CREDENTIALS]
  F -- có --> B[BCrypt thật] --> L[Khóa dòng, kiểm lại trạng thái]
  L --> S{Trạng thái}
  S -- DISABLED --> E401
  S -- LOCKED còn hạn --> P{Đúng mật khẩu và khóa tạm?}
  P -- có --> E423[423 ACCOUNT_TEMPORARILY_LOCKED]
  P -- không --> E401
  S -- ACTIVE hoặc hết hạn khóa --> M{Mật khẩu đúng?}
  M -- có --> OK[200 + Set-Cookie]
  M -- không --> C[Tăng bộ đếm; lần 5 khóa 15 phút] --> E401
```

### UC-2 — Đăng nhập thất bại (sai mật khẩu hoặc tài khoản không dùng được)
- **Flow:** sai mật khẩu, user không tồn tại, xóa mềm, `DISABLED` → cùng `401 INVALID_CREDENTIALS`, không token, không cookie. Sai mật khẩu của user tồn tại: bộ đếm +1, ghi `LOGIN_FAILED` (commit dù trả 401). User không tồn tại: không ghi gì vào bảng hay log.
- **Rules:** BCrypt giả khi không tìm thấy user để cân bằng thời gian.

### UC-3 — Khóa tài khoản sau 5 lần sai
- Lần sai thứ 5: `status=LOCKED`, `failed_login_attempts=5`, `locked_until=now+15 phút`, ghi `LOGIN_FAILED` + `ACCOUNT_LOCKED`, vẫn trả 401.
- Đang khóa còn hạn: đúng mật khẩu → `423 ACCOUNT_TEMPORARILY_LOCKED` (không lộ thời điểm mở); sai mật khẩu → 401, không đổi bộ đếm, không kéo dài khóa.

### UC-4 — Mở khóa tự động (lazy)
- Khi `locked_until <= now` ở request kế tiếp: ghi `ACCOUNT_UNLOCKED` đúng một lần, đặt `ACTIVE`, bộ đếm 0, rồi xác thực tiếp. Sai mật khẩu sau mở khóa: bộ đếm bắt đầu lại từ 1. `DISABLED` và khóa tay của ADMIN không bao giờ tự mở.

### UC-5 — Dữ liệu đầu vào sai
- Thiếu/rỗng identifier, identifier > 255 ký tự, mật khẩu < 8 ký tự hoặc > 72 byte, NUL/surrogate lẻ, JSON sai, trường lạ, thiếu/sai `X-Client-Message-Id` → 400; không tính vào bộ đếm, không sự kiện, không BCrypt.

## Lifecycle (trạng thái tài khoản dưới góc nhìn đăng nhập)
```mermaid
stateDiagram-v2
  [*] --> ACTIVE
  ACTIVE --> ACTIVE: sai 1..4 lần (đếm), đúng (reset)
  ACTIVE --> LOCKED: sai lần 5 (locked_until = +15 phút)
  LOCKED --> ACTIVE: request sau locked_until (lazy unlock)
  ACTIVE --> DISABLED: ADMIN (lát sau)
  LOCKED --> DISABLED: ADMIN (lát sau)
  DISABLED --> [*]: không tự mở
```

## Non-functional notes
- BCrypt chạy ngoài transaction; transaction ngắn dùng `SELECT ... FOR UPDATE` nên request đồng thời của một tài khoản xếp hàng (không mất lượt đếm, khóa đúng một lần).
- Dữ liệu cá nhân: không log mật khẩu, hash, token, cookie, email, identifier (kể cả băm); chỉ `userId`. IP từ `getRemoteAddr()`.
- Cấu hình: `JWT_SECRET` (>= 32 byte, bắt buộc ngoài profile test), `JWT_EXPIRATION_MINUTES` (15), `REFRESH_TOKEN_EXPIRATION_DAYS` (7), `REFRESH_COOKIE_SECURE`.

## Assumptions & open questions
- Assumption: khóa tay của ADMIN (`LOCKED`, không có `locked_until`) trả 401 chung kể cả đúng mật khẩu (không phải "tạm thời"). Open: Owner xác nhận khi làm lát quản trị.
- Assumption: lỗi DB tạm thời (mất kết nối, timeout, khóa dòng thất bại) → 503; lỗi khác → 500.
- Open: chưa có rate limiting nên kẻ tấn công có thể cố tình khóa tài khoản người khác (đã chấp nhận ở ADR 0019 điểm 15).

## Out of scope
Rate limiting, refresh, logout, kiểm tra access token ở request khác, `@PreAuthorize`, danh sách proxy tin cậy cho `X-Forwarded-For`, đổi mật khẩu, nhiều thiết bị.

## Related
- [api-design-java-api.md](api-design-java-api.md) · [test-cases.md](test-cases.md) · [ADR 0019](../../decisions/0019-login-api-contract.md)
