# Use cases — Identity: API chi tiết user `GET /api/v1/users/{id}`

**Ticket:** [backlog/0039-identity-get-user-detail-api.md](../../backlog/0039-identity-get-user-detail-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-28

## Summary
ADMIN cần xem chi tiết một tài khoản (đã biết `id`, thường từ danh sách ở ticket 0038). API chỉ đọc, trả dữ liệu cá nhân nên luôn `Cache-Control: no-store`. Quyền `user:read` kiểm bằng claim `perms` của access token (không tra DB mỗi request) và được kiểm **trước** khi xét `id`, nên người không có quyền không dò được sự tồn tại của user. Hợp đồng: [ADR 0025](../../decisions/0025-get-user-detail-api-contract.md) (thắng khi mâu thuẫn với [design](../../decisions/design-get-detail-user.md)); test case: [test-cases.md](test-cases.md); thiết kế API: [api-design-java-api.md](api-design-java-api.md).

## Actors
- **ADMIN**: có `user:read` trong token; xem chi tiết một user.
- **STAFF / CUSTOMER / token thiếu quyền**: gọi thử, phải nhận 403 bất kể `id` đúng, sai hay không có thật.
- **Người chưa đăng nhập hoặc token hỏng**: 401 với mã token cụ thể.
- **Gọi sai method** (`POST/PUT/PATCH/DELETE` trên `/users/{id}` hoặc `/users`; ADR 0025 điểm 10a): không token → 401; có token nhưng thiếu `user:read` → 403; đủ `user:read` → `405 METHOD_NOT_ALLOWED` kèm `Allow: GET`. Đường dẫn sâu hơn không bao giờ ra 405.
- **Kẻ có token ADMIN bị đánh cắp**: dò từng `id` không giới hạn tốc độ cho tới khi có rate limiting (ticket 0036).

## Use cases

### UC-1 — ADMIN xem chi tiết một user
- **Actor:** ADMIN · **Preconditions:** access token hợp lệ có `user:read`, `X-Client-Message-Id` hợp lệ, `id` là UUID của một user chưa xóa mềm · **Trigger:** bấm vào một dòng trong danh sách user.
- **Main flow:** (1) `GET /api/v1/users/{id}`. (2) `CorrelationFilter` kiểm mã tương quan. (3) `BearerAuthenticationFilter` kiểm chữ ký/`iss`/`aud`/hạn/loại token và lấy `perms` làm authority. (4) `SecurityConfig` kiểm `user:read`. (5) `UserController.getById` đọc chặt `id` bằng `StrictUuid`. (6) `UserDetailReader` (transaction chỉ đọc) tìm user chưa xóa mềm rồi lấy vai trò hiệu lực. (7) `200` với chín trường và `Cache-Control: no-store`.
- **Business rules:** `ACTIVE`, `LOCKED`, `DISABLED` đều `200`, `status` là giá trị cột DB (ADR 0025 điểm 6); `roles` chỉ gồm liên kết `user_roles` chưa thu hồi với vai trò chưa xóa mềm (sắp theo mã), không có thì `[]`; `lastLoginAt` và `passwordChangedAt` là `null` (khóa vẫn có mặt) nếu chưa có dữ liệu; không có `password_hash`, `failed_login_attempts`, `locked_until`, `deleted_at`, `version`, token, phiên hay audit.
- **Postconditions:** không ghi gì vào DB, không ghi sự kiện bảo mật.

### UC-2 — `id` sai định dạng
- **Main flow:** người có `user:read` gửi `id` không đúng 8-4-4-4-12 hex ASCII (`abc`, `123`, thiếu ký tự, không dấu gạch, có ngoặc/khoảng trắng, `1-1-1-1-1`) → `400 INVALID_UUID`. Thông điệp không echo giá trị. UUID chữ hoa vẫn hợp lệ.
- **Alternative:** `id` có `%00`, `%2F`... có thể bị Tomcat/firewall từ chối ngay bằng trang 400 của container (không có bao của ứng dụng); không bao giờ `200` hay `5xx`.

### UC-3 — User không tồn tại hoặc đã xóa mềm
- **Main flow:** UUID hợp lệ nhưng không có bản ghi, hoặc bản ghi có `deleted_at` → `404 USER_NOT_FOUND`. Hai trường hợp cho cùng một phản hồi (không lộ việc "từng tồn tại").

### UC-4 — Người không có quyền
- **Main flow:** token hợp lệ nhưng `perms` thiếu `user:read` → `403 FORBIDDEN` dạng bao, **trước** cả `400 INVALID_UUID` và `404`; không lộ dữ liệu user (kể cả khi `id` có thật).

### UC-5 — Token thiếu hoặc hỏng
- **Main flow:** không có `Authorization` → `401 MISSING_ACCESS_TOKEN`; rác/sai chữ ký → `INVALID_ACCESS_TOKEN`; hết hạn → `ACCESS_TOKEN_EXPIRED`; sai loại → `UNSUPPORTED_TOKEN_TYPE`. `401` đến trước kiểm `id` (không token + `id` sai vẫn `401`). Thiếu/sai `X-Client-Message-Id` → `400 CLIENT_MESSAGE_ID_INVALID` trước cả `401`.

### UC-6 — Hạ tầng lỗi
- **Main flow:** DB tạm thời không khả dụng → `503 SERVICE_UNAVAILABLE`; lỗi khác → `500 INTERNAL_SERVER_ERROR`; không lộ chi tiết nội bộ.

## Flowchart

```mermaid
flowchart TD
  A[GET /api/v1/users/id] --> B{X-Client-Message-Id hợp lệ?}
  B -- không --> E1[400 CLIENT_MESSAGE_ID_INVALID]
  B -- có --> C{Access token hợp lệ?}
  C -- không --> E2[401 MISSING / INVALID / EXPIRED / UNSUPPORTED_TOKEN_TYPE]
  C -- có --> D{perms có user:read?}
  D -- không --> E3[403 FORBIDDEN]
  D -- có --> F{id đúng 8-4-4-4-12 hex?}
  F -- không --> E4[400 INVALID_UUID]
  D -- có, nhưng method khác GET --> E6[405 METHOD_NOT_ALLOWED + Allow: GET]
  F -- có --> G{User chưa xóa mềm?}
  G -- không --> E5[404 USER_NOT_FOUND]
  G -- có --> H[Lấy vai trò hiệu lực, map UserDetailResponse]
  H --> I[200 data + Cache-Control: no-store]
  G -. DB tạm lỗi .-> E6[503 SERVICE_UNAVAILABLE]
```

## State diagram
Entity `users` có vòng đời trạng thái, nhưng API này **chỉ đọc** nên không đổi trạng thái; nó hiển thị mọi trạng thái chưa xóa mềm:

```mermaid
stateDiagram-v2
  [*] --> ACTIVE: đăng ký
  ACTIVE --> LOCKED: sai mật khẩu quá ngưỡng / ADMIN khóa
  LOCKED --> ACTIVE: hết khóa tạm khi đăng nhập / ADMIN mở
  ACTIVE --> DISABLED: ADMIN vô hiệu hóa
  ACTIVE --> Deleted: xóa mềm
  LOCKED --> Deleted: xóa mềm
  DISABLED --> Deleted: xóa mềm
  note right of Deleted: GET /users/{id} trả 404 USER_NOT_FOUND\nACTIVE, LOCKED, DISABLED đều trả 200
```
