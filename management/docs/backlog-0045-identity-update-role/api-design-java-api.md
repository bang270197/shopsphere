# API design — Sửa role `PATCH /api/v1/roles/{id}` (java-api)

**Ticket:** [backlog/0045-identity-update-role-api.md](../../backlog/0045-identity-update-role-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-31
**Compatibility:** new endpoint; thay đổi nhỏ tương thích ngược: thông điệp của `INVALID_UUID` đổi sang trung tính ("Mã định danh không đúng định dạng UUID"; mã và status không đổi); migration V8 thêm cột `version` (không ảnh hưởng consumer).

## Overview
ADMIN sửa `name`, `description`, `isAssignable` của custom role. Phục vụ UC-1 (sửa), UC-2 (no-op), UC-3 (đua ghi), UC-4 (đổi `isAssignable`). Hợp đồng: [design-update-role.md](../../decisions/design-update-role.md) + [ADR 0031](../../decisions/0031-update-role-api-contract.md) (thắng khi mâu thuẫn).

## Endpoints / operations

### `PATCH /api/v1/roles/{id}`
- **Purpose:** sửa một custom role (PATCH: trường vắng giữ nguyên). Role hệ thống và `code` bất biến.
- **Auth / permissions:** `Authorization: Bearer <access token>` có `role:manage` trong claim `perms` (không tra DB; không kiểm thêm role ADMIN). Header `X-Client-Message-Id` bắt buộc.
- **Request:** path `id` = UUID dạng 8-4-4-4-12 hex ASCII (`StrictUuid`); `Content-Type: application/json`; body là object khác rỗng gồm một hoặc nhiều:

| Trường | Kiểu | Quy tắc |
|---|---|---|
| `name` | string | không `null`/rỗng/toàn khoảng trắng; trim; 1-100 ký tự (code point); giữ hoa/thường và khoảng trắng giữa; không NUL/C0 (trừ tab, LF, CR)/DEL |
| `description` | string \| null | `null`, rỗng, toàn khoảng trắng → `null` (xóa mô tả); trim; ≤ 255; cùng quy tắc ký tự điều khiển |
| `isAssignable` | boolean | chỉ `true`/`false` thật; không `null`, không ép kiểu |

  Trường khác (`code`, `id`, `isSystem`, `permissions`, `createdAt`, `updatedAt`, `deletedAt`, bất kỳ) → `400 UNSUPPORTED_FIELD` (đến trước kiểm giá trị).
- **Response `200`:** `{"success":true,"data":{id, code, name, description, isSystem, isAssignable, createdAt, updatedAt},"timestamp":...}` (`RoleResponse` của 0043; không `version`, `deletedAt`, permissions); `Cache-Control: no-store`. `description` luôn có mặt (có thể `null`).
- **Thứ tự lỗi:** 400 `CLIENT_MESSAGE_ID_INVALID` → 401 → 403 `FORBIDDEN` → 400 `INVALID_UUID` → body (`INVALID_REQUEST` / `UNSUPPORTED_FIELD` / `VALIDATION_ERROR`) → 404 `ROLE_NOT_FOUND` → 403 `SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED` → transaction (409 `ROLE_UPDATE_CONFLICT`).
- **Idempotency / side effects:** gửi lại cùng body là no-op (`200`, không ghi). Có thay đổi thật: `updated_at` mới, `version` + 1, một dòng `user_security_events` `ROLE_UPDATED`. **Rate limit:** chưa có (429 hoãn sang 0036).

### Các route liên quan (`SecurityConfig`)
| Route | Hành vi |
|---|---|
| `PATCH /roles/{id}` | cần `role:manage` |
| `GET/POST/PUT/DELETE /roles/{id}` | 401 → 403 (cần `role:read`) → `405 METHOD_NOT_ALLOWED` + `Allow: PATCH` |
| `/roles` | không đổi: `POST` cần `role:manage`; method khác cần `role:read` rồi `405` + `Allow: GET, POST` (kể cả `PATCH /roles`) |
| `/roles/{id}/x`, `/roles/x/y` | `denyAll` (401/403/404) |

## Sequence diagram
```mermaid
sequenceDiagram
  actor A as ADMIN
  participant F as Correlation + Bearer filters / SecurityConfig
  participant C as RoleController
  participant S as RoleUpdateService
  participant W as RoleUpdateWriter (transaction)
  participant D as Postgres
  A->>F: PATCH /api/v1/roles/{id} + X-Client-Message-Id + Bearer
  F->>F: header (400) → token (401) → role:manage (403)
  F->>C: request
  C->>C: StrictUuid.parse(id) (400 INVALID_UUID)
  C->>C: UpdateRoleRequest.parse(body) (400 INVALID_REQUEST / UNSUPPORTED_FIELD / VALIDATION_ERROR)
  C->>S: requireUpdatable(id)
  S->>W: requireUpdatable (readOnly)
  W->>D: select role (deleted_at IS NULL)
  D-->>W: role / empty
  W-->>C: 404 ROLE_NOT_FOUND / 403 SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED / ok
  C->>S: update(actor, id, request, client)
  S->>W: update
  W->>D: select role, compare fields
  alt không có gì đổi
    W-->>S: role hiện tại (không ghi)
  else có thay đổi
    W->>D: UPDATE roles SET ..., version = v+1 WHERE id = ? AND version = v
    alt 0 dòng (request khác đã sửa)
      D-->>W: stale
      W-->>S: ObjectOptimisticLockingFailureException (rollback)
      S-->>A: 409 ROLE_UPDATE_CONFLICT
    else 1 dòng
      W->>D: INSERT user_security_events (ROLE_UPDATED)
      D-->>W: ok (commit)
    end
  end
  S-->>C: RoleResponse
  C-->>A: 200 + no-store
  Note over S,A: DB tạm thời không khả dụng → 503; lỗi khác (UPDATE/audit) → rollback + 500
```

## Data model
Migration **`V8__identity_role_version.sql`**: `ALTER TABLE identity.roles ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0` (dòng sẵn có nhận 0, không backfill; chạy lại an toàn; V1-V7 không sửa). `Role` thêm `@Version @Column(nullable = false) Long version` và `@DynamicUpdate` (UPDATE chỉ chứa cột đổi, không ghi đè `deleted_at`).

```mermaid
erDiagram
  ROLES {
    uuid id PK
    varchar code "bất biến, uq_roles_code upper(code)"
    varchar name
    varchar description "nullable"
    boolean is_system
    boolean is_assignable
    bigint version "V8, NOT NULL DEFAULT 0"
    timestamptz created_at
    timestamptz updated_at
    timestamptz deleted_at "nullable"
  }
  USER_SECURITY_EVENTS {
    uuid id PK
    uuid user_id "NULL với ROLE_UPDATED"
    uuid actor_user_id "ADMIN gọi"
    varchar event_type "ROLE_UPDATED"
    varchar result "SUCCESS"
    jsonb metadata "roleId, roleCode, changes, clientMessageId"
  }
  ROLES ||--o{ USER_SECURITY_EVENTS : "metadata.roleId (không FK)"
```

Audit `ROLE_UPDATED` (cùng transaction, chỉ khi có thay đổi): `user_id` NULL, `actor_user_id` = `sub`, `result = SUCCESS`, `metadata` = `{roleId, roleCode, changes: {<field>: {oldValue, newValue}} (chỉ trường đổi; `description` xóa → `newValue: null`), clientMessageId}`; không token/secret. Khóa lạc quan: hai transaction chồng nhau cùng đọc `version = v`, bên ghi sau nhận `409`; không bảo vệ ghi từ trạng thái cũ do client giữ lâu (ADR 0031 điểm 8).

## Error model
Mọi lỗi dùng envelope `{"success":false,"error":{"code","message","details"?},"timestamp"}` + `Cache-Control: no-store`; thông điệp không echo giá trị gửi lên.

| HTTP | Mã | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai/nhiều `X-Client-Message-Id` (đến trước 401) |
| 400 | `INVALID_UUID` | `{id}` không đúng UUID chặt (thông điệp trung tính, dùng chung với user) |
| 400 | `INVALID_REQUEST` | không body, JSON hỏng, không phải object, dữ liệu thừa, khóa trùng, `{}` |
| 400 | `UNSUPPORTED_FIELD` | có trường ngoài `name`, `description`, `isAssignable` (`details` chỉ liệt kê tên an toàn) |
| 400 | `VALIDATION_ERROR` | `null`/rỗng/quá dài/sai kiểu/ký tự điều khiển; `details` = trường → thông điệp |
| 401 | `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE` | token |
| 403 | `FORBIDDEN` | thiếu `role:manage` (đến trước 400 id/body và 404) |
| 403 | `SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED` | ADMIN/STAFF/CUSTOMER (kể cả body no-op) |
| 404 | `ROLE_NOT_FOUND` | không tồn tại hoặc đã xóa mềm |
| 405 | `METHOD_NOT_ALLOWED` | method khác trên `/roles/{id}`, `Allow: PATCH` |
| 409 | `ROLE_UPDATE_CONFLICT` | khóa lạc quan: request khác đã sửa trước |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type` không phải JSON |
| 500 / 503 | `INTERNAL_SERVER_ERROR` / `SERVICE_UNAVAILABLE` | lỗi UPDATE/audit (rollback) / DB tạm thời không khả dụng (503 khi lỗi xảy ra trước hoặc lúc mở transaction; dừng giữa transaction ra 500, chấp nhận như 0033-0044) |

Không có `429` (hoãn, 0036).

## Third-party integrations
N/A.

## Traceability — use case → operation → test
Test chạy trên Postgres 16 thật (Testcontainers) với HTTP thật. `I` = `RoleUpdateApiIntegrationTest`, `S` = `RoleUpdateSecurityTest` (`@WebMvcTest`), `R` = `UpdateRoleRequestTest`, `V` = `RoleVersionMigrationTest`.

| Test case | Use case | Test | Result |
|---|---|---|---|
| XRU-01 | UC-1 | `I.adminUpdatesAllFields`, `S.roleManageReturns200` | pass |
| XRU-02 | UC-1 | `I.partialUpdatesChangeOnlyThatField`, `R.presenceIsTracked` | pass |
| XRU-03 | UC-1 | `I.withoutRoleManageIs403BeforeAnythingElse`, `S.withoutRoleManageIs403BeforeEverything` | pass |
| XRU-04 | UC-1 | `I.tokenProblemsAre401`, `S.tokenProblemsAre401` | pass |
| XRU-05 | UC-1 | `I.badIdIs400BeforeBody`, `S.badIdIs400BeforeBody` | pass |
| XRU-06 | UC-1 | `I.unknownOrDeletedRoleIs404`, `S.notFoundAndSystemRoleMapToEnvelope` | pass |
| XRU-07 | UC-1 | `I.systemRolesAreImmutable` | pass |
| XRU-08 | UC-1 | `I.unreadableBodyIsInvalidRequest`, `R.unreadableBodyIsInvalidRequest`, `S.badBodiesAre400`, `S.noBodyIsInvalidRequest` | pass |
| XRU-09 | UC-1 | `I.unsupportedFieldsAreRejected`, `R.unsupportedFieldsWinOverValueErrors` | pass |
| XRU-10 | UC-1 | `I.nameValidation`, `R.invalidNameIsValidationError` | pass |
| XRU-11 | UC-1 | `I.blankDescriptionClearsIt`, `R.blankDescriptionBecomesNull` | pass |
| XRU-12 | UC-1 | `I.descriptionValidation`, `R.invalidDescriptionIsValidationError` | pass |
| XRU-13 | UC-1 | `I.assignableMustBeBoolean`, `R.assignableMustBeRealBoolean` | pass |
| XRU-14 | UC-1 | `I.controlCharactersAreValidationErrorsNotServerErrors`, `R.controlCharactersAreRejected` | pass |
| XRU-15 | UC-1 | `I.trimsButKeepsInnerSpaces`, `R.trimsButKeepsInnerSpaces` | pass |
| XRU-16 | UC-2 | `I.noOpChangesNothing` | pass |
| XRU-17 | UC-1 | `I.writesOneAuditEventWithChangedFieldsOnly` | pass |
| XRU-18 | UC-4 | `I.assignableFlagNeverTouchesUserRoles` | pass |
| XRU-19 | UC-3 | `I.concurrentUpdatesNeverLoseAnUpdate` (8 vòng, 2-16 luồng), `I.concurrentDifferentFieldsNeverOverwrite`, `S.conflictMapsToEnvelope`, `RoleUpdateServiceTest.optimisticLockFailureBecomes409` | pass |
| XRU-20 | UC-1 | `I.auditFailureRollsBackRoleUpdate`, `I.roleUpdateFailureWritesNothing` (trigger Postgres) | pass |
| XRU-21 | UC-3 | `I.roleSoftDeletedMidFlightIsNot500` | pass |
| XRU-22 | — | `I.methodRules`, `S.otherMethodsOnRoleAre405WithAllowPatch`, `S.rolesCollectionAndDeeperPathsKeepTheirRules` | pass |
| XRU-23 | — | `I.clientMessageIdIsCheckedFirst`, `S.missingClientMessageIdIs400BeforeAuth` | pass |
| XRU-24 | — | `I.rolesAreTouchedOnlyAfterAuthorizationAndValidInput` | pass |
| XRU-25 | — | `I.listReflectsUpdate` | pass |
| XRU-26 | — | `V.freshDatabaseHasVersionColumn`, `V.upgradeFromV7WithDataKeepsEverythingAndIsRerunnable`, `V.scriptItselfIsIdempotent`, `IdentitySchemaTest.createsExactlySevenTablesAndFlywayAppliedV1ToV8` | pass |
| XRU-27 | — | `I.userEndpointUsesNeutralInvalidUuidMessage`, `RoleUpdateErrorCodeTest.invalidUuidMessageIsNeutral` | pass |
| XRU-28 | — | N/A (429 hoãn sang 0036) | n/a |
| XRU-29 | — | `I.databaseFailureIs503WithoutLeaks`, `RoleUpdateServiceTest.infrastructureFailuresBecome503` | pass |
| XRU-30 | — | `I.createThenUpdateThenList` | pass |
| XRU-31 | — | `I.logsAreClean`, `RoleUpdateServiceTest.successLogHasNoValues`, `ModuleBoundaryTest` | pass |

## Compatibility & migration
- Thêm V8 (chỉ thêm cột, không sửa V1-V7); rollout: chạy Flyway trước hoặc cùng bản triển khai code mới (code cũ vẫn chạy được trên schema V8 vì cột có DEFAULT).
- Rollback: gỡ bản code; cột `version` vô hại nếu giữ lại (hoặc `ALTER TABLE identity.roles DROP COLUMN version` thủ công, ngoài Flyway).
- Consumer: thông điệp `INVALID_UUID` đổi chữ (mã không đổi); `/roles/{id}` trước đây `denyAll` nay trả 405 `Allow: PATCH` cho method khác PATCH.
- Khi có API xóa mềm role, xóa mềm phải tăng `version` (hoặc bảo đảm tương đương) để PATCH đang chạy nhận 409 thay vì cập nhật dòng đã xóa.

## Assumptions & open questions
- Chỉ kiểm permission `role:manage`; STAFF/CUSTOMER bị 403 vì token của họ không có quyền này.
- Thứ tự "body trước 404" (ADR 0031 điểm 4) nghĩa là body sai trên role không tồn tại/system ra 400; quyền vẫn kiểm trước khi truy vấn role đích.
- Khoảng trắng đầu/cuối theo `String.strip()` (kể cả U+001C-U+001F là khoảng trắng của Java) bị cắt trước khi kiểm ký tự điều khiển; chúng không bao giờ được lưu.
- `ObjectOptimisticLockingFailureException` có thể xảy ra giữa hai ADMIN sửa khác trường (chấp nhận, ADR 0031 hệ quả).
- `ROLE_UPDATE_CONFLICT` message: thông điệp tiếng Việt ("Vai trò vừa được một yêu cầu khác thay đổi, vui lòng tải lại và thử lại"), khác ví dụ tiếng Anh trong design 6.1 (cùng quy ước các mã lỗi khác).

## Verification
Xem mục Outcome của ticket: `sh ./mvnw -B clean verify` BUILD SUCCESS với số test, và `curl` thật trên Postgres 16 (profile dev).
