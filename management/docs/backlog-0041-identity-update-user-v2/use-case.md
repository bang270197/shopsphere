# Use cases — Identity: cập nhật `PATCH /api/v1/users/{id}` v2.0

**Ticket:** [backlog/0041-identity-update-user-api-v2.md](../../backlog/0041-identity-update-user-api-v2.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-29
**Thay một phần:** [use-case.md của 0040](../backlog-0040-identity-update-user/use-case.md) (bản lịch sử v1.0, giữ nguyên). Hợp đồng: [design v2.0](../../decisions/design-update-user.md) và [ADR 0027](../../decisions/0027-update-user-api-v2-contract.md) (thắng khi mâu thuẫn), phần còn lại giữ [ADR 0026](../../decisions/0026-update-user-api-contract.md).

## Summary
ADMIN (người có quyền `user:update`) sửa `username`, `email`, `status` của một tài khoản **khác**. So với v1.0 có ba thay đổi: (1) response gọn `{id, username, email, status, updatedAt, revokedSessions}`; (2) body `{}` hoặc không có body là `400 INVALID_REQUEST` (không còn `EMPTY_UPDATE_REQUEST`); (3) thứ tự kiểm tra mới: 401 → 403 `FORBIDDEN` → `INVALID_UUID` → `404` → `SELF_UPDATE_NOT_ALLOWED` → validate body → transaction. Mọi điểm khác (khóa/mở khóa kèm thu hồi refresh token, bảo vệ ADMIN cuối, chống trùng, sự kiện bảo mật, no-op) giữ như v1.0.

## Actors
- **ADMIN / người có `user:update`:** người gọi (danh tính từ `sub`). Chỉ kiểm permission, không kiểm thêm role ADMIN (ADR 0027 điểm 4).
- **Người dùng bị tác động:** tài khoản đích; mất refresh token khi bị khóa/vô hiệu hóa.
- **Người không có quyền / chưa đăng nhập:** bị từ chối.
- **Hệ thống đăng nhập:** đọc `status`, `locked_until`, bộ đếm sai mà API đặt lại.

## Use cases

### UC-1 — Đổi email hoặc username
- **Actor:** ADMIN · **Preconditions:** token hợp lệ có `user:update`; đích tồn tại, chưa xóa mềm, khác người gọi · **Trigger:** `PATCH` với `email` và/hoặc `username`.
- **Main flow:** 1. Kiểm header, token, `user:update`. 2. `id` đúng UUID chặt. 3. Tra user đích (còn tồn tại) rồi kiểm không phải chính mình. 4. Đọc và validate toàn bộ body (cắt khoảng trắng). 5. Transaction: khóa dòng đích, kiểm trùng, lưu, ghi `USERNAME_CHANGED`/`EMAIL_CHANGED`. 6. `200` với `data{id, username, email, status, updatedAt, revokedSessions=0}`, `Cache-Control: no-store`.
- **Alternative / error flows:** trùng → `409`; hai request đua cùng tên → một `200`, một `409`; body sai → `400` (atomic: một trường sai thì không áp dụng trường nào).
- **Postconditions:** `updatedAt` tăng; mỗi thay đổi thật một sự kiện; token còn nguyên (`revokedSessions = 0`).

### UC-2 — Khóa hoặc vô hiệu hóa
- **Actor:** ADMIN · **Trigger:** `{"status":"LOCKED"}` hoặc `{"status":"DISABLED"}`.
- **Main flow:** như UC-1 đến kiểm trùng; đích là ADMIN ACTIVE → UC-4; đặt trạng thái (`User.lock()` khóa tay `locked_until = NULL`, hoặc `User.disable()`); thu hồi mọi refresh token chưa thu hồi và chưa hết hạn bằng một câu `UPDATE ... RETURNING`; ghi `ACCOUNT_LOCKED`/`ACCOUNT_DISABLED`; trả `200` với **`revokedSessions` = số token vừa chuyển trạng thái trong chính request** (3 khi user có 3 token; 0 khi không còn token).
- **Alternative flows:** `status` đã giống hiện tại là no-op (`revokedSessions = 0`, không thu hồi lại); hai request song song cùng khóa một user: dòng user bị khóa nên request đến sau thấy đã `LOCKED` (no-op): một bên `3`, bên kia `0`, tổng đúng 3, không đếm hai lần; ghi sự kiện/thu hồi lỗi → rollback toàn bộ.
- **Postconditions:** user không đăng nhập được; refresh token không dùng lại được; access token đã cấp còn sống tới khi hết hạn (≤ 15 phút).

### UC-3 — Mở khóa / kích hoạt lại
- **Trigger:** `{"status":"ACTIVE"}` cho user `LOCKED`/`DISABLED`. `User.activate()` reset bộ đếm và `locked_until`; ghi `ACCOUNT_ACTIVATED`; không thu hồi token; `200` với `revokedSessions = 0`.

### UC-4 — Bảo vệ ADMIN cuối cùng
- Khóa/vô hiệu hóa ADMIN đang ACTIVE: sau khi khóa dòng đích, lấy khóa advisory dùng chung, đếm ADMIN ACTIVE **khác**; bằng 0 → `409 LAST_ACTIVE_ADMIN_PROTECTED` (không đổi gì, không thu hồi token, response lỗi không có `revokedSessions`). Hai ADMIN khóa nhau: đúng một bên `200`, bên kia `409`. Chỉ đổi email/username của ADMIN cuối vẫn `200`.

### UC-5 — Tự cập nhật bị chặn
- `{id}` trùng `sub` → `403 SELF_UPDATE_NOT_ALLOWED` **với mọi body, kể cả body sai hoặc không có body** (self đến trước validate body, ADR 0027 điểm 3). Nếu user đích của chính mình không còn (xóa mềm) thì `404` đến trước.

### UC-6 — Yêu cầu bị từ chối
- Thứ tự: thiếu/sai `X-Client-Message-Id` → `400 CLIENT_MESSAGE_ID_INVALID` (trước 401) → token thiếu/rác/hết hạn/sai loại → `401` → thiếu `user:update` → `403 FORBIDDEN` (trước mọi thứ còn lại, kể cả id sai) → `id` sai UUID → `400 INVALID_UUID` → user không có/đã xóa mềm → `404 USER_NOT_FOUND` → chính mình → `403 SELF_UPDATE_NOT_ALLOWED` → body: `{}`, không body, JSON hỏng, mảng → `400 INVALID_REQUEST`; trường lạ → `400 UNSUPPORTED_FIELD`; giá trị sai/`null`/rỗng/status ngoài danh sách → `400 VALIDATION_ERROR`. `Content-Type` khác JSON → `415`.
- **Hệ quả có chủ đích:** body sai gửi tới chính mình ra `403`, tới user không tồn tại ra `404`, chỉ tới user hợp lệ khác mình mới ra `400`. Người có `user:update` dò được user có tồn tại hay không (chấp nhận, họ vốn xem được danh sách/chi tiết).

### UC-7 — Hạ tầng lỗi
- DB tạm thời không dùng được → `503` (ở cả bước tra user đích lẫn bước ghi); lỗi khác → `500`; không lộ SQL/stack trace; mọi ghi đã rollback.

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
  U -- có --> F{User có và chưa xóa mềm?}
  F -- không --> E4[404 USER_NOT_FOUND]
  F -- có --> S{id = sub?}
  S -- có --> E5[403 SELF_UPDATE_NOT_ALLOWED]
  S -- không --> B{Body hợp lệ?}
  B -- "rỗng, không body, hỏng, mảng" --> E6[400 INVALID_REQUEST]
  B -- trường lạ --> E7[400 UNSUPPORTED_FIELD]
  B -- giá trị sai --> E8[400 VALIDATION_ERROR]
  B -- ok --> L[Transaction: khóa dòng user FOR UPDATE]
  L --> F2{Còn tồn tại sau khi khóa?}
  F2 -- không --> E4
  F2 -- có --> N{Có thay đổi thật?}
  N -- không --> OK0[200 giữ updatedAt, revokedSessions 0]
  N -- có --> D{Trùng username/email?}
  D -- có --> E9[409 USERNAME/EMAIL_ALREADY_EXISTS]
  D -- không --> G{ADMIN ACTIVE bị khóa/vô hiệu hóa?}
  G -- có --> K[Khóa advisory + đếm ADMIN khác]
  K --> Z{Còn ADMIN khác?}
  Z -- không --> E10[409 LAST_ACTIVE_ADMIN_PROTECTED]
  Z -- có --> W
  G -- không --> W[Áp thay đổi + lưu + chốt unique index]
  W --> R{Khóa/vô hiệu hóa?}
  R -- có --> RV["Thu hồi refresh token, n = số dòng thu hồi"] --> EV
  R -- không --> EV[Ghi sự kiện bảo mật] --> OK["Commit, 200 data gọn kèm revokedSessions = n"]
```

## Lifecycle
Không đổi so với v1.0 (xem [use-case 0040](../backlog-0040-identity-update-user/use-case.md), state diagram `ACTIVE`/`LOCKED`/`DISABLED`). Thêm quan hệ với `revokedSessions`:
```mermaid
stateDiagram-v2
  [*] --> ACTIVE
  ACTIVE --> LOCKED: ADMIN khóa tay (revokedSessions = số token đang hiệu lực)
  ACTIVE --> DISABLED: ADMIN vô hiệu hóa (revokedSessions = số token đang hiệu lực)
  LOCKED --> DISABLED: ADMIN vô hiệu hóa (thường revokedSessions = 0, token đã bị thu hồi)
  LOCKED --> ACTIVE: ADMIN mở (revokedSessions = 0)
  DISABLED --> ACTIVE: ADMIN kích hoạt lại (revokedSessions = 0)
  DISABLED --> LOCKED: ADMIN khóa tay (revokedSessions = 0)
  ACTIVE --> ACTIVE: no-op (revokedSessions = 0)
```

## Non-functional notes
- **Bảo mật:** quyền kiểm bằng claim `perms`; tự cập nhật bị chặn; ADMIN cuối bảo vệ bằng khóa advisory; response không chứa `roles`, mốc tạo/đăng nhập/đổi mật khẩu, `passwordHash`, bộ đếm, `locked_until`, `deleted_at`, `version`, token.
- **Dữ liệu cá nhân:** email chỉ ở audit, không ở log ứng dụng.
- **Đồng thời:** khóa dòng đích rồi khóa advisory; unique index `LOWER(...)` là chốt cuối; `revokedSessions` đếm số dòng do `UPDATE ... RETURNING` của chính request, user bị khóa dòng nên không đếm hai lần.
- **Giới hạn:** chưa có `429` (ticket 0036); access token đã cấp vẫn sống tới khi hết hạn.

## Assumptions & open questions
- Assumption: bước tra user ở trước validate body là một lần đọc không khóa; user bị xóa mềm giữa hai bước vẫn ra `404` ở bước kiểm lại dưới khóa dòng.
- Assumption: thông điệp của `INVALID_REQUEST` được viết lại để bao cả "body rỗng" (mã không đổi); thông điệp không phải hợp đồng.
- Open (từ 0040, không đổi): đồng nhất quy tắc username với đăng ký (`decisions/CANDIDATES.md`).

## Out of scope
`429` (0036); gán/gỡ role, xóa mềm user; frontend; đồng nhất quy tắc username; migration.

## Related
- API design: [api-design-java-api.md](api-design-java-api.md) · Test cases: [test-cases.md](test-cases.md) · Ticket [0041](../../backlog/0041-identity-update-user-api-v2.md) · [ADR 0027](../../decisions/0027-update-user-api-v2-contract.md) · [ADR 0026](../../decisions/0026-update-user-api-contract.md) · bản v1.0: [0040](../backlog-0040-identity-update-user/use-case.md).
