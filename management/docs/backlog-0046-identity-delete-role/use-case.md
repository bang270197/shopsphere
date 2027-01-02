# Use cases — API xóa role `DELETE /api/v1/roles/{id}`

**Ticket:** [backlog/0046-identity-delete-role-api.md](../../backlog/0046-identity-delete-role-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2027-01-02

## Summary
ADMIN xóa mềm một vai trò tùy chỉnh (custom role) không còn người dùng nào giữ. Vai trò hệ thống (ADMIN, STAFF, CUSTOMER) không bao giờ xóa được. Xóa thành công đặt `deleted_at`/`updated_at`, tăng `version`, xóa mềm các liên kết quyền đang hiệu lực (`role_permissions`), giữ nguyên `user_roles` và bảng `permissions`, rồi ghi sự kiện bảo mật `ROLE_DELETED` trong cùng transaction. Mã role đã xóa không dùng lại được. Không có API khôi phục. Hợp đồng: [design-delete-role.md](../../decisions/design-delete-role.md) (v1.0 Approved) và [ADR 0032](../../decisions/0032-delete-role-api-contract.md) (thắng khi mâu thuẫn).

## Actors
- **ADMIN:** token có `role:manage` trong claim `perms`.
- **STAFF / CUSTOMER / token thiếu `role:manage` (kể cả chỉ có `role:read`):** bị từ chối 403.
- **Client chưa đăng nhập:** bị từ chối 401.
- **ADMIN thứ hai (đồng thời):** xóa hoặc sửa cùng role cùng lúc.
- **API gán role (chưa có):** sẽ phải dùng cùng khóa dòng role (xem UC-4).

## Use cases

### UC-1 — Xóa mềm custom role không còn người giữ
- **Actor:** ADMIN · **Preconditions:** access token Bearer hợp lệ có `role:manage`; `X-Client-Message-Id` hợp lệ; request **không có body** · **Trigger:** `DELETE /api/v1/roles/{id}`.
- **Main flow:** 1. Bộ lọc tương quan kiểm `X-Client-Message-Id`. 2. Bộ xác thực Bearer kiểm token. 3. `SecurityConfig` kiểm `role:manage`. 4. `RoleController.delete` kiểm `{id}` bằng `StrictUuid`, từ chối body có bất kỳ byte nào. 5. `RoleDeleteService.delete` gọi `RoleDeleteWriter.delete` (một transaction): đặt `lock_timeout` cục bộ, khóa dòng role (`SELECT ... FOR UPDATE`, `deleted_at IS NULL`), kiểm không phải system, kiểm không còn người giữ, xóa mềm role (tăng `version`), xóa mềm `role_permissions` đang hiệu lực, ghi `ROLE_DELETED`. 6. Trả `200`, `data` = `{id, deleted: true, deletedAt}`, `Cache-Control: no-store`.
- **Alternative / error flows:** xem lưu đồ. Thứ tự lỗi: 400 `CLIENT_MESSAGE_ID_INVALID` → 401 → 403 `FORBIDDEN` → 400 `INVALID_UUID` → 400 `INVALID_REQUEST` (có body) → 404 `ROLE_NOT_FOUND` → 403 `SYSTEM_ROLE_DELETION_NOT_ALLOWED` → 409 `ROLE_IN_USE` → xóa mềm; 409 `ROLE_DELETE_CONFLICT` khi lỗi đồng thời xác định được; DB tạm thời không khả dụng → 503; lỗi khác (UPDATE/audit) → rollback + 500.
- **Postconditions:** role có `deleted_at = updated_at = deletedAt` (mili giây), `version` + 1, mã giữ nguyên; mọi `role_permissions` đang hiệu lực có `deleted_at = deletedAt`; `user_roles`, `permissions` không đổi; đúng một dòng `ROLE_DELETED`. Lỗi thì không có gì thay đổi.
- **Business rules:** "đang dùng" = tồn tại `user_roles.deleted_at IS NULL` nối `users.deleted_at IS NULL` (mọi trạng thái ACTIVE/LOCKED/DISABLED đều chặn; user đã xóa mềm hay liên kết đã thu hồi không chặn); không tự thu hồi role khỏi user; role không có quyền nào vẫn xóa được; không khôi phục.

```mermaid
flowchart TD
  A[DELETE /api/v1/roles/id] --> B{X-Client-Message-Id hợp lệ?}
  B -- không --> E400[400 CLIENT_MESSAGE_ID_INVALID]
  B -- có --> C{Token hợp lệ?}
  C -- không --> E401[401]
  C -- có --> D{Có role:manage?}
  D -- không --> E403[403 FORBIDDEN]
  D -- có --> U{id đúng UUID?}
  U -- không --> EU[400 INVALID_UUID]
  U -- có --> F{Body rỗng?}
  F -- không --> G[400 INVALID_REQUEST]
  F -- có --> T[Mở transaction, đặt lock_timeout, SELECT FOR UPDATE role chưa xóa]
  T -- không có dòng --> M[404 ROLE_NOT_FOUND]
  T -- hết thời gian chờ khóa / deadlock --> CF[409 ROLE_DELETE_CONFLICT]
  T -- có dòng --> N{is_system?}
  N -- có --> O[403 SYSTEM_ROLE_DELETION_NOT_ALLOWED]
  N -- không --> P{Còn user sống giữ role?}
  P -- có --> Q[409 ROLE_IN_USE]
  P -- không --> R[UPDATE roles: deleted_at, updated_at, version+1]
  R --> S[UPDATE role_permissions active: deleted_at]
  S --> X[INSERT ROLE_DELETED]
  X -- thành công, commit --> V[200 + no-store]
  R -- lỗi --> RB[Rollback, 500]
  S -- lỗi --> RB
  X -- lỗi --> RB
```

### UC-2 — Xóa role đã xóa hoặc không tồn tại
- **Actor:** ADMIN · **Trigger:** `DELETE` với id không có hoặc đã xóa mềm.
- **Main flow:** không có dòng chưa xóa → `404 ROLE_NOT_FOUND` (cùng thông điệp cho hai trường hợp, không phân biệt được). Không audit, `version` không đổi.

### UC-3 — Hai ADMIN xóa cùng role, hoặc xóa đua với sửa
- **Hai DELETE:** bên lấy khóa trước xóa thành công; bên sau chờ khóa, thấy role đã xóa mềm → `404 ROLE_NOT_FOUND`, không audit trùng. Chờ khóa quá `lock_timeout` (3 giây) → `409 ROLE_DELETE_CONFLICT` (client thử lại).
- **DELETE đua PATCH (0045):** xóa mềm tăng `version` nên một PATCH đang chạy (đã đọc `version` cũ) thất bại `409 ROLE_UPDATE_CONFLICT`, hoặc `404` nếu đến sau; không bao giờ ghi lên dòng đã xóa. Kết quả cuối luôn là role đã xóa.

### UC-4 — Xóa đua với thao tác gán role (giao thức khóa chung)
- **Tình huống:** API gán role cho user chưa có. Giao thức đã chốt (ADR 0032 điểm 9): gán **phải** khóa cùng dòng role (`SELECT ... FOR UPDATE`), kiểm `deleted_at`/`is_assignable`, rồi mới tạo `user_roles`.
- **Hệ quả:** nếu gán xong trước, DELETE thấy người giữ và trả `409 ROLE_IN_USE`; nếu DELETE xong trước, gán thấy role đã xóa và từ chối. Không bao giờ có `user_roles` hiệu lực trỏ vào role đã xóa mềm. Ticket này chỉ làm nửa Delete và chứng minh bằng bản mô phỏng thao tác gán (kết nối riêng).

### UC-5 — Role đang được dùng, hoặc role hệ thống
- **Đang dùng:** `409 ROLE_IN_USE`, không thay đổi gì; Admin phải gỡ role khỏi từng user trước (chưa có API gán/thu hồi, nên tới khi có thì chỉ gỡ được qua DB).
- **Hệ thống:** `403 SYSTEM_ROLE_DELETION_NOT_ALLOWED` cho ADMIN, STAFF, CUSTOMER kể cả khi không ai giữ.

### UC-6 — Mã đã xóa không dùng lại
- Sau khi xóa, `POST /roles` cùng `code` (không phân biệt hoa/thường) → `409 ROLE_CODE_ALREADY_EXISTS` (chỉ mục `uq_roles_code` của V7 không lọc xóa mềm). Role đã xóa không còn trong `GET /roles`, `PATCH /roles/{id}` trả 404, không có API khôi phục.

## Lifecycle
```mermaid
stateDiagram-v2
  [*] --> Active: tạo (POST /roles) / seed
  Active --> Active: sửa (PATCH, version + 1)
  Active --> Deleted: DELETE /roles/id (chỉ custom, không còn người giữ; version + 1)
  Deleted --> [*]: một chiều (không Restore trong MVP, mã không dùng lại)
```

## Non-functional notes
- Quyền đọc từ claim `perms` (không tra DB mỗi request); quyền và body được kiểm trước khi truy vấn role đích (không dò được sự tồn tại của role).
- Khóa dòng `PESSIMISTIC_WRITE` kèm `lock_timeout` hữu hạn; `ROLE_DELETE_CONFLICT` chỉ cho lỗi đồng thời xác định được, lỗi DB khác vẫn là 500/503.
- Log không chứa token, SQL, mã hay tên role; audit không chứa token/secret.
- Chưa giới hạn tần suất (429 hoãn sang ticket 0036).

## Assumptions & open questions
- Assumption: chỉ kiểm permission `role:manage`, không kiểm thêm role ADMIN (như ADR 0027-0032).
- Assumption: body có bất kỳ byte nào (kể cả `{}`) là `INVALID_REQUEST`; `Content-Length: 0` và không body hợp lệ.
- Open (cho PM/Owner): thông điệp của `INVALID_REQUEST` (mã dùng chung từ 0040) nhắc "ít nhất một trường cần cập nhật", không hợp với DELETE có body; không đổi ở ticket này vì là hợp đồng chung.
- Open (cho PM/Owner): trước khi có API gán/thu hồi role, role đã gán chỉ gỡ được qua DB (ADR 0032 hệ quả).

## Out of scope
429 (0036); API gán/thu hồi role cho user và permission của role (và kiểm `isAssignable`/khóa ở đó); chi tiết role `GET /roles/{id}`; khôi phục role; frontend; sửa V1-V8; đổi seed.

## Related
- [api-design-java-api.md](api-design-java-api.md) · [test-cases.md](test-cases.md) · [ADR 0032](../../decisions/0032-delete-role-api-contract.md) · [design-delete-role.md](../../decisions/design-delete-role.md)
