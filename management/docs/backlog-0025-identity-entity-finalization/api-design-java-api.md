# API design — Identity: hoàn thiện entity (java-api)

**Ticket:** [backlog/0025-identity-entity-finalization.md](../../backlog/0025-identity-entity-finalization.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-22
**Compatibility:** BREAKING cho hợp đồng dữ liệu của 0024 (thêm 4 cột vào `users`, constructor `User` đổi, bỏ `setStatus`) nhưng chưa có consumer và `V2` chưa commit; Owner đã chấp nhận qua ADR 0011.

## Overview
**Không có endpoint.** Giao diện được chốt là hợp đồng dữ liệu (schema `users` 16 cột) và API Java nội bộ của entity trong `com.shopsphere.identity.domain` mà các service ở lát sau sẽ gọi. Phục vụ UC-1..UC-9. Chi tiết cột và quy tắc: [02-identity-data-model.md](../../../backend/documents/architecture/02-identity-data-model.md) (mục 3.1, 10).

## Endpoints / operations
Không có HTTP endpoint, không đổi `SecurityConfig`. Các thao tác (chữ ký Java):

**`User`**
| Chữ ký | Ghi chú |
|---|---|
| `User(String username, String email, String passwordHash, String fullName, String phone)` | cả 5 `@NonNull` |
| `void updateProfile(String fullName, String phone, Gender gender, LocalDate birthDate)` | `gender`, `birthDate` nhận null |
| `void recordLoginSuccess(Instant now)` | xóa bộ đếm và khóa tạm |
| `boolean recordLoginFailure(Instant now, int maxAttempts, Duration lockFor)` | `true` = vừa khóa tạm; `IllegalArgumentException` nếu `maxAttempts <= 0` hoặc `lockFor` không dương |
| `void changePassword(String newPasswordHash, Instant now)` | hash blank → `IllegalArgumentException` |
| `void disable()`, `void lock()`, `void activate()` | thay `setStatus` đã bỏ |
| `boolean isTemporarilyLocked(Instant now)`, `boolean canLogin(Instant now)` | |

**`Role`:** `Role(String code, String name, String description, boolean system, boolean assignable)`, `updateDetails(String name, String description)`, `changeAssignable(boolean)`.
**`UserRole`, `RolePermission`:** `boolean isActive()`, `void revoke(Instant at)`; `assignedAt` đặt ở `@PrePersist`.
**Enum mới:** `Gender` (`MALE`, `FEMALE`, `OTHER`); `SecurityEventType` thêm `REGISTERED` (11 giá trị).
**Repository:** không đổi.

## Sequence diagram
Luồng đăng nhập sai (service ở lát sau gọi entity; ở đây chỉ chốt hành vi entity):

```mermaid
sequenceDiagram
  participant S as Service đăng nhập (lát sau)
  participant U as User (entity)
  participant R as UserRepository
  S->>R: findByEmailIgnoreCaseAndDeletedAtIsNull
  R-->>S: User
  S->>U: canLogin(now)
  U-->>S: true
  S->>U: recordLoginFailure(now, 5, 15 phút)
  U-->>S: true (vừa khóa tạm, lockedUntil = now + 15 phút)
  S->>R: save(user)
  Note over S,U: status vẫn ACTIVE; canLogin(now) = false đến lockedUntil
```

## Data model
Migration `V2__identity_rbac.sql` sửa tại chỗ (không có V3). `users` sau thay đổi: `id, username, email, password_hash, full_name, phone, gender, birth_date, status, failed_login_attempts, locked_until, password_changed_at, last_login_at, created_at, updated_at, deleted_at`.

| Cột mới | Kiểu | Null | Ràng buộc |
|---|---|---|---|
| `full_name` | varchar(150) | không | |
| `phone` | varchar(10) | không | `ck_users_phone`: `phone ~ '^0[0-9]{9}$'`; không unique |
| `gender` | varchar(10) | có | `ck_users_gender`: `IN ('MALE','FEMALE','OTHER')` |
| `birth_date` | date | có | |

6 bảng, seed 3/12, ma trận 3-3-12, partial unique và 4 FK giữ nguyên. ER đầy đủ ở tài liệu dữ liệu.

## Error model
Không có response HTTP nên chưa có mã lỗi. Vi phạm ràng buộc DB nổi lên `DataIntegrityViolationException` (tên constraint nằm trong thông báo); lỗi tham số entity là `NullPointerException`/`IllegalArgumentException` (service dịch sang `ErrorCode` ở lát có endpoint).

## Third-party integrations
N/A

## Traceability — test case → test
Test nằm trong `backend/src/test/java/com/shopsphere/`.

| TC | Test |
|---|---|
| TC-01 | `identity/IdentitySchemaTest.usersHasSixteenColumnsWithProfile`; `common/persistence/BaseEntityTest.everyEntityMapsExactlyTheColumnsOfItsTable` |
| TC-02 | `IdentitySchemaTest.acceptsValidProfile` |
| TC-03 | `IdentitySchemaTest.rejectsMalformedPhone` |
| TC-04 | `IdentitySchemaTest.rejectsUnknownGender` |
| TC-05 | `IdentitySchemaTest.allowsSamePhoneForDifferentUsers` |
| TC-06 | `IdentitySchemaTest.rejectsMissingFullNameOrPhone` |
| TC-07 | các test 0024 giữ nguyên trong `IdentitySchemaTest` (6 bảng, seed, ma trận, unique, 4 FK) |
| TC-08 | `IdentityEnumTest.genderIsPersistedAsString` |
| TC-09 | `IdentityEnumTest.securityEventTypeHasElevenValuesIncludingRegistered`, `registeredEventIsPersisted` |
| TC-10 | `IdentityEnumTest.genderCheckConstraintMatchesEnum`; `IdentitySchemaTest.rejectsUnknownGender` |
| TC-11 | `identity/domain/UserBehaviorTest.newUserHasDefaults`, `constructorRejectsNulls` |
| TC-12 | `UserBehaviorTest.updateProfileChangesFourFieldsAndAllowsNulls`, `updateProfileRejectsNullRequiredFields` |
| TC-13 | `UserBehaviorTest.failuresBelowThresholdDoNotLock` |
| TC-14 | `UserBehaviorTest.fifthFailureLocksTemporarily` |
| TC-15 | `UserBehaviorTest.temporaryLockExpiresNaturally` |
| TC-16 | `UserBehaviorTest.loginSuccessResetsCounters` |
| TC-17 | `UserBehaviorTest.thresholdOneLocksOnFirstFailure` |
| TC-18 | `UserBehaviorTest.recordLoginFailureRejectsInvalidArguments` |
| TC-19 | `UserBehaviorTest.disableAndLockBlockLogin` |
| TC-20 | `UserBehaviorTest.activateUnlocksAndResetsCounters` |
| TC-21 | `UserBehaviorTest.softDeletedUserCannotLogin` |
| TC-22 | `UserBehaviorTest.changePasswordSetsHashAndTimestamp` |
| TC-23 | `UserBehaviorTest.changePasswordRejectsBlankHash` |
| TC-24 | `UserBehaviorTest.toStringNeverLeaksSensitiveFields`; `identity/UserToStringTest` |
| TC-25 | `identity/domain/RoleBehaviorTest.constructorSetsFields`, `constructorRejectsNullCodeAndName` |
| TC-26 | `RoleBehaviorTest.updateDetailsAndChangeAssignableKeepCodeAndSystem`, `updateDetailsRejectsNullName` |
| TC-27 | `identity/repository/IdentityRepositoryTest.savesNewRoleAndFindsItByCode` |
| TC-28 | `identity/domain/AssignmentBehaviorTest.assignedAtIsNullBeforePersist`; `IdentityRepositoryTest.assignedAtIsSetOnPersistAndStaysOnUpdate` |
| TC-29 | `AssignmentBehaviorTest.userRoleRevoke`, `rolePermissionRevoke` |
| TC-30 | `sh ./mvnw -B verify` (94 test, gồm `ModuleBoundaryTest`); `/actuator/health`; `psql` trên Postgres 16 |

## Assumptions & open questions
- Assumption: `phone` đã đúng định dạng khi tới entity; DB là lớp chặn cuối.
- Open: không có (quyết định đã chốt trong ADR 0011).
