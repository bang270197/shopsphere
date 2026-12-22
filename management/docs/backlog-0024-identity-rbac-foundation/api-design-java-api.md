# API design — Identity: nền dữ liệu RBAC (java-api)

> **Đã được cập nhật bởi ticket 0025 (2026-12-22):** bảng `users` có thêm `full_name`, `phone`, `gender`, `birth_date` và `SecurityEventType` có 11 giá trị (ADR 0011). Bản hiện hành: `backend/documents/architecture/02-identity-data-model.md` và `docs/backlog-0025-identity-entity-finalization/`.

**Ticket:** [backlog/0024-identity-rbac-foundation.md](../../backlog/0024-identity-rbac-foundation.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-22 (cập nhật Phase 4 theo Design v1.0 và ADR 0009)
**Compatibility:** BREAKING so với bản đầu của ticket này (7 bảng) nhưng chưa có consumer nào và `V2` chưa từng được commit; Owner đã chấp nhận qua ADR 0009 (viết lại `V2` tại chỗ).

## Overview
**Không có endpoint ở lát này.** Giao diện mà lát này đưa ra là **hợp đồng dữ liệu** (schema `identity` do `V2`) và các repository nội bộ của module `identity`. Phục vụ UC-1 đến UC-6. Mô hình dữ liệu chi tiết (cột, khóa, chỉ mục, ER, seed, enum): xem [02-identity-data-model.md](../../../backend/documents/architecture/02-identity-data-model.md).

## Endpoints / operations
Không có HTTP endpoint, không có thay đổi auth/`SecurityConfig` (mọi đường dẫn vẫn bị chặn trừ `/actuator/health`).

Thao tác nội bộ (Spring Data, chỉ dùng trong module `identity`). Mọi truy vấn "hiện hành" lọc `deleted_at IS NULL` ngay trong tên/câu truy vấn:

| Repository | Phương thức | Trả về |
|---|---|---|
| `UserRepository` | `findByEmailIgnoreCaseAndDeletedAtIsNull(String)` | `Optional<User>` |
| `UserRepository` | `findByUsernameIgnoreCaseAndDeletedAtIsNull(String)` | `Optional<User>` |
| `UserRepository` | `existsByEmailIgnoreCaseAndDeletedAtIsNull(String)` | `boolean` |
| `UserRepository` | `existsByUsernameIgnoreCaseAndDeletedAtIsNull(String)` | `boolean` |
| `RoleRepository` | `findByCodeAndDeletedAtIsNull(String)` | `Optional<Role>` |
| `PermissionRepository` | `findByCodeAndDeletedAtIsNull(String)` | `Optional<Permission>` |
| `PermissionRepository` | `findEffectiveCodesByUserId(UUID)` (JPQL, lọc xóa mềm ở user, `user_roles`, `roles`, `role_permissions`, `permissions`) | `Set<String>` (rỗng khi không có quyền) |
| `UserRoleRepository` | `existsByUserIdAndRoleIdAndDeletedAtIsNull(UUID, UUID)` · `findByUserIdAndDeletedAtIsNull(UUID)` | `boolean` · `List<UserRole>` |
| `RolePermissionRepository` | `existsByRoleIdAndPermissionIdAndDeletedAtIsNull(UUID, UUID)` · `findByRoleIdAndDeletedAtIsNull(UUID)` | `boolean` · `List<RolePermission>` |
| `SecurityEventRepository` | `findByUserIdOrderByCreatedAtDesc(UUID, Pageable)` | `Page<SecurityEvent>` |

Entity: `User`, `Role`, `Permission`, `UserRole`, `RolePermission`, `SecurityEvent`. Enum: `UserStatus`, `SecurityEventResult`, `SecurityEventType` (10 giá trị), `SystemRole`, `PermissionCode` (12 mã). Lớp base ở `common/persistence`: `BaseEntity`, `SoftDeletableEntity`, `CreatedAtEntity`, `AuditableEntity`, `SoftDeletableAuditableEntity`. Entity không ra khỏi tầng `service`; không entity nào có quan hệ JPA tới entity khác (chỉ cột UUID).

Đã bỏ so với bản đầu: `RefreshToken`, `RefreshTokenRepository`, `UserRoleId`, `findCodesByUserId`, `findByEmailIgnoreCase`.

## Sequence diagram
Luồng chính duy nhất ở lát này là khởi động và tính quyền hiệu lực (sẽ được dùng bởi lát phân quyền):

```mermaid
sequenceDiagram
  participant App as Ứng dụng
  participant F as Flyway
  participant D as Postgres
  participant S as Service (lát sau)
  participant R as PermissionRepository
  App->>F: khởi động
  F->>D: áp V2 (6 bảng + seed)
  D-->>F: ok
  App->>D: Hibernate validate
  S->>R: findEffectiveCodesByUserId(userId)
  R->>D: user, user_roles, roles, role_permissions, permissions (deleted_at IS NULL cả 5)
  D-->>R: mã quyền resource:action (có thể rỗng)
  R-->>S: Set<String>
```

## Data model
Migration `V2__identity_rbac.sql`; 6 bảng trong schema `identity`: `users`, `roles`, `user_roles`, `permissions`, `role_permissions`, `user_security_events`. Seed: 3 vai trò, 12 quyền, 18 dòng `role_permissions` (`CUSTOMER` 3, `STAFF` 3, `ADMIN` 12). Sơ đồ ER và bảng cột đầy đủ ở [02-identity-data-model.md](../../../backend/documents/architecture/02-identity-data-model.md).

## Error model
Không có response HTTP nên không có mã lỗi mới. Vi phạm ràng buộc DB nổi lên dưới dạng `DataIntegrityViolationException`; việc ánh xạ sang `{ code, message, details }` thuộc các lát có endpoint.

## Third-party integrations
N/A

## Traceability — use case → operation → test
Test tự động nằm trong `backend/src/test/java/com/shopsphere/`. Cột "Kiểm bằng" cho biết TC nào có test tự động, TC nào chỉ kiểm bằng SQL/rà soát.

| TC | Use case | Test (`file:line`) | Kiểm bằng |
|---|---|---|---|
| TC-01 | UC-1 | `IdentitySchemaTest.java:99` `createsExactlySixTablesAndNoRefreshTokens` | tự động |
| TC-02 | UC-1 | `IdentitySchemaTest.java:110` `everyTableHasUuidPrimaryKey` | tự động |
| TC-03 | UC-1 | `IdentitySchemaTest.java:120` `usersHasDesignColumnsAndNoProfileColumns` | tự động |
| TC-04 | UC-1 | `IdentitySchemaTest.java:133` `seedsThreeSystemRoles` | tự động |
| TC-05 | UC-1 | `IdentitySchemaTest.java:143` `seedsTwelvePermissionsWithCodeEqualToResourceAndAction` | tự động |
| TC-06 | UC-1 | `IdentitySchemaTest.java:156` `seedsRolePermissionMatrix` | tự động |
| TC-07 | UC-2 | `IdentitySchemaTest.java:166` `rejectsDuplicateEmailAndUsernameIgnoringCase` | tự động |
| TC-08 | UC-2 | `IdentitySchemaTest.java:176` `allowsReusingEmailAndUsernameAfterSoftDelete` | tự động |
| TC-09 | UC-2 | `IdentitySchemaTest.java:189` `rejectsAssigningActiveRoleTwice` | tự động |
| TC-10 | UC-2 | `IdentitySchemaTest.java:198` `allowsAssigningRoleAgainAfterRevoke` | tự động |
| TC-11 | UC-2 | `IdentitySchemaTest.java:214` `rejectsDuplicateActiveRolePermissionUntilRevoked` | tự động |
| TC-12 | UC-2 | `IdentitySchemaTest.java:237` `rejectsInvalidStatusAndNegativeFailedAttempts` | tự động |
| TC-13 | UC-2 | `IdentitySchemaTest.java:249` `rejectsInvalidEventResult` | tự động |
| TC-14 | UC-2 | `IdentitySchemaTest.java:257` `rejectsPermissionCodeNotMatchingResourceAndAction` | tự động |
| TC-15 | UC-2 | `IdentitySchemaTest.java:266` `rejectsUserRoleWithUnknownUserOrRole` | tự động |
| TC-16 | UC-2 | `IdentitySchemaTest.java:279` `logicalReferencesHaveNoForeignKeyAndOnlyFourForeignKeysExist` | tự động |
| TC-17 | UC-2 | `IdentitySchemaTest.java:298` `hardDeletingUserKeepsSecurityEventsUntouched` | tự động |
| TC-18 | UC-3 | `IdentityRepositoryTest.java:92` `adminHasAllTwelvePermissions` | tự động |
| TC-19 | UC-3 | `IdentityRepositoryTest.java:101` `customerHasThreePermissionsAndUserWithoutRolesHasEmptySet` | tự động |
| TC-20 | UC-3 | `IdentityRepositoryTest.java:112` `unionsPermissionsOfSeveralRoles` | tự động |
| TC-21 | UC-3 | `IdentityRepositoryTest.java:123` `revokedUserRoleContributesNoPermissions` | tự động |
| TC-22 | UC-3 | `IdentityRepositoryTest.java:136/147/158` `softDeletedRoleContributesNoPermissions`, `softDeletedPermissionIsExcluded`, `revokedRolePermissionIsExcluded` | tự động (3 test) |
| TC-23 | UC-3 | `IdentityRepositoryTest.java:172` `softDeletedUserHasNoPermissions` | tự động |
| TC-24 | UC-3 | `IdentityRepositoryTest.java:184` `findsOnlyActiveUsersIgnoringCase` | tự động |
| TC-25 | UC-3 | `IdentityRepositoryTest.java:225` `listsSecurityEventsNewestFirstWithPaging` | tự động |
| TC-26 | UC-4 | `sh ./mvnw -B verify` (gồm `ModuleBoundaryTest`) | tự động (build) |
| TC-27 | UC-4 | chạy ứng dụng profile `dev` trên Postgres 16 thật, `GET /actuator/health`; `ApplicationIntegrationTest.healthIsOpenAndUp` | thủ công (curl) + tự động |
| TC-28 | UC-4 | `IdentitySchemaTest.java:320` `timeZoneIsUtcAndAllTimeColumnsAreTimestamptz` | tự động |
| TC-29 | UC-5 | đối chiếu `02-identity-data-model.md` với `V2` | rà soát (qa) |
| TC-30 | UC-5 | Javadoc tiếng Việt trên class/method viết tay | rà soát (script grep + đọc) |
| TC-31 | UC-5 | `UserToStringTest.java:13` `userToStringNeverContainsPasswordHash` | tự động |
| TC-32 | UC-6 | `IdentityEnumTest.java:82` `enumsArePersistedAsStrings` | tự động |
| TC-33 | UC-6 | `IdentityEnumTest.java:99/113/125/132` `everyPermissionCodeHasExactlyOneSeedRow`, `everySystemRoleHasExactlyOneSeedRow`, `checkConstraintsAllowExactlyTheEnumValues`, `databaseAcceptsEveryStatusAndResultValue` | tự động (4 test) |
| TC-34 | UC-6 | `IdentityEnumTest.java:155/171` `permissionCodeIsStableResourceColonAction`, `systemRoleCodesAreStable` (hành vi); Javadoc kiểm bằng rà soát | tự động + rà soát |

Test bổ sung ngoài `test-cases.md`: `IdentitySchemaTest.doesNotConstrainEventTypeInDatabase` (quyết định ADR 0009 không check `event_type`), `IdentityEnumTest.securityEventTypeHasTheTenDesignValues`, `IdentityRepositoryTest.lookupsIgnoreSoftDeletedRows`, `BaseEntityTest` (id UUID, `createdAt` bất biến, `updatedAt`, `markDeleted`, phân cấp lớp base, `everyEntityMapsExactlyTheColumnsOfItsTable`).

## Compatibility & migration
Chưa có endpoint nên không ảnh hưởng consumer nào. `V2` được **viết lại tại chỗ** (ADR 0009): DB dev đã chạy `V2` cũ phải xóa và dựng lại (lỗi checksum Flyway). Từ khi Owner commit `V2`, schema chỉ đổi bằng migration mới; rollback bằng migration mới.

## Assumptions & open questions
- Open (Owner): tạo `ADMIN` đầu tiên, cần chốt trước lát quản trị; hồ sơ khách hàng ở module nào, cần chốt trước lát đăng ký; chính sách tái sử dụng username/email sau xóa mềm (ADR 0009 điểm 2).
- Mã quyền cũ dạng `products.manage` của frontend phải ánh xạ sang `resource:action` khi nối frontend (ADR 0009 Consequences).
- `@PreAuthorize` cần hằng chuỗi lúc biên dịch: chưa có lớp hằng, để lát phân quyền quyết.
- `findEffectiveCodesByUserId` chưa lọc theo `users.status`; kiểm trạng thái tài khoản thuộc lát đăng nhập.

## Verification
Xem báo cáo của java-api trong ticket (số test, `BUILD SUCCESS`, chạy thật trên Postgres 16): `sh ./mvnw -B verify` → `Tests run: 61, Failures: 0, Errors: 0`; Flyway áp v1 và v2, `psql` thấy 6 bảng, 3 vai trò, 12 quyền, ma trận 3/3/12, 4 FK; `GET /actuator/health` → `{"status":"UP"}`.
