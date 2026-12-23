# API design — Identity: nguyên tắc bảo mật trong entity (java-api)

**Ticket:** [backlog/0026-identity-security-principles-entities.md](../../backlog/0026-identity-security-principles-entities.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-22
**Compatibility:** Additive cho schema (thêm `V3`; `V1`/`V2` không đổi). Hành vi đổi: `findById`/`findAll`/`existsById`/`count` của 5 repository giờ bỏ qua bản ghi đã xóa mềm (ADR 0013, Owner đã chọn); chưa có consumer ngoài test.

## Overview
**Không có endpoint.** Hợp đồng là schema `refresh_tokens` và API Java nội bộ trong `com.shopsphere.identity.domain` / `repository`. Chi tiết: [02-identity-data-model.md](../../../backend/documents/architecture/02-identity-data-model.md) (mục 2.1, 3.7, 5, 10.3).

## Endpoints / operations
Không có HTTP endpoint, không đổi `SecurityConfig`. Chữ ký Java:

| Chữ ký | Ghi chú |
|---|---|
| `RefreshToken(UUID userId, UUID familyId, String tokenHash, Instant expiresAt, String ipAddress, String userAgent)` | 4 tham số đầu `@NonNull` |
| `boolean isUsable(Instant now)` | chưa thu hồi và `expiresAt` sau `now` |
| `void revoke(Instant now)` | idempotent, giữ mốc đầu |
| `void rotate(UUID replacedById, Instant now)` | thu hồi và ghi `replacedBy` |
| `boolean isReplaced()` | |
| `Optional<RefreshToken> findByTokenHash(String)`, `List<RefreshToken> findAllByFamilyId(UUID)` | |
| `int revokeAllActiveByUserId(UUID, Instant)`, `int revokeFamily(UUID, Instant)` | `@Modifying` JPQL, chỉ token chưa thu hồi, trả số dòng |
| `boolean PermissionCode.isAdminOnly()` | `ROLE_MANAGE`, `PERMISSION_MANAGE` |
| `boolean Role.isSystemAdmin()` | `SystemRole.ADMIN.matches(code)` |
| `SecurityEventType` | 22 giá trị (thêm 12) |

## Sequence diagram
Làm mới token khi phát hiện dùng lại (service ở lát sau gọi repository/entity):

```mermaid
sequenceDiagram
  participant S as Service làm mới token (lát sau)
  participant R as RefreshTokenRepository
  participant T as RefreshToken
  S->>R: findByTokenHash(sha256(token))
  R-->>S: RefreshToken
  S->>T: isReplaced()
  T-->>S: true (đã thay thế = nghi đánh cắp)
  S->>R: revokeFamily(familyId, now)
  R-->>S: số token vừa thu hồi
```

## Data model
Migration `V3__identity_refresh_tokens.sql`: `refresh_tokens(id uuid PK, user_id uuid NN FK→users, family_id uuid NN, token_hash varchar(64) NN, expires_at timestamptz NN, revoked_at timestamptz, replaced_by uuid, ip_address varchar(45), user_agent varchar(500), created_at timestamptz NN DEFAULT now())`; `ux_refresh_tokens_token_hash` unique, `ck_refresh_tokens_expiry` (`expires_at > created_at`), `ix_refresh_tokens_user_id`, `ix_refresh_tokens_family_id`. 7 bảng, 5 FK; 6 bảng cũ, seed, partial unique giữ nguyên.

## Error model
Không có response HTTP. Vi phạm ràng buộc DB nổi lên `DataIntegrityViolationException` (tên constraint trong thông báo); tham số null → `NullPointerException`.

## Third-party integration
Không có.

## Traceability
| TC | Test |
|---|---|
| TC-01..06 | `IdentitySchemaTest` (7 bảng, V1-V3, cột, unique, FK, check, chỉ mục) |
| TC-07 | các test seed/unique/FK cũ của `IdentitySchemaTest` |
| TC-08 | `IdentityEnumTest` (22 giá trị, lưu STRING) |
| TC-09, TC-10 | `AdminGuardFlagsTest` |
| TC-11..15 | `RefreshTokenBehaviorTest`, `RefreshTokenRepositoryTest.persistingSetsIdAndCreatedAt` |
| TC-16..19 | `RefreshTokenRepositoryTest` |
| TC-20, TC-22 | `SoftDeleteRestrictionTest` |
| TC-21 | `IdentityRepositoryTest` (quyền hiệu lực) |
| TC-23, TC-24 | `sh ./mvnw -B clean verify`; đối chiếu tài liệu dữ liệu |

## Assumptions & open questions
- Băm SHA-256, khóa advisory, thu hồi hàng loạt khi đổi quyền role là việc của service (lát sau).
- Tên FK `refresh_tokens_user_id_fkey` do Postgres đặt.
