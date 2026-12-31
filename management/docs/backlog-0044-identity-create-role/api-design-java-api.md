# API design — API tạo role `POST /api/v1/roles` (java-api)

**Ticket:** [backlog/0044-identity-create-role-api.md](../../backlog/0044-identity-create-role-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-31
**Compatibility:** new (migration V7 đổi chỉ mục duy nhất của `roles.code`; thêm mã lỗi `ROLE_CODE_ALREADY_EXISTS`; `/api/v1/roles` nay có `Allow: GET, POST`, đổi so với 0043 là `Allow: GET` — không phải BREAKING vì `POST` trước đó luôn bị 405)

## Overview
Tạo custom role cho ADMIN (UC-1, UC-2). Hợp đồng gốc [design-create-role.md](../../decisions/design-create-role.md); điểm chốt [ADR 0030](../../decisions/0030-create-role-api-contract.md) thắng khi mâu thuẫn.

## Endpoints / operations

### `POST /api/v1/roles`
- **Purpose:** tạo role tùy chỉnh chưa có permission.
- **Auth / permissions:** `Authorization: Bearer <access token>`, claim `perms` chứa `role:manage` (kiểm ở `SecurityConfig` và `@PreAuthorize("hasAuthority('role:manage')")` ở `RoleCreateService`). Không kiểm thêm role ADMIN. `GET /roles` vẫn cần `role:read`.
- **Request:** headers `X-Client-Message-Id` (bắt buộc), `Content-Type: application/json`. Body:
```json
{ "code": "ORDER_MANAGER", "name": "Order Manager", "description": "Manage customer orders" }
```
| Trường | Kiểu | Bắt buộc | Chuẩn hóa / kiểm |
|---|---|---|---|
| `code` | string | có | trim, kiểm `^[A-Za-z0-9_]{4,50}$` trên giá trị gốc, rồi UPPERCASE (`Locale.ROOT`) |
| `name` | string | có | trim, 1-100 ký tự (giữ hoa/thường); không chứa ký tự điều khiển |
| `description` | string \| null | không | trim; rỗng/khoảng trắng → `null`; ≤ 255 ký tự; không chứa ký tự điều khiển |

Trường khác (`id`, `isSystem`, `isAssignable`, `permissions`, `createdAt`, `updatedAt`, `deletedAt`, ...) → `400 UNSUPPORTED_FIELD`, không im lặng bỏ qua. `name`/`description` chứa NUL (U+0000), ký tự điều khiển C0 (U+0000-U+001F, trừ tab, xuống dòng, CR) hoặc DEL (U+007F) → `400 VALIDATION_ERROR` (Postgres từ chối NUL nên trước đây sẽ là 500; QA-03). Kiểu sai (số, mảng, object, boolean) → `400 VALIDATION_ERROR`, không ép kiểu.
- **Response `201`:** `Location: /api/v1/roles/{id}`, `Cache-Control: no-store`.
```json
{
  "success": true,
  "data": {
    "id": "770e8400-e29b-41d4-a716-446655440000", "code": "ORDER_MANAGER", "name": "Order Manager",
    "description": "Manage customer orders", "isSystem": false, "isAssignable": true,
    "createdAt": "2026-12-31T01:30:00Z", "updatedAt": "2026-12-31T01:30:00Z"
  },
  "timestamp": "2026-12-31T01:30:00.123Z"
}
```
`data` là `RoleResponse` dùng chung với `GET /roles` (8 trường); `createdAt = updatedAt`; `description` là `null` tường minh khi không có. Không có `permissions`, `deletedAt`, audit. `Location` chỉ là URI định danh (chưa có `GET /roles/{id}`).
- **Thứ tự kiểm:** `400 CLIENT_MESSAGE_ID_INVALID` → 401 → 403 `FORBIDDEN` → body (`INVALID_REQUEST`, `UNSUPPORTED_FIELD`, `VALIDATION_ERROR`) → chuẩn hóa → transaction (`409`, ghi, audit).
- **Lỗi:**

| Status | Code | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai `X-Client-Message-Id` (đến trước 401) |
| 400 | `INVALID_REQUEST` | không body, JSON hỏng, dữ liệu thừa, khóa trùng, không phải object |
| 400 | `UNSUPPORTED_FIELD` | có trường ngoài `code`, `name`, `description` (`details`: tên trường) |
| 400 | `VALIDATION_ERROR` | `{}`, thiếu/`null`/sai kiểu/sai định dạng/quá dài (`details`: trường → thông điệp, không echo giá trị) |
| 401 | `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE` | token |
| 403 | `FORBIDDEN` | thiếu `role:manage` (STAFF, CUSTOMER, chỉ `role:read`) |
| 405 | `METHOD_NOT_ALLOWED` | PUT/PATCH/DELETE `/roles` (sau 401, 403), `Allow: GET, POST` |
| 409 | `ROLE_CODE_ALREADY_EXISTS` (mới) | trùng role hiện có, đã xóa mềm, hay hệ thống (không phân biệt hoa/thường); thông điệp không echo `code` |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type` không phải JSON |
| 500 / 503 | `INTERNAL_SERVER_ERROR` / `SERVICE_UNAVAILABLE` | lỗi hệ thống; DB tạm thời không khả dụng khi kiểm trùng/mở transaction → 503 (lỗi giữa transaction → 500, rollback) |

429 `TOO_MANY_REQUESTS` đã khai báo trong hợp đồng nhưng **chưa áp dụng** (hoãn sang 0036).
- **Idempotency / side effects:** không idempotent (lần hai cùng `code` → 409). Ghi một role + một audit `ROLE_CREATED` trong một transaction.

## Sequence diagram
```mermaid
sequenceDiagram
  actor A as ADMIN
  participant F as Filters + SecurityConfig
  participant C as RoleController
  participant S as RoleCreateService
  participant W as RoleCreateWriter (@Transactional)
  participant D as Postgres
  A->>F: POST /api/v1/roles (Bearer, X-Client-Message-Id)
  F-->>A: 400 / 401 / 403 nếu header, token hoặc role:manage sai
  F->>C: đã xác thực
  C->>C: CreateRoleRequest.parse(body) (400 nếu sai)
  C->>S: create(actorId, request, client)
  S->>W: create(...)
  W->>D: select exists(upper(code) = upper(?)) kể cả xóa mềm
  alt đã tồn tại
    W-->>A: 409 ROLE_CODE_ALREADY_EXISTS
  else chưa
    W->>D: insert roles (saveAndFlush)
    alt vi phạm uq_roles_code (đua ghi)
      D-->>W: unique violation
      W-->>A: 409 ROLE_CODE_ALREADY_EXISTS (rollback)
    else thành công
      W->>D: insert user_security_events ROLE_CREATED
      W-->>S: Role
      S-->>A: 201 RoleResponse + Location + no-store
    end
  end
  Note over S,A: DB tạm thời lỗi ngoài transaction: 503; lỗi insert role/audit: rollback, 500
```

## Data model
- Bảng `identity.roles` (không đổi cột). **Migration `V7__identity_role_code_unique.sql`:** tạo `uq_roles_code ON identity.roles (upper(code))` **không** `WHERE`, rồi xóa `ux_roles_code` của V2 (`(code) WHERE deleted_at IS NULL`). Trước đó có khối `DO` kiểm hai code chỉ khác hoa/thường (kể cả đã xóa mềm): có thì `RAISE EXCEPTION` (migration thất bại rõ ràng, không sửa dữ liệu). `IF NOT EXISTS`/`IF EXISTS` nên chạy lại an toàn; V1-V6 không đổi.
- Insert: `id` Hibernate sinh (UUID), `is_system=false`, `is_assignable=true`, `deleted_at=NULL`, `created_at = updated_at`. Không có `role_permissions`.
- Audit `user_security_events`: `event_type=ROLE_CREATED`, `result=SUCCESS`, `user_id` NULL, `actor_user_id` = `sub`, `description` "Quản trị viên tạo vai trò", `metadata` `{roleId, roleCode, roleName, isSystem:false, clientMessageId}`.
- `RoleRepository.existsByCodeIgnoreCaseIncludingDeleted` là truy vấn **native** (`@SQLRestriction("deleted_at IS NULL")` của `Role` sẽ giấu dòng xóa mềm khỏi JPQL).

```mermaid
erDiagram
  roles ||--o{ role_permissions : "chưa có dòng nào khi tạo"
  roles { uuid id PK "uq_roles_code: UPPER(code), không lọc xóa mềm" }
  user_security_events { uuid actor_user_id "ROLE_CREATED, user_id NULL" }
```

## Error model
Envelope chung `{success:false, error:{code, message, details?}, timestamp}`, `Cache-Control: no-store`; thông điệp không chứa giá trị người dùng, SQL hay stack trace.

## Third-party integrations
N/A.

## Traceability — use case → operation → test
| Use case | Operation | Test | Result |
|---|---|---|---|
| UC-1 (XC-01, 13, 14, 26) | `POST /roles` thành công, chuẩn hóa | `RoleCreateApiIntegrationTest.adminCreatesRole`, `normalizesBeforeSaving`, `optionalAndBoundaryValues`; `RoleCreateSecurityTest.roleManageReturns201WithLocation` | pass |
| UC-1 (XC-02..06, 27) | 401/403/400 header | `RoleCreateApiIntegrationTest.tokenProblemsAre401`, `withoutRoleManageIs403`, `clientMessageIdIsCheckedFirst`; `RoleCreateSecurityTest.*` | pass |
| UC-1 (XC-07..12, 18, 19, 34) | kiểm body | `CreateRoleRequestTest.*`; `RoleCreateApiIntegrationTest.unreadableBodyIsInvalidRequest`, `missingRequiredFieldsAreValidationErrors`, `invalidCodesAreValidationErrors`, `nameAndDescriptionLimits`, `wrongTypesAreValidationErrors`, `unsupportedFieldsAreRejected` | pass |
| UC-1 (XC-15..17) | 409 | `duplicateCodeIs409`, `softDeletedCodeIsNotReusable`, `systemRoleCodesAreRejected`; `RoleCreateErrorCodeTest` | pass |
| UC-2 (XC-20) | đua ghi | `concurrentSameCodeCreatesExactlyOne` (6 vòng, 2-16 luồng), `concurrentCaseVariantsCreateExactlyOne`; `RoleCreateWriterTest.translatesUniqueViolation` | pass |
| UC-1 (XC-21, 25) | audit, không permission | `writesOneAuditEvent`, `newRoleHasNoPermissionsAndIsListed` | pass |
| UC-1 (XC-22) | rollback | `auditInsertFailureRollsBackRole`, `roleInsertFailureWritesNothing` (trigger Postgres) | pass |
| XC-24, 28, 30, 35 | 503, không chạm bảng khi bị chặn, 415, log sạch | `databaseFailureIs503WithoutLeaks`, `rolesAreTouchedOnlyAfterAuthorizationAndValidBody`, `nonJsonContentTypeIsRejected`, `logsAreClean`; `RoleCreateServiceTest` | pass |
| XC-29, 33 | 405 `Allow: GET, POST`, hồi quy 0043 | `otherMethodsAre405AfterAuth`, `getAndDeeperPathsKeepTheirRules`; `RoleListSecurityTest`, `RoleListApiIntegrationTest` (cập nhật) | pass |
| XC-31, 32 | migration V7 | `RoleCodeUniqueMigrationTest` (4 ca), `IdentitySchemaTest` | pass |
| XC-36 | ký tự điều khiển/NUL | `CreateRoleRequestTest.controlCharactersInNameOrDescriptionAreValidationErrors` (7), `tabAndNewlinesAreAllowedInside`; `RoleCreateApiIntegrationTest.nulCharacterIsValidationErrorNotServerError` | pass |
| XC-23 | rate limit | hoãn (0036) | N/A |

## Compatibility & migration
- V7 thay `ux_roles_code` bằng `uq_roles_code`; rollback thủ công: xóa `uq_roles_code`, tạo lại `ux_roles_code ON roles(code) WHERE deleted_at IS NULL`. Không có quyền mới (ADMIN đã có `role:manage` từ V2).
- Test cũ của 0043 cập nhật: `Allow` là tập `{GET, POST}`, `POST` không còn nằm trong vòng lặp 405.

## Assumptions & open questions
- `INVALID_REQUEST` dùng lại mã của 0040; thông điệp còn nhắc "một trường cần cập nhật" (xem use-case); chưa đổi vì là hợp đồng chung — PM quyết.
- Test `UNSUPPORTED_TOKEN_TYPE` cho API này chỉ xác nhận mã khai báo (401); hành vi sai-loại-token do bộ lọc chung đã được test ở các ticket trước.

## Verification
Xem mục Outcome của ticket 0044 (số test, `curl` thật trên Postgres 16).
