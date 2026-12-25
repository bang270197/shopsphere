# Use cases — Identity: đăng xuất mọi thiết bị `POST /api/v1/auth/logout`

**Ticket:** [backlog/0032-identity-logout-api.md](../../backlog/0032-identity-logout-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-25

## Summary
Người dùng đã đăng nhập gọi một API để đăng xuất khỏi **mọi thiết bị**: hệ thống thu hồi toàn bộ refresh token còn hiệu lực của họ, xóa cookie refresh trên trình duyệt đang gọi và ghi sự kiện bảo mật `LOGOUT`. API chỉ cần access token hợp lệ (Bearer); không cần cookie refresh, không đòi tài khoản đang `ACTIVE`, không đòi vai trò. Kèm theo là bộ xác thực Bearer tối thiểu (chỉ áp cho endpoint này) để kiểm access token. Hợp đồng: [ADR 0020](../../decisions/0020-logout-api-contract.md) (thắng khi mâu thuẫn với [design-logout.md](../../decisions/design-logout.md)).

## Actors
- **Người dùng đã đăng nhập** (bất kỳ vai trò, bất kỳ trạng thái tài khoản): gọi API với access token.
- **Kẻ tấn công / client lỗi**: gửi token thiếu, sai, hết hạn, sai loại, hoặc cố đăng xuất người khác (bị chặn: `userId` chỉ lấy từ `sub`).

## Use cases

### UC-1 — Đăng xuất khỏi mọi thiết bị
- **Actor:** người dùng đã đăng nhập · **Preconditions:** có access token chưa hết hạn (tạo ở đăng nhập, ticket 0031) · **Trigger:** bấm đăng xuất.
- **Main flow:**
  1. Client gửi `POST /api/v1/auth/logout` với `Authorization: Bearer <access>` và `X-Client-Message-Id`; không có body; cookie `refresh_token` tùy chọn.
  2. `CorrelationFilter` kiểm mã tương quan; `BearerAuthenticationFilter` kiểm token (chữ ký, `iss`, `aud`, `exp`, `sub` là UUID, đúng loại access token) và đặt `userId` vào `SecurityContext`.
  3. `AuthController.logout` đặt `userId` vào MDC, gọi `AuthLogoutService`.
  4. `LogoutWriter` (một transaction): một câu `UPDATE ... RETURNING family_id` thu hồi mọi token của user chưa thu hồi và chưa hết hạn; ghi sự kiện `LOGOUT`.
  5. Trả `200` với `revokedSessions` = số family bị thu hồi, `Set-Cookie` xóa `refresh_token`, `Cache-Control: no-store`.
- **Alternative / error flows:** thiếu/không phải Bearer → 401 `MISSING_ACCESS_TOKEN`; sai chữ ký/iss/aud/thiếu claim/rác → 401 `INVALID_ACCESS_TOKEN`; hết hạn → 401 `ACCESS_TOKEN_EXPIRED`; refresh token hoặc JWT không phải access token → 401 `UNSUPPORTED_TOKEN_TYPE`; thiếu/sai `X-Client-Message-Id` → 400 (trước cả 401); lỗi ghi → rollback, 500; DB tạm thời không dùng được → 503.
- **Postconditions:** mọi refresh token của user có `revoked_at`; có một dòng `user_security_events` loại `LOGOUT`; cookie bị xóa phía client. Access token đã phát vẫn dùng được tới khi hết hạn (tối đa 15 phút, chấp nhận ở MVP).
- **Business rules:** `userId` luôn từ `sub`; `revokedSessions` đếm family thực sự bị thu hồi trong lần gọi này; idempotent; không kiểm trạng thái user; cookie xóa chỉ ở phản hồi thành công.

```mermaid
flowchart TD
  A[POST /auth/logout] --> B{X-Client-Message-Id hợp lệ?}
  B -- không --> B1[400 CLIENT_MESSAGE_ID_INVALID]
  B -- có --> C{Authorization: Bearer có token?}
  C -- không --> C1[401 MISSING_ACCESS_TOKEN]
  C -- có --> D{Token hợp lệ?}
  D -- dạng refresh token / thiếu roles,perms --> D1[401 UNSUPPORTED_TOKEN_TYPE]
  D -- hết hạn, chữ ký đúng --> D2[401 ACCESS_TOKEN_EXPIRED]
  D -- sai chữ ký, iss, aud, sub, rác --> D3[401 INVALID_ACCESS_TOKEN]
  D -- hợp lệ --> E[BEGIN: thu hồi mọi family còn hiệu lực + ghi LOGOUT]
  E -- lỗi --> E1[ROLLBACK: 500 hoặc 503]
  E -- ok --> F[COMMIT: 200 revokedSessions + xóa cookie]
```

### UC-2 — Đăng xuất lặp lại (idempotent)
- **Actor:** người dùng · **Preconditions:** đã đăng xuất, hoặc không có phiên nào · **Trigger:** gọi lại với access token còn hạn.
- **Main flow:** như UC-1; không còn token nào để thu hồi nên `revokedSessions = 0`; vẫn ghi một sự kiện `LOGOUT` và vẫn xóa cookie.
- **Business rules:** token đã thu hồi hoặc đã hết hạn không bị chạm và không được đếm; hai lần gọi đồng thời chia nhau số family (tổng đúng bằng số family, không family nào bị đếm hai lần).

### UC-3 — Đăng xuất khi tài khoản không còn dùng được
- **Actor:** người dùng có tài khoản `DISABLED`, `LOCKED`, đã xóa mềm, hoặc không có vai trò · **Trigger:** gọi với access token còn hạn.
- **Main flow:** như UC-1. Bộ xác thực Bearer **không tra DB** nên không biết trạng thái user; thu hồi vẫn thực hiện. Token hợp lệ của user không tồn tại cũng cho `200` với `0` (không có gì để thu hồi).
- **Business rules:** thu hồi thông tin xác thực không phải nghiệp vụ cần tài khoản `ACTIVE`; API nghiệp vụ khác (lát 4) sẽ kiểm trạng thái.

## Non-functional notes
- **Bảo mật:** `userId` không bao giờ lấy từ body/query/cookie; log và sự kiện không có token, cookie, header `Authorization`; thông điệp 401 tiếng Việt, cùng cấu trúc, không lộ chi tiết thư viện; token giả (sai chữ ký) không bao giờ lộ là "hết hạn".
- **Hiệu năng:** một `UPDATE` + một `INSERT`, không vòng lặp từng dòng.
- **Dữ liệu cá nhân:** sự kiện ghi `user_id`, IP (`getRemoteAddr()`), user agent (cắt vừa cột).

## Assumptions & open questions
- Assumption: một "phiên" = một `family_id` của `refresh_tokens` (V3); không tạo bảng `refresh_sessions` (ADR 0020 điểm 1).
- Assumption: thông điệp thành công là tiếng Việt cố định "Đăng xuất thành công" (design gốc ghi tiếng Anh; conventions yêu cầu tiếng Việt).
- Open (Owner): token hợp lệ của user không tồn tại → hiện `200` với `0` và vẫn ghi sự kiện (event không có FK). Có muốn từ chối không? Đề xuất giữ nguyên (không tra user).
- Open (Owner): `Set-Cookie` xóa có thêm `Expires=Thu, 01 Jan 1970 ...` do `ResponseCookie` tự sinh khi `Max-Age=0` (vô hại, tương thích trình duyệt cũ), design gốc không liệt kê.

## Out of scope
Rate limiting (ticket chung); thu hồi access token ngay; API refresh và đồng thời refresh/logout (lát 6; TC-16 chỉ kiểm phía DB); `@PreAuthorize` và tra trạng thái user cho API khác (lát 4); frontend; đăng xuất một thiết bị; danh sách thiết bị; kiểm `Origin` bổ sung.

## Related
- API design: [api-design-java-api.md](api-design-java-api.md) · Test cases: [test-cases.md](test-cases.md) · Ticket: [0032](../../backlog/0032-identity-logout-api.md) · ADR: [0020](../../decisions/0020-logout-api-contract.md)
