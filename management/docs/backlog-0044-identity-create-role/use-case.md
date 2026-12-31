# Use cases — API tạo role `POST /api/v1/roles`

**Ticket:** [backlog/0044-identity-create-role-api.md](../../backlog/0044-identity-create-role-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-31

## Summary
ADMIN tạo vai trò tùy chỉnh (custom role) để sau này gán quyền cho role và gán role cho user. Role mới luôn là `is_system = false`, `is_assignable = true`, chưa có permission nào; backend sinh `id`, chuẩn hóa dữ liệu và ghi sự kiện bảo mật `ROLE_CREATED` trong cùng transaction. Hợp đồng: [design-create-role.md](../../decisions/design-create-role.md) và [ADR 0030](../../decisions/0030-create-role-api-contract.md) (thắng khi mâu thuẫn).

## Actors
- **ADMIN:** token có `role:manage` trong claim `perms` (đã có từ V2, role `ADMIN` được cấp).
- **STAFF / CUSTOMER / token thiếu `role:manage` (kể cả chỉ có `role:read`):** bị từ chối 403.
- **Client chưa đăng nhập:** bị từ chối 401.
- **ADMIN thứ hai (đồng thời):** tạo cùng `code` cùng lúc, chỉ một bên thắng.

## Use cases

### UC-1 — Tạo vai trò tùy chỉnh
- **Actor:** ADMIN · **Preconditions:** access token Bearer hợp lệ có `role:manage`; `X-Client-Message-Id` hợp lệ; `Content-Type: application/json` · **Trigger:** `POST /api/v1/roles` với `{code, name, description?}`.
- **Main flow:** 1. Bộ lọc tương quan kiểm `X-Client-Message-Id`. 2. Bộ xác thực Bearer kiểm token, đặt `perms` làm authority. 3. `SecurityConfig` kiểm `role:manage`. 4. `RoleController.create` đọc body thô, `CreateRoleRequest.parse` chuẩn hóa và kiểm. 5. `RoleCreateService` gọi `RoleCreateWriter` trong một transaction: kiểm `code` đã dùng (không phân biệt hoa/thường, kể cả đã xóa mềm), thêm role, ghi audit `ROLE_CREATED`. 6. Trả `201`, `data` = `RoleResponse`, `Location: /api/v1/roles/{id}`, `Cache-Control: no-store`.
- **Alternative / error flows:** header thiếu/sai → 400 `CLIENT_MESSAGE_ID_INVALID`; không token / token sai / hết hạn / sai loại → 401; thiếu `role:manage` → 403 `FORBIDDEN` (đến trước kiểm body); không body / JSON hỏng / không phải object → 400 `INVALID_REQUEST`; trường lạ → 400 `UNSUPPORTED_FIELD`; `{}`, thiếu/null/sai kiểu/sai định dạng/quá dài → 400 `VALIDATION_ERROR`; `code` đã dùng → 409 `ROLE_CODE_ALREADY_EXISTS`; `Content-Type` không phải JSON → 415; DB tạm thời không khả dụng → 503, lỗi khác → 500 (rollback).
- **Postconditions:** đúng một dòng `roles` mới và một dòng `user_security_events` `ROLE_CREATED`; không có `role_permissions`; hoặc không có gì nếu lỗi.
- **Business rules:** `code` trim + UPPERCASE, `^[A-Z0-9_]{4,50}$` (kiểm trên giá trị gốc trước khi UPPERCASE nên `ß`, `ı`... bị từ chối); `name` trim, 1-100; `description` trim, rỗng → `null`, ≤ 255; kiểu sai không bị ép; code của role đã xóa mềm và role hệ thống không dùng lại được; không có `isSystem`, `isAssignable`, `permissions`, `id`, `createdAt`... trong body.

```mermaid
flowchart TD
  A[POST /api/v1/roles] --> B{X-Client-Message-Id hợp lệ?}
  B -- không --> E400[400 CLIENT_MESSAGE_ID_INVALID]
  B -- có --> C{Token hợp lệ?}
  C -- không --> E401[401]
  C -- có --> D{Có role:manage?}
  D -- không --> E403[403 FORBIDDEN]
  D -- có --> F{Body đọc được là object?}
  F -- không --> G[400 INVALID_REQUEST]
  F -- có --> H{Có trường lạ?}
  H -- có --> I[400 UNSUPPORTED_FIELD]
  H -- không --> J{Giá trị hợp lệ sau chuẩn hóa?}
  J -- không --> K[400 VALIDATION_ERROR]
  J -- có --> L{code đã dùng - kể cả xóa mềm?}
  L -- có --> M[409 ROLE_CODE_ALREADY_EXISTS]
  L -- không --> N[Thêm role + audit ROLE_CREATED, một transaction]
  N -- vi phạm uq_roles_code do request đồng thời --> M
  N -- lỗi insert role hoặc audit --> R[Rollback, 500]
  N -- thành công --> S[201 + Location + no-store]
```

### UC-2 — Hai ADMIN tạo cùng một code đồng thời
- **Actor:** hai ADMIN · **Trigger:** hai `POST` cùng `code` (kể cả khác hoa/thường) cùng lúc.
- **Main flow:** cả hai qua bước kiểm trùng; chỉ một lần insert thành công; lần còn lại vi phạm `uq_roles_code` và được đổi thành `409 ROLE_CODE_ALREADY_EXISTS` (không 500); transaction thất bại không để lại role hay audit.
- **Postconditions:** đúng một role, đúng một audit.

## Lifecycle
Role vừa tạo: `is_system = false`, `is_assignable = true`, `deleted_at = NULL`, chưa có quyền. Việc gán quyền, sửa, xóa mềm thuộc các ticket sau; sau khi xóa mềm `code` vẫn bị giữ (không bao giờ dùng lại).

## Non-functional notes
- Quyền đọc từ claim `perms` (không tra DB mỗi request); đổi quyền ADMIN chỉ có hiệu lực khi token hết hạn (tối đa 15 phút).
- Log không chứa token, SQL, giá trị `code`/`name` của lượt lỗi; audit không chứa token/secret.
- Chưa giới hạn tần suất (429 hoãn sang ticket 0036).

## Assumptions & open questions
- Assumption: chỉ kiểm permission `role:manage`, không kiểm thêm role ADMIN (như ADR 0027-0029).
- Assumption: `Location` chỉ là URI định danh; `GET /roles/{id}` chưa có (đường con vẫn bị chặn).
- Open (cho PM): thông điệp của `INVALID_REQUEST` (mã dùng chung từ 0040) còn nhắc "ít nhất một trường cần cập nhật"; không đổi ở ticket này vì là hợp đồng chung.

## Out of scope
429 (0036); sửa/xóa role, chi tiết role, gán/thu hồi permission, gán role cho user, frontend, sửa V1-V6, đổi seed `ADMIN.is_assignable`.

## Related
- [api-design-java-api.md](api-design-java-api.md) · [test-cases.md](test-cases.md) · [ADR 0030](../../decisions/0030-create-role-api-contract.md) · [design-create-role.md](../../decisions/design-create-role.md)
