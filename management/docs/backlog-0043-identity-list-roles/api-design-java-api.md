# API design — API danh sách role `GET /api/v1/roles` (java-api)

**Ticket:** [backlog/0043-identity-list-roles-api.md](../../backlog/0043-identity-list-roles-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-30
**Compatibility:** new (thêm quyền `role:read` bằng migration V6; không đổi hợp đồng API hiện có)

## Overview
Trả toàn bộ role chưa xóa mềm cho ADMIN (UC-1). Hợp đồng gốc [design-list-role.md](../../decisions/design-list-role.md); điểm chốt [ADR 0029](../../decisions/0029-list-roles-api-contract.md) thắng khi mâu thuẫn.

## Endpoints / operations

### `GET /api/v1/roles`
- **Purpose:** liệt kê role (system và custom).
- **Auth / permissions:** `Authorization: Bearer <access token>`, claim `perms` chứa `role:read` (kiểm ở `SecurityConfig` và `@PreAuthorize("hasAuthority('role:read')")` ở `RoleListService`). Không kiểm thêm role ADMIN. `role:read` độc lập với `role:manage`.
- **Request:** header `X-Client-Message-Id` bắt buộc (`<prefix>-<yyyyMMddHHmmssSSS>`); không body; query string bị bỏ qua (không 400, không echo).
- **Response `200`:** `Cache-Control: no-store`.
```json
{
  "success": true,
  "data": [
    {"id": "550e8400-e29b-41d4-a716-446655440000", "code": "ADMIN", "name": "Quản trị viên",
     "description": "Quản trị viên, đặc quyền cao nhất", "isSystem": true, "isAssignable": true,
     "createdAt": "2026-12-20T08:30:00Z", "updatedAt": "2026-12-20T08:30:00Z"}
  ],
  "timestamp": "2026-12-30T10:00:00.123Z"
}
```
| Trường | Kiểu | Null | Ghi chú |
|---|---|---|---|
| `id` | UUID | không | |
| `code` | string | không | duy nhất trong role chưa xóa |
| `name` | string | không | tên hiển thị |
| `description` | string | **có** | trả `null` tường minh |
| `isSystem` | boolean | không | role hệ thống / tùy chỉnh |
| `isAssignable` | boolean | không | trả đúng DB (seed `ADMIN` là `true`, khác ví dụ design) |
| `createdAt`, `updatedAt` | ISO-8601 UTC (`Z`) | không | |

Không có `permissions`, `deletedAt`, version. Không có role → `200` `"data": []`.
- **Sắp xếp / phân trang:** cố định `created_at ASC, code ASC`; không phân trang, không lọc. Ba role seed cùng `created_at` nên thứ tự thực tế `ADMIN, CUSTOMER, STAFF`.
- **Lỗi:**

| Status | Mã | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai `X-Client-Message-Id` (trước 401) |
| 401 | `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE` | vấn đề token |
| 403 | `FORBIDDEN` | thiếu `role:read` (STAFF, CUSTOMER, token ADMIN cấp trước V6) |
| 405 | `METHOD_NOT_ALLOWED` + `Allow: GET` | POST/PUT/PATCH/DELETE (sau 401, 403) |
| 500 / 503 | `INTERNAL_SERVER_ERROR` / `SERVICE_UNAVAILABLE` | DB lỗi (503 khi lỗi hạ tầng tạm thời trước/đầu truy vấn; 500 khi DB dừng giữa truy vấn, như 0033–0042) |

Không có `429` (hoãn, ticket 0036). `/api/v1/roles/*` không có route (401/403/404, không 405).
- **Thứ tự kiểm tra:** 400 `X-Client-Message-Id` → 401 → 403 → (405) → truy vấn.
- **Side effects:** không ghi dữ liệu, không ghi sự kiện bảo mật. Log `info`: `Xem danh sách vai trò: count=N` (kèm `userId` trong MDC).

## Sequence diagram
```mermaid
sequenceDiagram
  actor A as ADMIN
  participant F as CorrelationFilter + BearerFilter
  participant S as SecurityConfig
  participant C as RoleController
  participant V as RoleListService
  participant R as RoleListReader (tx readOnly)
  participant D as Postgres identity.roles
  A->>F: GET /api/v1/roles (Bearer, X-Client-Message-Id)
  F-->>A: 400 / 401 nếu header hoặc token sai
  F->>S: perms từ claim
  S-->>A: 403 FORBIDDEN nếu thiếu role:read
  S->>C: authenticated
  C->>V: list() (MDC userId)
  V->>R: readAll()
  R->>D: select 8 cột where deleted_at is null order by created_at, code
  D-->>R: rows
  R-->>V: List<RoleResponse> (MapStruct)
  V-->>C: danh sách
  C-->>A: 200 {success, data[], timestamp}, no-store
  Note over V,A: DB tạm thời lỗi: 503 SERVICE_UNAVAILABLE
```

## Data model
Migration **`V6__identity_role_read_permission.sql`** (V1–V5 không đổi): chèn `permissions(code='role:read', resource='role', action='read')` và `role_permissions(ADMIN, role:read)`, mỗi INSERT có `NOT EXISTS` (idempotent; bản xóa mềm không chặn bản mới). ADMIN 13 → 14 quyền; STAFF/CUSTOMER giữ 3. Không đổi cấu trúc bảng. `PermissionCode.ROLE_READ` (14 mã).
```mermaid
erDiagram
  ROLES ||--o{ ROLE_PERMISSIONS : "ADMIN được cấp"
  PERMISSIONS ||--o{ ROLE_PERMISSIONS : "role:read (V6)"
  ROLES { uuid id string code string name string description bool is_system bool is_assignable timestamptz created_at timestamptz updated_at timestamptz deleted_at }
```
Truy vấn API chỉ đọc `roles` (`RoleRepository.findAllSummaries`, JPQL constructor `RoleSummary`), không JOIN `permissions`/`role_permissions`.

## Error model
Body lỗi chung ADR 0015: `{success:false, error:{code, message, details}, timestamp}`; mọi lỗi 4xx của API này `Cache-Control: no-store`.

## Third-party integrations
N/A.

## Traceability — use case → operation → test
| Test case | Operation | Test | Result |
|---|---|---|---|
| XR-01, 13, 15, 16 | `GET /roles` ADMIN | `RoleListApiIntegrationTest.adminGetsSeedRolesWithContractFields`, `RoleListSecurityTest.roleReadReturns200WithEightKeys` | pass |
| XR-02, 03, 04 | thiếu `role:read` | `RoleListApiIntegrationTest.withoutRoleReadIs403`, `RoleListSecurityTest.withoutRoleReadIs403` | pass |
| XR-05, 06, 07 | 401 | `RoleListApiIntegrationTest.tokenProblemsAre401`, `RoleListSecurityTest.tokenProblemsAre401` | pass |
| XR-08 | không có role | `RoleListApiIntegrationTest.noRolesReturnsEmptyArray`, `RoleListServiceTest.emptyIsEmptyList` | pass |
| XR-09, 14 | custom role, description null | `RoleListApiIntegrationTest.customRolesAreIncludedWithNullDescription`, `RoleMapperTest` | pass |
| XR-10 | role xóa mềm | `RoleListApiIntegrationTest.softDeletedRoleIsExcluded` | pass |
| XR-11 | thứ tự | `RoleListApiIntegrationTest.ordersByCreatedAtThenCode` | pass |
| XR-12 | 429 | N/A, hoãn sang 0036 | N/A |
| XR-15 | UTC ISO-8601 | `RoleListApiIntegrationTest.timesAreIsoUtc` | pass |
| XR-17 | `X-Client-Message-Id` | `RoleListApiIntegrationTest.clientMessageIdIsCheckedFirst`, `RoleListSecurityTest.missingClientMessageIdIs400BeforeAuth` | pass |
| XR-18 | không truy vấn trước authorization | `RoleListApiIntegrationTest.rolesAreQueriedOnlyAfterAuthorization` | pass |
| XR-19 | query bỏ qua | `RoleListApiIntegrationTest.queryStringIsIgnored`, `RoleListSecurityTest.queryStringIsIgnored` | pass |
| XR-20 | 405 | `RoleListApiIntegrationTest.wrongMethodsAre405AfterAuth`, `RoleListSecurityTest.wrongMethodsFollow401Then403Then405` | pass |
| XR-21 | migration V6 | `RoleReadMigrationTest` (4 ca), `IdentitySchemaTest`, `IdentityRepositoryTest`, `IdentityEnumTest` | pass |
| XR-22 | JWT sau V6 | `RoleListApiIntegrationTest.loginIssuesRoleReadForAdminOnly` | pass |
| XR-23 | một truy vấn, không JOIN | `RoleListApiIntegrationTest.singleQueryWithoutPermissionJoin`, `RoleListServiceTest.readerUsesSingleRepositoryCall` | pass |
| XR-24 | không lộ nội bộ, ArchUnit | `RoleListApiIntegrationTest.databaseFailureIsEnvelopedWithoutLeaks`, `ModuleBoundaryTest` | pass |

## Compatibility & migration
Thêm quyền mới bằng V6; chạy được trên DB mới và DB đã ở V5 có dữ liệu. Access token ADMIN cấp trước V6 chưa có `role:read` tới khi đăng nhập lại (tối đa 15 phút) và nhận 403. Rollback: không có migration xuống; gỡ quyền bằng xóa mềm dòng `role:read` nếu cần. Frontend/qa: ADMIN phải đăng nhập lại sau khi nâng V6.

## Assumptions & open questions
- `test-cases.md` XR-01 ghi thứ tự "CUSTOMER/STAFF/ADMIN"; ba role seed có cùng `created_at` (cùng transaction V2) nên thứ tự thực tế là `ADMIN, CUSTOMER, STAFF` theo `code ASC` (đúng quy tắc sắp xếp của ADR 0029). Đề nghị PM sửa test-cases.
- Seed `ADMIN.is_assignable = true` (design ví dụ `false`), API trả đúng DB (ADR 0029 điểm 4).
- Mọi `@WebMvcTest` nạp toàn bộ controller cần thêm `@MockitoBean RoleListService` (đã cập nhật 5 test hiện có).

## Verification
Xem mục Outcome của ticket (số test, `BUILD SUCCESS`, `curl` thật).
