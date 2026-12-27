# Use cases — Identity: người dùng hiện tại `GET /api/v1/auth/me`

**Ticket:** [backlog/0033-identity-auth-me-api.md](../../backlog/0033-identity-auth-me-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-25

## Summary
Người dùng đã đăng nhập gọi một API để lấy hồ sơ, trạng thái và các vai trò **hiện hành** của chính mình (frontend dùng để hiển thị tài khoản và điều khiển giao diện). API chỉ đọc; danh tính lấy từ `sub` của access token, vai trò đọc từ DB (không tin claim `roles` của JWT). Chỉ tài khoản `ACTIVE` và chưa xóa mềm được đọc. Hợp đồng: [ADR 0021](../../decisions/0021-auth-me-api-contract.md) (thắng khi mâu thuẫn với [design-auth-me.md](../../decisions/design-auth-me.md)); test case: [test-cases.md](test-cases.md).

## Actors
- **Người dùng đã đăng nhập** có tài khoản `ACTIVE`: gọi API với access token.
- **Người dùng bị khóa tay, vô hiệu hóa hoặc đã xóa mềm**: token còn hạn nhưng bị từ chối `403 ACCOUNT_NOT_ACTIVE` (client xóa trạng thái đăng nhập).
- **Client lỗi / kẻ tấn công**: token thiếu, sai, hết hạn, sai loại, hoặc cố xem người khác bằng `userId` trong query/header/body (bị bỏ qua).

## Use cases

### UC-1 — Xem thông tin tài khoản hiện tại
- **Actor:** người dùng ACTIVE · **Preconditions:** có access token chưa hết hạn · **Trigger:** mở trang tài khoản / khởi động app.
- **Main flow:** (1) `GET /api/v1/auth/me`, `Authorization: Bearer`, `X-Client-Message-Id`, không body. (2) `CorrelationFilter` kiểm mã tương quan; `BearerAuthenticationFilter` kiểm token và đặt `userId` (= `sub`). (3) `AuthController.me` đặt `userId` vào MDC, gọi `AuthCurrentUserService`. (4) `CurrentUserReader` (một transaction chỉ đọc) đọc user rồi vai trò hiện hành sắp theo `code`. (5) `200` với `id, username, email, status, roles, createdAt, lastLoginAt` và `Cache-Control: no-store`.
- **Business rules:** vai trò từ `user_roles` chưa thu hồi và `roles` chưa xóa mềm; không vai trò → `[]`; chưa từng đăng nhập → `lastLoginAt: null`; user bị khóa do đăng nhập sai (status LOCKED + `locked_until`, ADR 0019) nhận 403 `ACCOUNT_NOT_ACTIVE` như mọi user LOCKED (Owner chốt 2026-12-25, xem ADR 0021 mục Điều chỉnh); không trả `password_hash`, bộ đếm, `locked_until`, `deleted_at`, `version`, quyền, token; không ghi sự kiện bảo mật.
- **Postconditions:** không đổi dữ liệu.

### UC-2 — Bị từ chối vì tài khoản không còn hoạt động
- Token hợp lệ, bản ghi tồn tại nhưng `status` là `LOCKED`/`DISABLED` hoặc `deleted_at` khác null → `403 ACCOUNT_NOT_ACTIVE`. Không có bản ghi → `401 INVALID_ACCESS_TOKEN` (không dùng 404, không lộ sự tồn tại).

### UC-3 — Token không dùng được
- Thiếu/không phải Bearer → 401 `MISSING_ACCESS_TOKEN`; sai chữ ký/iss/aud/`sub`/rác → `INVALID_ACCESS_TOKEN`; hết hạn → `ACCESS_TOKEN_EXPIRED`; refresh token hoặc JWT không phải access token → `UNSUPPORTED_TOKEN_TYPE`; thiếu/sai `X-Client-Message-Id` → 400 (trước cả 401); DB tạm thời không dùng được → 503; lỗi khác → 500.

```mermaid
flowchart TD
  A[GET /auth/me] --> B{X-Client-Message-Id hợp lệ?}
  B -- không --> B1[400 CLIENT_MESSAGE_ID_INVALID]
  B -- có --> C{Bearer access token hợp lệ?}
  C -- thiếu --> C1[401 MISSING_ACCESS_TOKEN]
  C -- hết hạn --> C2[401 ACCESS_TOKEN_EXPIRED]
  C -- sai loại --> C3[401 UNSUPPORTED_TOKEN_TYPE]
  C -- sai khác --> C4[401 INVALID_ACCESS_TOKEN]
  C -- hợp lệ --> D{Có bản ghi user theo sub?}
  D -- không --> D1[401 INVALID_ACCESS_TOKEN]
  D -- có --> E{deleted_at null và status ACTIVE?}
  E -- không --> E1[403 ACCOUNT_NOT_ACTIVE]
  E -- có --> F[Đọc vai trò hiện hành từ DB]
  F --> G[200 CurrentUserResponse + no-store]
  D -. DB tạm thời lỗi .-> H[503 SERVICE_UNAVAILABLE]
```

## Open
- Vai trò trong JWT có thể cũ tới 15 phút so với `/me`; chiến lược nhất quán cho API nhạy cảm là việc của lát 4 (ngoài phạm vi).
- Token cấp trước khi user bị khóa (kể cả khóa do đăng nhập sai) vẫn qua bộ lọc nhưng `/me` trả 403 `ACCOUNT_NOT_ACTIVE` vì trạng thái đọc từ DB mỗi lần (ADR 0021 mục Điều chỉnh).
