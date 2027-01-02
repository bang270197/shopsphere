# API design — Xóa role `DELETE /api/v1/roles/{id}` (java-api)

**Ticket:** [backlog/0046-identity-delete-role-api.md](../../backlog/0046-identity-delete-role-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2027-01-02
**Compatibility:** endpoint mới; không migration (không V9). Thay đổi tương thích ngược: `/roles/{id}` với method khác `PATCH`/`DELETE` nay trả `405` với `Allow: PATCH, DELETE` (trước là `Allow: PATCH`); `DELETE /roles/{id}` trước đây 405, nay có handler. Không có thay đổi BREAKING.

## Overview
ADMIN xóa mềm custom role. Phục vụ UC-1 (xóa), UC-2 (404), UC-3 (đua), UC-4 (khóa chung với gán role), UC-5 (đang dùng/system), UC-6 (mã không dùng lại). Hợp đồng: [design-delete-role.md](../../decisions/design-delete-role.md) v1.0 + [ADR 0032](../../decisions/0032-delete-role-api-contract.md) (thắng khi mâu thuẫn).

## Endpoints / operations

### `DELETE /api/v1/roles/{id}`
- **Purpose:** xóa mềm một custom role chưa có người giữ. Role hệ thống không xóa được.
- **Auth / permissions:** `Authorization: Bearer <access token>` có `role:manage` trong claim `perms` (không tra DB; không kiểm thêm role ADMIN). Header `X-Client-Message-Id` bắt buộc.
- **Request:** path `id` = UUID 8-4-4-4-12 hex ASCII (`StrictUuid`). **Không có body**: bất kỳ byte nào trong body (kể cả `{}`, khoảng trắng) → `400 INVALID_REQUEST`; không body và `Content-Length: 0` hợp lệ; `Content-Type` bất kỳ được chấp nhận khi không có body (không 415).
- **Response `200`:** `{"success":true,"data":{"id":"<uuid>","deleted":true,"deletedAt":"2027-01-02T03:04:05.678Z"},"timestamp":"..."}`; `Cache-Control: no-store`. `deletedAt` UTC mili giây, **bằng** `roles.deleted_at`, `roles.updated_at` và `metadata.deletedAt` của audit. Không trả mã role, permission, `version`, entity.
- **Thứ tự lỗi:** 400 `CLIENT_MESSAGE_ID_INVALID` → 401 → 403 `FORBIDDEN` → 400 `INVALID_UUID` → 400 `INVALID_REQUEST` → (transaction, khóa dòng) 404 `ROLE_NOT_FOUND` → 403 `SYSTEM_ROLE_DELETION_NOT_ALLOWED` → 409 `ROLE_IN_USE` → xóa mềm.
- **Idempotency / side effects:** không idempotent: lần hai trả `404` (không đổi gì, không audit). Thành công: `deleted_at`, `updated_at` đặt, `version` + 1, `role_permissions` đang hiệu lực → `deleted_at`, một dòng `user_security_events` `ROLE_DELETED`. **Rate limit:** chưa có (429 hoãn sang 0036).

### Các route liên quan (`SecurityConfig`)
| Route | Hành vi |
|---|---|
| `DELETE /roles/{id}` | cần `role:manage` (khai báo trước dòng chung) |
| `PATCH /roles/{id}` | không đổi (cần `role:manage`) |
| `GET/POST/PUT /roles/{id}` | 401 → 403 (cần `role:read`) → `405 METHOD_NOT_ALLOWED` + `Allow: PATCH, DELETE` |
| `/roles` | không đổi: `POST` cần `role:manage`; method khác (kể cả `DELETE /roles`) cần `role:read` rồi `405` + `Allow: GET, POST` |
| `/roles/{id}/x`, `/roles/x/y` | `denyAll` (401/403/404), kể cả `/roles/{id}/restore` |

## Sequence diagram
```mermaid
sequenceDiagram
  actor A as ADMIN
  participant F as Correlation + Bearer filters / SecurityConfig
  participant C as RoleController
  participant S as RoleDeleteService
  participant W as RoleDeleteWriter (transaction)
  participant D as Postgres
  A->>F: DELETE /api/v1/roles/{id} + X-Client-Message-Id + Bearer
  F->>F: header (400) → token (401) → role:manage (403)
  F->>C: request
  C->>C: StrictUuid.parse(id) (400 INVALID_UUID)
  C->>C: body có byte nào? (400 INVALID_REQUEST)
  C->>S: delete(actor, id, client)
  S->>W: delete (@Transactional)
  W->>D: set_config('lock_timeout','3s', local)
  W->>D: SELECT ... FROM roles WHERE id = ? AND deleted_at IS NULL FOR UPDATE
  alt không có dòng (không tồn tại / đã xóa / đợi khóa xong thấy đã xóa)
    W-->>A: 404 ROLE_NOT_FOUND
  else hết thời gian chờ khóa (55P03) / deadlock (40P01)
    W-->>S: PessimisticLockingFailureException (rollback)
    S-->>A: 409 ROLE_DELETE_CONFLICT
  else có dòng
    alt is_system
      W-->>A: 403 SYSTEM_ROLE_DELETION_NOT_ALLOWED
    else còn user sống giữ role
      W->>D: SELECT EXISTS (user_roles JOIN users, cả hai deleted_at IS NULL)
      W-->>A: 409 ROLE_IN_USE
    else xóa được
      W->>D: UPDATE roles SET deleted_at = now, updated_at = now, version = version + 1
      W->>D: UPDATE role_permissions SET deleted_at = now WHERE role_id = ? AND deleted_at IS NULL
      W->>D: INSERT user_security_events (ROLE_DELETED)
      D-->>W: ok (commit)
      S-->>A: 200 {id, deleted:true, deletedAt} + no-store
    end
  end
  Note over S,A: DB tạm thời không khả dụng → 503; lỗi khác (UPDATE/audit) → rollback + 500
```

## Data model
**Không có migration mới** (không V9; V1-V8 không sửa). Dùng `roles.version` (V8) và chỉ mục `uq_roles_code ON upper(code)` (V7, phủ cả role đã xóa mềm) sẵn có.

```mermaid
erDiagram
  ROLES {
    uuid id PK
    varchar code "không đổi khi xóa, uq_roles_code upper(code)"
    boolean is_system "true thì không xóa được"
    bigint version "+1 khi xóa mềm"
    timestamptz updated_at "= deleted_at khi xóa"
    timestamptz deleted_at "đặt khi xóa"
  }
  ROLE_PERMISSIONS {
    uuid id PK
    uuid role_id FK
    uuid permission_id FK
    timestamptz deleted_at "đặt cho mapping đang hiệu lực"
  }
  USER_ROLES {
    uuid id PK
    uuid user_id FK
    uuid role_id FK
    timestamptz deleted_at "không đổi khi xóa role"
  }
  USER_SECURITY_EVENTS {
    uuid id PK
    uuid user_id "NULL với ROLE_DELETED"
    uuid actor_user_id "ADMIN gọi"
    varchar event_type "ROLE_DELETED"
    jsonb metadata "roleId, roleCode, roleName, isSystem, deletedAt, clientMessageId, source"
  }
  ROLES ||--o{ ROLE_PERMISSIONS : "soft delete"
  ROLES ||--o{ USER_ROLES : "giữ nguyên, chặn xóa nếu còn user sống"
  ROLES ||--o{ USER_SECURITY_EVENTS : "metadata.roleId (không FK)"
```

- **Cài đặt xóa mềm role:** native `UPDATE identity.roles SET deleted_at = :now, updated_at = :now, version = version + 1 WHERE id = :id AND deleted_at IS NULL AND is_system = false` (`RoleRepository.softDelete`). Không sửa qua entity vì `@PreUpdate` của `AuditableEntity` đặt `updated_at = Instant.now()` và làm lệch `deleted_at`; native đảm bảo `deleted_at = updated_at = deletedAt` và `version` tăng đúng 1.
- **Xóa mềm quyền:** `UPDATE identity.role_permissions SET deleted_at = :now WHERE role_id = :id AND deleted_at IS NULL` (`RolePermissionRepository.softDeleteActiveByRoleId`): không xóa vật lý, không đụng mapping đã xóa trước đó, không đụng `permissions`.
- **Kiểm đang dùng:** `SELECT EXISTS (SELECT 1 FROM identity.user_roles ur JOIN identity.users u ON u.id = ur.user_id WHERE ur.role_id = :roleId AND ur.deleted_at IS NULL AND u.deleted_at IS NULL)` (`UserRoleRepository.existsActiveHolder`), không lọc trạng thái user.
- **Khóa:** `RoleRepository.findByIdForUpdate` (`@Lock(PESSIMISTIC_WRITE)` → `SELECT ... FOR UPDATE`, `@SQLRestriction` thêm `deleted_at IS NULL`). Hibernate với Postgres bỏ qua gợi ý `jakarta.persistence.lock.timeout` dương nên thời gian chờ đặt bằng `set_config('lock_timeout', '3s', true)` (`RoleRepository.setLocalLockTimeout`, chỉ trong transaction này). Ở `READ COMMITTED`, request đến sau chờ khóa rồi đánh giá lại `deleted_at IS NULL` nên thấy role đã xóa → 404.
- **Audit `ROLE_DELETED`** (cùng transaction, chỉ khi xóa thành công): `user_id` NULL, `actor_user_id` = `sub`, `result = SUCCESS`, `metadata` = `{source: "ADMIN_MANUAL", roleId, roleCode, roleName, isSystem: false, deletedAt, clientMessageId}`; không token/secret.

## Error model
Mọi lỗi dùng envelope `{"success":false,"error":{"code","message"},"timestamp"}` + `Cache-Control: no-store`; thông điệp không echo giá trị gửi lên.

| HTTP | Mã | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai/nhiều `X-Client-Message-Id` (đến trước 401) |
| 400 | `INVALID_UUID` | `{id}` không đúng UUID chặt (thông điệp trung tính) |
| 400 | `INVALID_REQUEST` | body có bất kỳ byte nào (kể cả `{}`) |
| 401 | `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE` | token |
| 403 | `FORBIDDEN` | thiếu `role:manage` (đến trước 400 id/body và 404) |
| 403 | `SYSTEM_ROLE_DELETION_NOT_ALLOWED` | ADMIN/STAFF/CUSTOMER, kể cả khi không ai giữ |
| 404 | `ROLE_NOT_FOUND` | không tồn tại hoặc đã xóa mềm (không phân biệt) |
| 405 | `METHOD_NOT_ALLOWED` | method khác trên `/roles/{id}` (`Allow: PATCH, DELETE`); `DELETE /roles` (`Allow: GET, POST`) |
| 409 | `ROLE_IN_USE` | còn user sống giữ role (ACTIVE/LOCKED/DISABLED) |
| 409 | `ROLE_DELETE_CONFLICT` | lỗi đồng thời xác định được: hết thời gian chờ khóa (3 giây), deadlock, khóa lạc quan; client thử lại |
| 500 / 503 | `INTERNAL_SERVER_ERROR` / `SERVICE_UNAVAILABLE` | lỗi UPDATE/audit (rollback) / DB tạm thời không khả dụng (503 khi lỗi xảy ra trước hoặc lúc mở transaction; dừng giữa transaction ra 500, chấp nhận như 0033-0045) |

Không đổi mọi lỗi DB thành `ROLE_DELETE_CONFLICT`. Không có `429` (hoãn, 0036). Mã mới: `SYSTEM_ROLE_DELETION_NOT_ALLOWED`, `ROLE_IN_USE`, `ROLE_DELETE_CONFLICT`.

## Third-party integrations
N/A.

## Giao thức khóa chung Delete/Assign (ràng buộc cho ticket gán role)
API gán role cho user (chưa có) **phải**: (1) trong một transaction, `RoleRepository.findByIdForUpdate(roleId)`; (2) không thấy dòng → từ chối (role đã xóa); (3) kiểm `is_assignable = true`; (4) kiểm user hợp lệ; (5) chèn `user_roles`; (6) commit. Không chỉ kiểm `deleted_at`/`is_assignable` rồi chèn mà không khóa. Ghi ở `coding-conventions.md` mục 10I.

## Traceability — use case → operation → test
Test chạy trên Postgres 16 thật (Testcontainers) với HTTP thật. `I` = `RoleDeleteApiIntegrationTest`, `S` = `RoleDeleteSecurityTest` (`@WebMvcTest`), `E` = `RoleDeleteErrorCodeTest`, `U` = `RoleDeleteServiceTest`, `A` = `RoleHardDeleteRuleTest` (ArchUnit), `M` = `RoleDeleteMdcCleanupIntegrationTest`.

| Test case | Use case | Test | Result |
|---|---|---|---|
| XRD-01 | UC-1 | `I.adminDeletesCustomRole`, `I.deletedAtComesFromClockAtMillisecondPrecision`, `S.roleManageReturns200` | pass |
| XRD-02 | UC-1 | `I.rolePermissionsAreSoftDeletedOnly` | pass |
| XRD-03 | UC-1 | `I.roleWithoutPermissionsIsDeleted` | pass |
| XRD-04 | UC-1 | `I.withoutRoleManageIs403BeforeAnythingElse`, `S.withoutRoleManageIs403BeforeEverything` | pass |
| XRD-05 | UC-1 | `I.tokenProblemsAre401`, `S.tokenProblemsAre401` | pass |
| XRD-06 | UC-1 | `I.badIdIs400WithoutTouchingRoles`, `S.badIdIs400BeforeBody` | pass |
| XRD-07 | UC-1 | `I.anyBodyIsInvalidRequest`, `S.anyBodyIsInvalidRequest`, `S.emptyBodyIsAccepted` | pass |
| XRD-08 | UC-2 | `I.unknownAndAlreadyDeletedAre404`, `S.serviceErrorsMapToEnvelope` | pass |
| XRD-09 | UC-2 | `I.unknownAndAlreadyDeletedAre404` | pass |
| XRD-10 | UC-5 | `I.systemRolesCannotBeDeleted`, `E.newCodesHaveContractStatus` | pass |
| XRD-11 | UC-5 | `I.roleHeldByAnyUserStatusIsInUse` | pass |
| XRD-12 | UC-5 | `I.roleHeldByAnyUserStatusIsInUse` (LOCKED, DISABLED) | pass |
| XRD-13 | UC-5 | `I.softDeletedHolderDoesNotBlock` | pass |
| XRD-14 | UC-5 | `I.revokedAssignmentDoesNotBlock` | pass |
| XRD-15 | UC-5 | `I.oneLiveHolderAmongDeletedOnesBlocks` | pass |
| XRD-16 | UC-5 | `I.roleHeldByAnyUserStatusIsInUse` | pass |
| XRD-17 | UC-1 | `I.writesExactlyOneAuditEvent` | pass |
| XRD-18 | UC-1 | `I.failuresWriteNoAudit` | pass |
| XRD-19 | UC-6 | `I.deletedRoleDisappearsFromList` | pass |
| XRD-20 | UC-6 | `I.deletedCodeCannotBeReused` | pass |
| XRD-21 | UC-6 | `I.deletedRoleCannotBeUpdatedOrRestored` | pass |
| XRD-22 | UC-3 | `I.concurrentDeletesYieldExactlyOneSuccess` (8 vòng, 2-16 luồng), `I.secondDeleteWaitsForLockThenGets404`, `I.lockTimeoutIsDeleteConflict`, `U.identifiableConcurrencyFailuresAreDeleteConflict` | pass |
| XRD-23 | UC-3 | `I.deleteRacingPatchNeverWritesAfterDelete` (24 vòng), `I.patchLosesWhenDeleteCommitsBetweenItsReadAndWrite` | pass |
| XRD-24 | UC-4 | `I.deleteRacingSimulatedAssignStaysConsistent` (30 vòng), `I.deleteWaitingOnAssignLockSeesTheNewHolder`, `I.assignAfterDeleteSeesDeletedRole` | pass |
| XRD-25 | UC-1 | `I.auditFailureRollsBackEverything` (trigger Postgres) | pass |
| XRD-26 | UC-1 | `I.roleUpdateFailureRollsBackEverything`, `I.rolePermissionUpdateFailureRollsBackTheRoleToo` (trigger Postgres) | pass |
| XRD-27 | — | `I.methodRules`, `S.otherMethodsOnRoleAre405WithAllowPatchDelete`, `S.rolesCollectionAndDeeperPathsKeepTheirRules` | pass |
| XRD-28 | — | `I.clientMessageIdIsCheckedFirst`, `S.missingClientMessageIdIs400BeforeAuth` | pass |
| XRD-29 | — | `verify(never()).findByIdForUpdate` trong `I.tokenProblemsAre401`, `I.withoutRoleManageIs403BeforeAnythingElse`, `I.badIdIs400WithoutTouchingRoles`, `I.anyBodyIsInvalidRequest` | pass |
| XRD-30 | — | `I.noNewMigration`, `IdentitySchemaTest`, `RoleVersionMigrationTest` | pass |
| XRD-31 | — | `I.createThenDeleteThenList`, toàn bộ bộ test 0039-0045 (`RoleUpdateApiIntegrationTest`, `RoleUpdateSecurityTest` cập nhật `Allow`) | pass |
| XRD-32 | UC-5 | `I.afterAllHoldersAreRevokedRoleCanBeDeleted` | pass |
| XRD-33 | — | `I.databaseFailureIs503WithoutLeaks`, `U.infrastructureIs503AndOtherDatabaseErrorsAreNotConflicts` | pass |
| XRD-34 | — | N/A (429 hoãn sang 0036) | n/a |
| XRD-35 | — | `I.logsAreClean`, `U.logsDoNotLeakInfrastructureMessages`, `A.productionCodeNeverHardDeletesRoles`, `A.ruleCatchesAClassThatCallsDelete`, `M.userIdIsClearedAfterEveryDeleteRequest`, `ModuleBoundaryTest` | pass |

## Compatibility & migration
- Không migration; rollout chỉ cần bản code mới. Rollback: gỡ bản code (role đã xóa mềm vẫn là dữ liệu hợp lệ, code cũ đã coi `deleted_at` là xóa).
- Consumer: `/roles/{id}` 405 nay có `Allow: PATCH, DELETE`; `DELETE /roles/{id}` chuyển từ 405 sang có handler (yêu cầu `role:manage`).
- Đã thực hiện điều ADR 0031 dặn: xóa mềm role tăng `version` nên PATCH đang chạy nhận `409 ROLE_UPDATE_CONFLICT`.

## Assumptions & open questions
- Xóa mềm role viết native (không qua entity) để `updated_at = deleted_at` và `version` tăng tường minh; lệch so với gợi ý "`Role` thêm phương thức xóa mềm" trong ticket (entity `@PreUpdate` sẽ ghi đè `updated_at`). Chờ PM xác nhận.
- `lock_timeout` 3 giây là hằng số trong `RoleDeleteWriter` (chưa cấu hình được); có thể đổi thành thuộc tính nếu cần.
- `INVALID_REQUEST` dùng thông điệp chung ("... có ít nhất một trường cần cập nhật") nên chưa khớp ngữ cảnh DELETE có body; đổi cần quyết định của PM/Owner vì là hợp đồng chung.
- Nửa Assign của khóa chung chưa kiểm thử bằng API thật (chưa có API gán); đã chứng minh bằng bản mô phỏng trong `XRD-24`.
- Role đã gán cho user chỉ gỡ được qua DB cho tới khi có API gán/thu hồi.

## Verification
Xem mục Outcome của ticket: `sh ./mvnw -B clean verify` BUILD SUCCESS với số test, và `curl` thật trên Postgres 16 (profile dev).
