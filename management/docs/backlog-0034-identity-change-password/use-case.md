# Use cases — Identity: đổi mật khẩu `POST /api/v1/auth/change-password`

**Ticket:** [backlog/0034-identity-change-password-api.md](../../backlog/0034-identity-change-password-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-25

## Summary
Người dùng đang đăng nhập tự đổi mật khẩu: nhập mật khẩu hiện tại, mật khẩu mới và xác nhận. Hệ thống xác minh mật khẩu hiện tại, mã hóa mật khẩu mới bằng BCrypt, thu hồi **mọi** refresh token (đăng xuất mọi thiết bị), ghi sự kiện `PASSWORD_CHANGED` và xóa cookie refresh. Không cấp token mới: client xóa access token và đưa người dùng về trang đăng nhập. Hợp đồng: [ADR 0022](../../decisions/0022-change-password-api-contract.md) (thắng khi mâu thuẫn với [design-change-password.md](../../decisions/design-change-password.md)); test case: [test-cases.md](test-cases.md).

## Actors
- **Người dùng ACTIVE đã đăng nhập**: đổi mật khẩu của chính mình.
- **Người dùng bị khóa (tay hoặc do đăng nhập sai, status LOCKED), vô hiệu hóa hoặc đã xóa mềm**: token còn hạn nhưng bị từ chối `403 ACCOUNT_NOT_ACTIVE`.
- **Kẻ giữ access token bị đánh cắp / client lỗi**: có thể thử đoán mật khẩu hiện tại (rủi ro đã biết, chờ rate limiting), gửi token sai, hoặc cố đổi mật khẩu người khác bằng `userId` trong body (bị từ chối).

## Use cases

### UC-1 — Đổi mật khẩu thành công
- **Actor:** người dùng ACTIVE · **Preconditions:** access token còn hạn · **Trigger:** gửi form đổi mật khẩu.
- **Main flow:** (1) `POST /api/v1/auth/change-password`, `Authorization: Bearer`, `X-Client-Message-Id`, body `{currentPassword, newPassword, confirmNewPassword}`. (2) `CorrelationFilter` kiểm mã tương quan; `BearerAuthenticationFilter` kiểm token và đặt `userId` (= `sub`). (3) Validate body (mật khẩu mới 8..72 byte UTF-8). (4) Service kiểm xác nhận khớp. (5) `ChangePasswordWriter` (một transaction): khóa dòng user, kiểm ACTIVE/chưa xóa, kiểm mật khẩu hiện tại, kiểm mật khẩu mới khác cũ, ghi hash BCrypt mới + `password_changed_at` + `failed_login_attempts = 0`, thu hồi mọi refresh token, ghi `PASSWORD_CHANGED`. (6) `200` với `message`, `passwordChangedAt`, `revokedSessions`; `Set-Cookie` xóa `refresh_token`; `Cache-Control: no-store`.
- **Business rules:** mật khẩu không bị trim/normalize; `revokedSessions` = số `family_id` thu hồi lần này (0 nếu không có phiên); user bị khóa do đăng nhập sai (status LOCKED + `locked_until`) nhận 403 `ACCOUNT_NOT_ACTIVE`, không đổi gì; không cấp token mới.
- **Postconditions:** đăng nhập bằng mật khẩu cũ → `401 INVALID_CREDENTIALS`, bằng mật khẩu mới → 200; refresh token cũ có `revoked_at`; access token cũ còn dùng được tối đa 15 phút (chấp nhận trong MVP).

### UC-2 — Bị từ chối do dữ liệu hoặc mật khẩu hiện tại
- Sai mật khẩu hiện tại → `401 INVALID_CURRENT_PASSWORD` (không đổi gì, không ghi sự kiện, **không tăng `failed_login_attempts`, không khóa tài khoản** dù lặp nhiều lần). Xác nhận không khớp → `400 PASSWORD_MISMATCH`. Mật khẩu mới trùng hiện tại → `400 NEW_PASSWORD_SAME_AS_CURRENT`. Thiếu/rỗng/JSON hỏng/trường lạ/mật khẩu mới ngắn, dài, chứa NUL → `400 VALIDATION_ERROR` kèm thông điệp theo trường. Frontend phải phân biệt `INVALID_CURRENT_PASSWORD` với 401 của token để không kích hoạt luồng làm mới/đăng xuất.

### UC-3 — Token hoặc tài khoản không dùng được
- Thiếu/không phải Bearer → `MISSING_ACCESS_TOKEN`; sai chữ ký/iss/aud/`sub` → `INVALID_ACCESS_TOKEN` (cũng khi không có bản ghi user); hết hạn → `ACCESS_TOKEN_EXPIRED`; sai loại → `UNSUPPORTED_TOKEN_TYPE`; thiếu/sai `X-Client-Message-Id` → 400 (trước cả 401); LOCKED/DISABLED/xóa mềm → `403 ACCOUNT_NOT_ACTIVE`; DB tạm thời không dùng được → 503; lỗi giữa chừng → rollback và 500.

### UC-4 — Hai lần đổi mật khẩu đồng thời
- Hai request cùng mật khẩu hiện tại: khóa dòng user xếp hàng; request đầu thành công, request sau kiểm lại trên hash mới và nhận `401 INVALID_CURRENT_PASSWORD`; đúng một sự kiện `PASSWORD_CHANGED`.

```mermaid
flowchart TD
  A[POST /auth/change-password] --> B{X-Client-Message-Id hợp lệ?}
  B -- không --> B1[400 CLIENT_MESSAGE_ID_INVALID]
  B -- có --> C{Bearer access token hợp lệ?}
  C -- không --> C1[401 theo mã token]
  C -- có --> D{Body hợp lệ? mật khẩu mới 8..72 byte}
  D -- không --> D1[400 VALIDATION_ERROR]
  D -- có --> E{newPassword = confirmNewPassword?}
  E -- không --> E1[400 PASSWORD_MISMATCH]
  E -- có --> F[Khóa dòng user FOR UPDATE]
  F --> G{Có bản ghi?}
  G -- không --> G1[401 INVALID_ACCESS_TOKEN]
  G -- có --> H{ACTIVE và chưa xóa mềm?}
  H -- không --> H1[403 ACCOUNT_NOT_ACTIVE]
  H -- có --> I{Mật khẩu hiện tại đúng?}
  I -- không --> I1[401 INVALID_CURRENT_PASSWORD]
  I -- có --> J{Mật khẩu mới khác hiện tại?}
  J -- không --> J1[400 NEW_PASSWORD_SAME_AS_CURRENT]
  J -- có --> K[Ghi hash mới, thu hồi refresh token, ghi PASSWORD_CHANGED, commit]
  K --> L[200 + xóa cookie + no-store]
  F -. DB tạm thời lỗi .-> M[503 SERVICE_UNAVAILABLE]
```

## Open
- Rate limiting (429) theo User ID và IP hoãn sang ticket chung: tới lúc đó kẻ giữ access token bị đánh cắp có thể dò mật khẩu hiện tại không giới hạn (ADR 0022 điểm 8).
- Kiểm thử Refresh vs Change Password chờ API refresh (lát 6b); frontend ngoài phạm vi.
