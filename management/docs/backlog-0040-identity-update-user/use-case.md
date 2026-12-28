# Use cases — Identity: API cập nhật user `PATCH /api/v1/users/{id}`

**Ticket:** [backlog/0040-identity-update-user-api.md](../../backlog/0040-identity-update-user-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-28

## Summary
ADMIN (hoặc người có quyền `user:update`) sửa `username`, `email`, `status` của một tài khoản **khác**: đổi tên đăng nhập, đổi email, khóa, vô hiệu hóa hoặc mở lại. Khi khóa/vô hiệu hóa, mọi refresh token của tài khoản đó bị thu hồi ngay trong cùng transaction; hệ thống không bao giờ để số ADMIN đang hoạt động về 0. Hợp đồng gốc: [design-update-user.md](../../decisions/design-update-user.md); các điểm chốt thêm và quyết định khi lệch code: [ADR 0026](../../decisions/0026-update-user-api-contract.md) (thắng khi mâu thuẫn).

## Actors
- **ADMIN / người có `user:update`:** người gọi API (danh tính lấy từ `sub` của access token, không từ body).
- **Người dùng bị tác động:** tài khoản đích; mất refresh token khi bị khóa/vô hiệu hóa, đăng nhập lại được sau khi được mở.
- **Người không có quyền (CUSTOMER, STAFF chỉ `user:read`...) và người chưa đăng nhập:** bị từ chối.
- **Hệ thống đăng nhập:** đọc `status`, `locked_until`, bộ đếm sai mà API này đặt lại.

## Use cases

### UC-1 — Đổi email hoặc username của một user
- **Actor:** ADMIN · **Preconditions:** token Bearer hợp lệ có `user:update`; user đích tồn tại, chưa xóa mềm, khác người gọi · **Trigger:** `PATCH /api/v1/users/{id}` với `email` và/hoặc `username`.
- **Main flow:** 1. Lọc `X-Client-Message-Id` và xác thực token, kiểm `user:update`. 2. Đọc `id` (UUID chặt), đọc và kiểm toàn bộ body, cắt khoảng trắng hai đầu. 3. Khóa dòng user đích; không có thay đổi thật thì trả luôn. 4. Kiểm trùng username/email (không phân biệt hoa/thường, kể cả user đã xóa mềm, loại trừ chính user). 5. Áp thay đổi, lưu, ghi `USERNAME_CHANGED`/`EMAIL_CHANGED` (trước/sau, actor, IP) cùng transaction. 6. Trả `200` chi tiết user (như `GET /users/{id}`) với `Cache-Control: no-store`.
- **Alternative / error flows:** trùng → `409 USERNAME_ALREADY_EXISTS`/`EMAIL_ALREADY_EXISTS` (không đổi gì); hai request đua cùng tên → một `200`, một `409`; sai định dạng → `400 VALIDATION_ERROR` (một trường sai thì **không** áp dụng trường nào, atomic).
- **Postconditions:** `updatedAt` tăng; mỗi thay đổi thật một sự kiện; JWT đang sống không đổi (không chứa hai trường này).
- **Business rules:** `username` `^[A-Za-z0-9_.]{4,50}$`; `email` hợp lệ ≤ 255; đổi cách viết hoa/thường của chính mình là thay đổi thật (vẫn hợp lệ); không cần OTP trong MVP.

### UC-2 — Khóa hoặc vô hiệu hóa một user
- **Actor:** ADMIN · **Preconditions:** như UC-1 · **Trigger:** `{"status":"LOCKED"}` hoặc `{"status":"DISABLED"}`.
- **Main flow:** như UC-1 đến bước kiểm trùng; nếu đích là ADMIN đang ACTIVE → vào `LastAdminGuard` (UC-4); đặt trạng thái bằng `User.lock()` (khóa tay, `locked_until = NULL`) hoặc `User.disable()`; **thu hồi mọi refresh token chưa thu hồi và chưa hết hạn** bằng một câu `UPDATE ... RETURNING`; ghi `ACCOUNT_LOCKED` (`metadata.source = ADMIN_MANUAL`) hoặc `ACCOUNT_DISABLED` kèm số phiên đã thu hồi; trả `200`.
- **Alternative / error flows:** `status` giống hiện tại là no-op (kể cả user đang `LOCKED` do đăng nhập sai: giữ `locked_until`); ghi sự kiện hoặc thu hồi token lỗi → rollback toàn bộ (user không đổi, token còn nguyên, không sự kiện).
- **Postconditions:** user không đăng nhập được; refresh token cũ không dùng lại được; access token đã cấp còn sống tới khi hết hạn (tối đa 15 phút, ADR 0020/0024/0026).
- **Business rules:** mọi chuyển giữa `ACTIVE`/`LOCKED`/`DISABLED` đều được phép (`DISABLED → LOCKED` đặt `locked_until = NULL`); khóa tay không tự mở sau 15 phút; `INVALID_STATUS_TRANSITION` khai báo nhưng chưa dùng.

### UC-3 — Mở khóa / kích hoạt lại một user
- **Actor:** ADMIN · **Trigger:** `{"status":"ACTIVE"}` cho user đang `LOCKED` hoặc `DISABLED`.
- **Main flow:** `User.activate()` đặt `ACTIVE`, `failed_login_attempts = 0`, `locked_until = NULL`; ghi `ACCOUNT_ACTIVATED`; không thu hồi token (user đã mất phiên khi bị khóa); trả `200`; user đăng nhập lại được.
- **Business rules:** user đã `ACTIVE` gửi `ACTIVE` là no-op.

### UC-4 — Bảo vệ ADMIN cuối cùng
- **Actor:** ADMIN · **Trigger:** khóa/vô hiệu hóa một user là ADMIN đang ACTIVE.
- **Main flow:** sau khi đã khóa dòng đích, lấy khóa advisory transaction dùng chung, đọc lại và đếm các ADMIN ACTIVE **khác** (user ACTIVE, chưa xóa mềm, có `user_roles` chưa thu hồi tới role `ADMIN` chưa xóa mềm). Còn ≥ 1 → tiếp tục; bằng 0 → `409 LAST_ACTIVE_ADMIN_PROTECTED`, không đổi gì, không thu hồi token, không sự kiện.
- **Alternative flows:** hai ADMIN cùng khóa nhau → khóa advisory tuần tự hóa, đúng một bên thắng, bên kia `409`; chỉ đổi `email`/`username` của ADMIN cuối vẫn `200`; ADMIN `LOCKED` sang `DISABLED` không làm giảm số ADMIN ACTIVE nên không qua guard.
- **Business rules:** người gọi không cần là ADMIN (chỉ cần `user:update`); đích tự cập nhật bị chặn ở UC-5 nên không "tự khóa".

### UC-5 — Tự cập nhật bị chặn
- **Actor:** ADMIN · **Trigger:** `{id}` trùng `sub`. → `403 SELF_UPDATE_NOT_ALLOWED` với mọi body hợp lệ (kể cả chỉ đổi email). Chỉ kiểm sau `404` và sau khi body đã hợp lệ (ADR 0026 điểm 3, 4).

### UC-6 — Yêu cầu bị từ chối vì thiếu quyền / token / header / định dạng
- Không có `X-Client-Message-Id` hợp lệ → `400 CLIENT_MESSAGE_ID_INVALID` (trước 401). Token thiếu/rác/hết hạn/sai loại → `401` (`MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE`). Thiếu `user:update` → `403 FORBIDDEN` **trước mọi kiểm tra khác** (không dò được user có tồn tại). `id` sai UUID → `400 INVALID_UUID`. `Content-Type` khác JSON → `415`. Body: `{}`/rỗng → `EMPTY_UPDATE_REQUEST`; JSON hỏng/mảng → `INVALID_REQUEST`; trường lạ (`roles`, `password`, `id`...) → `UNSUPPORTED_FIELD`; giá trị sai/`null`/rỗng/status ngoài danh sách → `VALIDATION_ERROR`. User không có hoặc đã xóa mềm → `404 USER_NOT_FOUND` (cùng phản hồi).

### UC-7 — Hạ tầng lỗi
- DB tạm thời không dùng được → `503 SERVICE_UNAVAILABLE`; lỗi khác → `500 INTERNAL_SERVER_ERROR`; không lộ SQL, stack trace hay tên bảng; mọi ghi đã rollback.

## Flowchart
```mermaid
flowchart TD
  A[PATCH /users/id] --> H{X-Client-Message-Id hợp lệ?}
  H -- không --> E0[400 CLIENT_MESSAGE_ID_INVALID]
  H -- có --> T{Bearer token hợp lệ?}
  T -- không --> E1[401 token]
  T -- có --> P{perms có user:update?}
  P -- không --> E2[403 FORBIDDEN]
  P -- có --> U{id đúng UUID?}
  U -- không --> E3[400 INVALID_UUID]
  U -- có --> B{Body hợp lệ?}
  B -- rỗng --> E4[400 EMPTY_UPDATE_REQUEST]
  B -- hỏng/mảng --> E5[400 INVALID_REQUEST]
  B -- trường lạ --> E6[400 UNSUPPORTED_FIELD]
  B -- giá trị sai --> E7[400 VALIDATION_ERROR]
  B -- ok --> L[Khóa dòng user đích FOR UPDATE]
  L --> F{Có và chưa xóa mềm?}
  F -- không --> E8[404 USER_NOT_FOUND]
  F -- có --> S{id = sub?}
  S -- có --> E9[403 SELF_UPDATE_NOT_ALLOWED]
  S -- không --> N{Có thay đổi thật?}
  N -- không --> OK0[200 giữ updatedAt, không sự kiện]
  N -- có --> D{Trùng username/email?}
  D -- có --> E10[409 USERNAME/EMAIL_ALREADY_EXISTS]
  D -- không --> G{ADMIN ACTIVE bị khóa/vô hiệu hóa?}
  G -- có --> K[Khóa advisory + đếm ADMIN khác]
  K --> Z{Còn ADMIN khác?}
  Z -- không --> E11[409 LAST_ACTIVE_ADMIN_PROTECTED]
  Z -- có --> W
  G -- không --> W[Áp thay đổi + lưu + chốt unique index]
  W --> R{Khóa/vô hiệu hóa?}
  R -- có --> RV[Thu hồi refresh token] --> EV
  R -- không --> EV[Ghi sự kiện bảo mật] --> OK[Commit, 200 UserDetailResponse]
```

## Lifecycle
Trạng thái tài khoản (`users.status`) và tác động của API này. Mọi chuyển được phép; `DELETED` không phải trạng thái ở đây (xóa mềm là chức năng riêng, `deleted_at`).
```mermaid
stateDiagram-v2
  [*] --> ACTIVE: đăng ký
  ACTIVE --> LOCKED: ADMIN khóa tay (locked_until NULL, thu hồi token, ACCOUNT_LOCKED)
  ACTIVE --> LOCKED: đăng nhập sai đủ ngưỡng (locked_until có hạn, ADR 0019)
  ACTIVE --> DISABLED: ADMIN vô hiệu hóa (thu hồi token, ACCOUNT_DISABLED)
  LOCKED --> ACTIVE: ADMIN mở (reset bộ đếm và locked_until, ACCOUNT_ACTIVATED)
  LOCKED --> ACTIVE: hết khóa tạm, đăng nhập kế tiếp (chỉ khi có locked_until)
  LOCKED --> DISABLED: ADMIN vô hiệu hóa (thu hồi token còn lại)
  DISABLED --> ACTIVE: ADMIN kích hoạt lại (ACCOUNT_ACTIVATED)
  DISABLED --> LOCKED: ADMIN khóa tay (locked_until NULL)
  ACTIVE --> ACTIVE: status giống hiện tại (no-op)
  note right of ACTIVE: ADMIN ACTIVE cuối cùng không thể rời ACTIVE (409)
```

## Non-functional notes
- **Bảo mật:** quyền kiểm bằng claim `perms` (không tra DB mỗi request), nên đổi quyền chỉ có hiệu lực khi token cũ hết hạn (≤ 15 phút); tự cập nhật bị chặn; ADMIN cuối được bảo vệ bằng khóa advisory; không bao giờ trả `passwordHash`, bộ đếm, `locked_until`, `deleted_at`, `version`, token hay phiên.
- **Dữ liệu cá nhân:** email chỉ nằm ở audit (`user_security_events.metadata`), **không** ở log ứng dụng; log chỉ có `userId`, id đích, tên trường đã đổi và trạng thái.
- **Đồng thời:** khóa dòng đích (`FOR UPDATE`) rồi khóa advisory; unique index `LOWER(username)`/`LOWER(email)` (V4) là chốt cuối cho hai request đua nhau.
- **Giới hạn đã biết:** chưa có giới hạn tần suất (`429`, ticket 0036): token ADMIN bị đánh cắp có thể khóa hàng loạt user.

## Assumptions & open questions
- Assumption: `username` theo đúng regex của design (4-50, `A-Za-z0-9_.`), **không** áp thêm quy tắc đăng ký (bắt đầu/kết thúc bằng chữ-số, danh sách tên dành riêng như `admin`). Hệ quả: ADMIN có thể đặt `_abc` hoặc `admin`. Chờ Owner xác nhận nếu muốn đồng nhất với đăng ký.
- Assumption: thứ tự lỗi theo ADR 0026 điểm 3 (body sai `400` đến trước `404` và `SELF_UPDATE_NOT_ALLOWED`).
- Open: `PATCH` chưa có `If-Match`/version nên hai ADMIN sửa cùng user theo kiểu "ghi cuối thắng" (mỗi trường chỉ đổi nếu khác hiện tại); chấp nhận ở MVP.

## Out of scope
`429` (ticket 0036); gán/gỡ role, xóa mềm user, reset mật khẩu; frontend; Redis; migration; che đường dẫn trong log truy cập.

## Related
- API design: [api-design-java-api.md](api-design-java-api.md) · Test cases: [test-cases.md](test-cases.md) · Ticket [0040](../../backlog/0040-identity-update-user-api.md) · [ADR 0026](../../decisions/0026-update-user-api-contract.md) · tiền nhiệm [0038](../backlog-0038-identity-list-users/) / [0039](../backlog-0039-identity-get-user-detail/use-case.md).
