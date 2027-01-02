# Use cases — API sửa role `PATCH /api/v1/roles/{id}`

**Ticket:** [backlog/0045-identity-update-role-api.md](../../backlog/0045-identity-update-role-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-31

## Summary
ADMIN sửa `name`, `description` và cờ `isAssignable` của một vai trò tùy chỉnh (custom role). Vai trò hệ thống (ADMIN, STAFF, CUSTOMER) và `code` bất biến; quyền của role không đổi qua API này. Backend chuẩn hóa dữ liệu, bỏ qua yêu cầu không làm thay đổi gì (no-op), dùng khóa lạc quan (`version`, migration V8) để hai lần sửa đồng thời không ghi đè nhau, và ghi sự kiện bảo mật `ROLE_UPDATED` trong cùng transaction. Hợp đồng: [design-update-role.md](../../decisions/design-update-role.md) và [ADR 0031](../../decisions/0031-update-role-api-contract.md) (thắng khi mâu thuẫn).

## Actors
- **ADMIN:** token có `role:manage` trong claim `perms`.
- **STAFF / CUSTOMER / token thiếu `role:manage` (kể cả chỉ có `role:read`):** bị từ chối 403.
- **Client chưa đăng nhập:** bị từ chối 401.
- **ADMIN thứ hai (đồng thời):** sửa cùng role cùng lúc, chỉ một bên thắng.

## Use cases

### UC-1 — Sửa tên, mô tả, cờ gán được của custom role
- **Actor:** ADMIN · **Preconditions:** access token Bearer hợp lệ có `role:manage`; `X-Client-Message-Id` hợp lệ; `Content-Type: application/json` · **Trigger:** `PATCH /api/v1/roles/{id}` với một hoặc nhiều trong `name`, `description`, `isAssignable`.
- **Main flow:** 1. Bộ lọc tương quan kiểm `X-Client-Message-Id`. 2. Bộ xác thực Bearer kiểm token. 3. `SecurityConfig` kiểm `role:manage`. 4. `RoleController.update` kiểm `{id}` bằng `StrictUuid`, đọc body thô bằng `UpdateRoleRequest.parse`. 5. `RoleUpdateService.requireUpdatable` kiểm role tồn tại và không phải role hệ thống. 6. `RoleUpdateWriter.update` trong một transaction: tải role (`@SQLRestriction`), kiểm lại system, so sánh từng trường, cập nhật kèm `@Version`, ghi audit `ROLE_UPDATED`. 7. Trả `200`, `data` = `RoleResponse`, `Cache-Control: no-store`.
- **Alternative / error flows:** xem lưu đồ bên dưới. Thứ tự lỗi: 400 `CLIENT_MESSAGE_ID_INVALID` → 401 → 403 `FORBIDDEN` → 400 `INVALID_UUID` → body (`INVALID_REQUEST` / `UNSUPPORTED_FIELD` / `VALIDATION_ERROR`) → 404 `ROLE_NOT_FOUND` → 403 `SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED` → transaction (409 `ROLE_UPDATE_CONFLICT`); `Content-Type` không phải JSON → 415; DB tạm thời không khả dụng → 503, lỗi khác → 500 (rollback).
- **Postconditions:** các trường được gửi và thực sự đổi đã cập nhật, `updated_at` mới, `version` + 1, đúng một dòng `ROLE_UPDATED`; hoặc không có gì thay đổi nếu lỗi/no-op.
- **Business rules:** `name` trim, 1-100 ký tự, không `null`/rỗng, giữ hoa/thường và khoảng trắng giữa; `description` trim, `null`/rỗng/toàn khoảng trắng → `null` (xóa mô tả), ≤ 255; `isAssignable` chỉ boolean thật; NUL/C0 (trừ tab, LF, CR)/DEL bị chặn ở `name` và `description`; trường lạ (`code`, `id`, `isSystem`, `permissions`, mốc thời gian...) → `UNSUPPORTED_FIELD` đến trước kiểm giá trị; body `{}` → `INVALID_REQUEST`.

```mermaid
flowchart TD
  A[PATCH /api/v1/roles/id] --> B{X-Client-Message-Id hợp lệ?}
  B -- không --> E400[400 CLIENT_MESSAGE_ID_INVALID]
  B -- có --> C{Token hợp lệ?}
  C -- không --> E401[401]
  C -- có --> D{Có role:manage?}
  D -- không --> E403[403 FORBIDDEN]
  D -- có --> U{id đúng UUID?}
  U -- không --> EU[400 INVALID_UUID]
  U -- có --> F{Body là object khác rỗng?}
  F -- không --> G[400 INVALID_REQUEST]
  F -- có --> H{Có trường lạ?}
  H -- có --> I[400 UNSUPPORTED_FIELD]
  H -- không --> J{Giá trị hợp lệ sau chuẩn hóa?}
  J -- không --> K[400 VALIDATION_ERROR]
  J -- có --> L{Role tồn tại, chưa xóa mềm?}
  L -- không --> M[404 ROLE_NOT_FOUND]
  L -- có --> N{Role hệ thống?}
  N -- có --> O[403 SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED]
  N -- không --> P{Có trường nào khác dữ liệu hiện tại?}
  P -- không --> Q[200 role hiện tại, không UPDATE, không audit]
  P -- có --> R[UPDATE kèm version + audit ROLE_UPDATED, một transaction]
  R -- request khác đã sửa trước --> S[409 ROLE_UPDATE_CONFLICT]
  R -- lỗi UPDATE hoặc audit --> T[Rollback, 500]
  R -- thành công --> V[200 + no-store]
```

### UC-2 — Gửi lại đúng giá trị hiện tại (no-op)
- **Actor:** ADMIN · **Trigger:** `PATCH` mà mọi trường sau chuẩn hóa trùng dữ liệu hiện tại.
- **Main flow:** role không phải system → so sánh không thấy khác biệt → trả `200` với role hiện tại. Không UPDATE, `updated_at` và `version` nguyên, không audit. Role hệ thống vẫn bị 403 (kiểm system trước).

### UC-3 — Hai ADMIN sửa cùng role đồng thời
- **Actor:** hai ADMIN · **Trigger:** hai `PATCH` cùng role cùng lúc (kể cả khác trường).
- **Main flow:** hai transaction cùng đọc một `version`; bên ghi trước thành công (`version` + 1); bên ghi sau thấy `UPDATE ... WHERE version = ?` không khớp dòng nào → `409 ROLE_UPDATE_CONFLICT` (không 500, không ghi đè). Bên thua rollback, không để lại audit. Bên thua gọi lại sẽ đọc `version` mới.
- **Postconditions:** số audit bằng số `200` có thay đổi; không mất cập nhật.

### UC-4 — Đổi `isAssignable`
- Chỉ đổi cờ. `true → false`: không thu hồi role khỏi user đang giữ; `false → true`: không tự gán cho ai. Việc API gán role kiểm cờ thuộc ticket sau.

## Lifecycle
Role tùy chỉnh: `deleted_at = NULL`; mỗi lần sửa thật `version` tăng 1 và `updated_at` đổi; `code`, `is_system`, `created_at` không bao giờ đổi qua API này. Xóa mềm role thuộc ticket sau (khi đó xóa mềm phải tăng `version` để request sửa đang chạy nhận 409).

## Non-functional notes
- Quyền đọc từ claim `perms` (không tra DB mỗi request); quyền được kiểm trước khi truy vấn role đích (không dò được sự tồn tại của role).
- Log không chứa token, SQL, giá trị `name`/`description`; audit không chứa token/secret.
- Chưa giới hạn tần suất (429 hoãn sang ticket 0036).

## Assumptions & open questions
- Assumption: chỉ kiểm permission `role:manage`, không kiểm thêm role ADMIN (như ADR 0027-0031).
- Assumption: phạm vi khóa lạc quan là hai transaction chồng nhau, không phải ghi từ trạng thái cũ do client giữ lâu (`If-Match`/version trong request để sau, ADR 0031 điểm 8).
- Open (cho PM): thông điệp của `INVALID_REQUEST` (mã dùng chung từ 0040) còn nhắc "ít nhất một trường cần cập nhật"; không đổi ở ticket này vì là hợp đồng chung.

## Out of scope
429 (0036); xóa role, chi tiết role (`GET /roles/{id}`), gán/thu hồi permission, gán role cho user (và kiểm `isAssignable` ở đó), `If-Match`/version trong request, frontend, sửa V1-V7, đổi seed.

## Related
- [api-design-java-api.md](api-design-java-api.md) · [test-cases.md](test-cases.md) · [ADR 0031](../../decisions/0031-update-role-api-contract.md) · [design-update-role.md](../../decisions/design-update-role.md)
