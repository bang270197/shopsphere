# Backlog 0024: Identity — nền dữ liệu RBAC (lát cắt 1)

**Status:** Done (Owner duyệt 2026-12-22)  ·  **Priority:** High  ·  **Surfaces:** java-api  ·  **Doc tier:** Full  ·  **Doc lead:** java-api  ·  **Test cases:** [docs/backlog-0024-identity-rbac-foundation/test-cases.md] (viết lại 2026-12-22, 34 TC)(../docs/backlog-0024-identity-rbac-foundation/test-cases.md) (BA)  ·  **Opened:** 2026-12-22
**Epic:** ShopSphere Identity & RBAC (lát cắt 1 trên 10)

## Context / problem
Mọi module backend sau đều cần biết "ai đang gọi" và "được làm gì". Module `identity` hiện chỉ là package rỗng. Ticket này dựng **nền dữ liệu RBAC** — migration, entity, repository và tài liệu mô hình dữ liệu — để các lát sau (đăng ký, đăng nhập, JWT, quản trị…) xây lên trên. **Chưa có endpoint nào.**

Dự án mang tính học tập: Owner sẽ đọc code và tài liệu từng lát một.

**Read first (bắt buộc):**
- Thiết kế đã duyệt: `management/docs/superpowers/specs/2026-12-22-identity-rbac-design.md` (mục 5 là mô hình dữ liệu).
- Plan: `management/docs/superpowers/plans/2026-12-22-identity-rbac-foundation.md` (Task 5 là phần của ticket này).
- ADR 0003 (Modular Monolith), ADR 0006 (comment tiếng Việt), ADR 0007 (RBAC).
- `backend/documents/` (luật của backend): `coding-conventions.md`, `architecture/01-overview.md`, `response-format.md`.

**Auto-persisted:** No — Owner đã duyệt thiết kế và plan (2026-12-22, "ok tôi duyệt hãy triển khai thôi"; "triển khai giúp tôi, không cần reviewer").

## Goal & non-goals
- **Goal:** `V2__identity_rbac.sql` tạo 7 bảng + dữ liệu seed; entity và repository của `identity`; tài liệu `02-identity-data-model.md` (sơ đồ ER + mô tả từng bảng); test chứng minh các ràng buộc.
- **Non-goals:** mọi endpoint, JWT, hash mật khẩu, filter xác thực, sửa `SecurityConfig`, tạo tài khoản `ADMIN` đầu tiên, sổ địa chỉ, nối frontend. Không sửa `V1`.

## Plan
- **java-api** (`backend/`), theo thứ tự TDD (viết test, thấy fail, rồi mới code):
  1. `IdentitySchemaTest` (Testcontainers Postgres 16) → `V2__identity_rbac.sql`.
  2. `IdentityRepositoryTest` → entity trong `identity/domain`, repository trong `identity/repository`.
  3. Viết `documents/architecture/02-identity-data-model.md` **từ migration thật**.
  4. Viết `use-case.md` và `api-design-java-api.md` (ghi rõ "không có endpoint ở lát này", liên kết tài liệu dữ liệu) vào `docs/backlog-0024-identity-rbac-foundation/`; thêm hàng vào `docs/INDEX.md`.
- **Quy ước bắt buộc (ADR 0006):** Javadoc tiếng Việt ngắn gọn (vai trò + lý do) cho **mỗi class và method**; comment inline chỉ ở chỗ khó; tên tiếng Anh.
- Out of scope: xem Non-goals. Điều gì ngoài ticket thì báo lại PM, không làm lặng lẽ.

## Contract (pin trước khi làm)
> **SUPERSEDED bởi Phase 4 (bên dưới):** bảng Contract này là bản đầu (7 bảng). Hợp đồng hiện hành là `management/decisions/ShopSphere_Identity_Access_Database_Design_v1.0.md` mục 5–9 cộng ADR 0009. Giữ nguyên bảng dưới đây làm lịch sử.

Mọi bảng nằm trong schema `identity`.

| Bảng | Cột và ràng buộc |
|---|---|
| `users` | `id uuid pk default gen_random_uuid()`, `email varchar(255) not null`, `password_hash varchar(100) not null`, `full_name varchar(150) not null`, `phone varchar(10) not null check (phone ~ '^0[0-9]{9}$')`, `gender varchar(10) null check (gender in ('MALE','FEMALE','OTHER'))`, `birth_date date null`, `active boolean not null default true`, `failed_login_count int not null default 0`, `locked_until timestamptz null`, `last_login_at timestamptz null`, `created_at timestamptz not null default now()`, `updated_at timestamptz not null default now()`. Unique index `ux_users_email_lower` trên `lower(email)`. |
| `roles` | `id smallint pk generated always as identity`, `code varchar(30) not null unique`, `description varchar(255) not null`. |
| `permissions` | `id smallint pk generated always as identity`, `code varchar(60) not null unique`, `description varchar(255) not null`. |
| `role_permissions` | `role_id`, `permission_id`, khóa chính kép, FK `on delete cascade`, chỉ mục trên `permission_id`. |
| `user_roles` | `user_id uuid`, `role_id smallint`, `assigned_by uuid null` (FK `users`), `assigned_at timestamptz not null default now()`, khóa chính `(user_id, role_id)`, FK `user_id on delete cascade`, chỉ mục trên `role_id`. |
| `user_security_events` | `id bigint pk generated always as identity`, `user_id uuid null` (FK `users` **on delete set null**), `event_type varchar(40) not null`, `actor_user_id uuid null`, `ip_address varchar(45) null`, `user_agent varchar(255) null`, `detail jsonb not null default '{}'`, `created_at timestamptz not null default now()`. Chỉ mục `(user_id, created_at desc)`. |
| `refresh_tokens` | `id uuid pk`, `user_id uuid not null` (FK `users` on delete cascade), `token_hash varchar(64) not null unique`, `expires_at timestamptz not null`, `revoked_at timestamptz null`, `replaced_by uuid null`, `created_at timestamptz not null default now()`. |

**Seed:**
- 3 vai trò: `CUSTOMER`, `STAFF`, `ADMIN`.
- 11 quyền: `dashboard.view`, `products.view`, `products.manage`, `categories.manage`, `inventory.view`, `inventory.adjust`, `orders.view`, `orders.manage`, `fulfilment.manage`, `staff.view`, `staff.manage`.
- `ADMIN` = cả 11. `STAFF` = `dashboard.view`, `products.view`, `inventory.view`, `orders.view`, `orders.manage`, `fulfilment.manage` (6). `CUSTOMER` = rỗng.

**`SecurityEventType` (11 giá trị):** `REGISTERED`, `LOGIN_SUCCESS`, `LOGIN_FAILED`, `ACCOUNT_LOCKED`, `TOKEN_REFRESHED`, `LOGOUT`, `PASSWORD_CHANGED`, `ROLE_ASSIGNED`, `ROLE_REVOKED`, `ACCOUNT_DEACTIVATED`, `ACCOUNT_ACTIVATED`.

**Repository (Spring Data):** `UserRepository.findByEmailIgnoreCase(String): Optional<User>`, `UserRepository.existsByEmailIgnoreCase(String): boolean`, `PermissionRepository.findCodesByUserId(UUID): Set<String>` (trả `Set` rỗng khi không có quyền), `RoleRepository.findByCode(String): Optional<Role>`, `UserRoleRepository.existsByIdUserIdAndIdRoleId(UUID, Short): boolean`, `SecurityEventRepository.findByUserIdOrderByCreatedAtDesc(UUID, Pageable): Page<SecurityEvent>`, `RefreshTokenRepository.findByTokenHash(String): Optional<RefreshToken>`.

**Entity:** `User`, `Role` (có `Set<Permission> permissions` qua `@ManyToMany` bảng `role_permissions`), `Permission`, `UserRole` + `UserRoleId` (khóa kép), `SecurityEvent`, `SecurityEventType`, `RefreshToken`. `User` **không** giữ quan hệ JPA tới `UserRole`.

Đổi bất kỳ điều nào ở trên = đổi hợp đồng: báo PM, không tự đổi.

## Verification (evidence bar)
1. `./mvnw -B verify` → `BUILD SUCCESS`, kèm số test (`Tests run: …, Failures: 0, Errors: 0`); `ModuleBoundaryTest` vẫn xanh; 15 test cũ vẫn qua.
2. Test mới: 9 test trong `IdentitySchemaTest`, 7 test trong `IdentityRepositoryTest` (tên ở test-cases).
3. Hành vi thật: khởi động `./mvnw spring-boot:run` (profile `dev`) với Postgres thật; dùng `psql` chứng minh 7 bảng và dữ liệu seed; `GET /actuator/health` trả `UP`.
4. `02-identity-data-model.md` khớp từng cột với migration.
5. Mọi class và method mới có Javadoc tiếng Việt.
6. Máy dev là macOS: kiểm tra Docker đang chạy, Java 21, cổng 8081 trống trước khi build (ghi chú "Windows" trong `01-overview.md` đã cũ).

QA: backend chưa có endpoint, nên `qa` kiểm bằng truy vấn DB thật theo `test-cases.md` (không có HTTP để gọi).

## Outcome
- Files changed (`backend/`): `src/main/resources/db/migration/V2__identity_rbac.sql` (7 bảng + seed 3 vai trò, 11 quyền, 17 dòng `role_permissions`); `src/main/java/com/shopsphere/identity/domain/` (`User`, `Role`, `Permission`, `UserRole`, `UserRoleId`, `SecurityEvent`, `SecurityEventType`, `RefreshToken`); `.../identity/repository/` (6 repository); tests `IdentitySchemaTest` (9) và `IdentityRepositoryTest` (7); `documents/architecture/02-identity-data-model.md`. PM sửa tài liệu: `coding-conventions.md`, `01-overview.md`, ADR 0006/0007, agents/AGENTS.md (đường dẫn), `CANDIDATES.md`.
- Verified via (agent): `sh ./mvnw -B verify` → BUILD SUCCESS; Tests run 31, Failures 0, Errors 0, Skipped 0 (15 cũ + 16 mới); TDD thấy fail trước (schema test 3 failures + 6 errors; repository test lỗi biên dịch); Flyway "now at version v2"; psql: 7 bảng, 3 vai trò, 11 quyền, ADMIN 11 / STAFF 6 / CUSTOMER 0; `GET /actuator/health` → 200 `UP`.
- Verified via (PM, independent): `sh ./mvnw -B -q verify` exit 0; surefire XML 31 test (ModuleBoundaryTest 3, ApplicationIntegrationTest 3, ProductionSecretsGuardTest 5, GlobalExceptionHandlerTest 4, IdentitySchemaTest 9, IdentityRepositoryTest 7), 0 lỗi/skip; V2 đọc trực tiếp khớp mục Contract; Javadoc có trên mọi file mới; tài liệu dữ liệu có ER + 7 mục bảng + seed + 11 sự kiện + ngày cập nhật. PM không tự chạy lại psql (qa đã chạy).
- Evidence: qa dựng Postgres 16 tạm, chạy TC-01..TC-10 và TC-19 bằng SQL thật, TC-11..TC-16 qua test tự động, TC-17/18/20 trực tiếp; 12 case QA tự thêm.
- Docs: `docs/backlog-0024-identity-rbac-foundation/` (use-case, api-design-java-api "không có endpoint", test-cases, qa-report) và `backend/documents/architecture/02-identity-data-model.md`; hàng trong `docs/INDEX.md`.
- QA: **PASS** — 20 passed / 0 failed / 0 blocked; [qa-report](../docs/backlog-0024-identity-rbac-foundation/qa-report.md) (evidence text trong `qa-evidence/`).
- Contract: không đổi so với ticket, ngoài 2 chỉ mục FK thêm (`ix_user_roles_assigned_by`, `ix_refresh_tokens_user_id`, theo quy ước "index mọi FK"); PM chấp nhận.
- **Rulings (PM, Owner có thể đổi):**
  1. Không tạo branch, không commit: repo quy ước Owner tự commit. Cost nếu sai: Owner tự tạo branch trước khi commit.
  2. Chạy `qa` dù Owner nói "không cần reviewer": coi là cổng của quy trình repo, không phải reviewer code. Cost nếu sai: tốn thêm một lượt agent.
  3. QA-06 (FK `assigned_by` không `ON DELETE`): giữ nguyên, ứng dụng không xóa cứng user, tài liệu đã ghi rõ. Cost nếu sai: thêm một migration `ON DELETE SET NULL`.
- Ghi nhận cho các lát sau (QA-01/02/04): DB chấp nhận email có khoảng trắng đầu/cuối, `birth_date` tương lai và `event_type` rỗng, nên lát đăng ký phải trim + lowercase email, validate ngày sinh ở tầng Java. TC-10 (cascade) chỉ kiểm bằng SQL, chưa có test tự động.
- Harness delta: (1) `mvnw` thiếu quyền thực thi trên macOS → `chmod +x backend/mvnw` hoặc chạy `sh ./mvnw` (đã ghi vào `01-overview.md`); (2) `@DataJpaTest` + `@ServiceConnection` cần `@AutoConfigureTestDatabase(replace = NONE)`; (3) ghi chú máy "Windows" trong tài liệu đã cũ → đã sửa; (4) đường dẫn `../projects/shopsphere/...` trong agents sai so với bố cục thật → đã sửa và đồng bộ; ADR 0002/0005 vẫn lệch (đã đưa vào `CANDIDATES.md`); (5) template test-cases nên có case "xóa dòng tham chiếu tự thân" cho migration có FK tự tham chiếu. Chưa sửa playbook/template cho (2) và (5): ghi ở đây, Owner quyết có đưa vào không.
- **Phase 2 — Lombok (ADR 0008, Owner yêu cầu 2026-12-22):** `pom.xml` thêm Lombok (optional, annotation processor, loại khỏi jar); 7 entity trong `identity/domain` dùng `@Getter`, `@NoArgsConstructor(PROTECTED)`, `@RequiredArgsConstructor` + `@NonNull` (User, RefreshToken); `@ToString(onlyExplicitlyIncluded)` chỉ in id/email/active (User) và id/userId (RefreshToken); `@EqualsAndHashCode` chỉ ở `UserRoleId` (embeddable); không `@Data`, không `@Setter`. Tổng số dòng 7 entity: 547 → 387. Test mới `UserToStringTest` (2 test: `passwordHash` và `tokenHash` không lọt vào `toString`). Chữ ký công khai giữ nguyên; schema không đổi.
  - Verified via (agent): `sh ./mvnw -B verify` BUILD SUCCESS, Tests run 33, Failures 0, Errors 0, Skipped 0 (31 gốc + 2 mới); `GET /actuator/health` = UP trên Postgres 16 thật.
  - Verified via (PM, independent): `sh ./mvnw -B -q verify` exit 0, surefire XML 33 test / 0 lỗi; grep không còn `@Data`/`@Setter`; đọc `User.java`: `passwordHash` ngoài `toString`, Javadoc tiếng Việt đủ.
  - Ruling (PM, chấp nhận lựa chọn của agent): `@NonNull` làm `new User(null, …)` ném NPE ngay ở constructor thay vì lỗi lúc flush — chặt hơn, không test nào bị ảnh hưởng. Ba constructor có tham số nullable (`UserRole`, 2 của `SecurityEvent`) giữ viết tay vì Lombok không bao được. Cost nếu sai: đổi lại sang constructor viết tay.
  - Lưu ý: IDE cần bật annotation processing và plugin Lombok (README backend chưa nhắc); `@Setter` sẽ thêm từng trường khi có use case (`failedLoginCount`, `lockedUntil`, `revokedAt`…). QA (20/20) chạy trước refactor; refactor không đổi schema nên không chạy lại qa, test tự động của `IdentitySchemaTest`/`IdentityRepositoryTest` (16) vẫn xanh trên Postgres thật.
- **Phase 3 — entity base dùng chung (Owner yêu cầu 2026-12-22):** thêm `common/persistence/CreatedAtEntity` (`createdAt`, đặt ở `@PrePersist`, `updatable=false`) và `AuditableEntity extends CreatedAtEntity` (thêm `updatedAt`, bằng `createdAt` lúc tạo, đổi ở `@PreUpdate`). `User` → `AuditableEntity`; `SecurityEvent`, `RefreshToken` → `CreatedAtEntity` (hai bảng này không có `updated_at` nên không dùng `AuditableEntity`; schema không đổi). Không đưa `id` vào base (mỗi bảng khác kiểu khóa); `UserRole.assignedAt` giữ riêng. Số dòng: User 93→82, SecurityEvent 74→72, RefreshToken 60→59. Quy ước mới ở `coding-conventions.md` ("Entity dùng chung").
  - Verified via (agent): `sh ./mvnw -B verify` BUILD SUCCESS, Tests run 36, Failures 0, Errors 0 (33 + 3 `BaseEntityTimestampTest`, thấy fail trước khi code); `GET /actuator/health` = UP trên Postgres 16 thật; `ModuleBoundaryTest` không cần nới luật.
  - Verified via (PM, independent): `sh ./mvnw -B -q verify` exit 0, surefire XML 36 test / 0 lỗi / 0 skip; đọc hai lớp base và grep `identity/domain`: không còn trường `createdAt`/`updatedAt` lặp trong entity; cổng 8081 trống, không còn container.
  - Ruling (PM, chấp nhận): `CreatedAtEntity` có thêm constructor `protected CreatedAtEntity(Instant)` để `SecurityEvent` đặt sẵn mốc (test phân trang cần kiểm soát thứ tự). Cost nếu sai: bỏ constructor và để test dùng reflection.
  - Thay đổi hành vi nhỏ cần nhớ cho các lát sau: `createdAt`/`updatedAt` của `User` và `RefreshToken` là `null` cho đến khi lưu lần đầu (trước đây gán `Instant.now()` lúc `new`). Code nghiệp vụ không được đọc hai getter này trước khi `save`.

## Phase 4 — Chỉnh theo "Identity & Access Database Design v1.0" (Owner yêu cầu 2026-12-22)

**Contract hiện hành:** `management/decisions/ShopSphere_Identity_Access_Database_Design_v1.0.md` (mục 5–9) + [ADR 0009](../decisions/0009-adopt-identity-access-design-v1.md) (giải các điểm mở và lựa chọn DDL). Ticket đã đóng ở Phase 1–3 nên Outcome ở trên là lịch sử; kết quả của Phase 4 điền ở cuối mục này.

**Việc của java-api (làm TDD, không đổi ngoài phạm vi):**
1. **Viết lại `V2__identity_rbac.sql` tại chỗ** (chưa commit/chưa áp dụng ngoài DB tạm): 6 bảng UUID, soft delete, partial unique, 4 FK nội bộ, check constraint, index theo ADR 0009; seed 3 vai trò hệ thống, 12 quyền `resource:action`, ma trận `CUSTOMER` 3 / `STAFF` 3 / `ADMIN` 12 (mục 3.3 của tài liệu + ADR 0009 điểm 7). Bỏ `refresh_tokens`.
2. **Entity** theo schema mới (Lombok, ADR 0008): bỏ `RefreshToken`, `UserRoleId`; `User` đổi sang `username`, `status`, `failedLoginAttempts`, `passwordChangedAt`, `deletedAt` (bỏ họ tên/điện thoại/giới tính/ngày sinh/`active`); `Role`, `Permission` thêm `name`, `resource`/`action`, `isSystem`, `isAssignable`, `deletedAt`; `UserRole`, `RolePermission` (mới) có UUID riêng và `deletedAt`; `SecurityEvent` đổi `detail` → `metadata`, thêm `result`, `description`; `SecurityEventType` còn 10 giá trị của tài liệu. **Thiết kế lại lớp base** (`common/persistence`): giờ mọi bảng có `id` UUID nên đưa `id` vào base; thêm xử lý `deletedAt` cho các bảng xóa mềm; chỉ dùng lớp cha khớp cột bảng, **không thêm cột nào ngoài tài liệu**; báo cáo cách tổ chức và lý do.
3. **Repository:** `UserRepository` tìm theo email/username không phân biệt hoa thường, **chỉ bản ghi chưa xóa**; `RoleRepository.findByCode...`; `PermissionRepository` trả mã quyền hiệu lực của user theo chuỗi `user_roles → roles → role_permissions → permissions`, **lọc `deleted_at IS NULL` ở cả 4 bảng và ở user, viết rõ trong câu truy vấn**; `UserRoleRepository`/`RolePermissionRepository` kiểm tra mapping hiệu lực; `SecurityEventRepository.findByUserId...`. Bỏ `RefreshTokenRepository`.
4. **Cấu hình:** `hibernate.jdbc.time_zone=UTC` (mục 2 của tài liệu).
5. **Test:** viết lại `IdentitySchemaTest`/`IdentityRepositoryTest`/`BaseEntityTimestampTest`/`UserToStringTest` theo `test-cases.md` (34 TC; ghi rõ TC nào kiểm bằng test tự động, TC nào chỉ bằng SQL).
6. **Tài liệu:** viết lại `backend/documents/architecture/02-identity-data-model.md` (6 bảng, ER, ma trận, sự kiện, quy tắc, ngày cập nhật); cập nhật `use-case.md`, `api-design-java-api.md` trong `docs/backlog-0024-identity-rbac-foundation/`; sửa `01-overview.md` (phần Auth: quyền `resource:action`, 6 bảng).
7. **Enum cho hằng số (Owner yêu cầu 2026-12-22, quy ước mới trong `coding-conventions.md`):** `UserStatus` (`ACTIVE`, `LOCKED`, `DISABLED`), `SecurityEventResult` (`SUCCESS`, `FAILURE`), `SecurityEventType` (10 giá trị của tài liệu), `SystemRole` (`CUSTOMER`, `STAFF`, `ADMIN`) và `PermissionCode` (12 mã `resource:action`, có `getCode()`, `getResource()`, `getAction()`). Entity dùng `@Enumerated(EnumType.STRING)` cho `status`, `result`, `eventType`; test chứng minh giá trị lưu trong DB đúng chuỗi mong đợi và mọi giá trị enum khớp check constraint/seed (ví dụ mọi `PermissionCode` có đúng một dòng trong `permissions`, mọi `SystemRole` có dòng trong `roles`). `Role.code`/`Permission.code` vẫn là `String` vì vai trò/quyền có thể tạo động; không đụng chạm lẫn nhau, nhưng cung cấp so sánh an toàn với enum. Annotation `@PreAuthorize` cần hằng chuỗi compile-time: nếu cần, thêm lớp hằng `String` sinh từ cùng nguồn và có test đảm bảo khớp enum, hoặc để lát phân quyền làm (nêu lựa chọn trong báo cáo).
8. Không thêm endpoint/JWT/SecurityConfig; không đụng `V1`.

**Verification:** như trên (`sh ./mvnw -B verify` với số test, `psql` trên Postgres thật, `/actuator/health` UP, đối chiếu tài liệu với migration) + `qa` chạy lại toàn bộ `test-cases.md` mới. PM kiểm độc lập.

### Outcome (Phase 4)
- Files changed (`backend/`): `V2__identity_rbac.sql` viết lại tại chỗ (6 bảng UUID, xóa mềm, partial unique, 4 FK nội bộ, check constraint, seed 3 vai trò + 12 quyền + ma trận 3/3/12); `common/persistence`: `BaseEntity`, `CreatedAtEntity`, `AuditableEntity`, `SoftDeletableEntity`, `SoftDeletableAuditableEntity`; `identity/domain`: `User`, `Role`, `Permission`, `UserRole`, `RolePermission` (mới), `SecurityEvent` + enum `UserStatus`, `SecurityEventResult`, `SecurityEventType` (10 giá trị), `SystemRole`, `PermissionCode` (12 mã); 6 repository (bỏ `RefreshTokenRepository`); đã xóa `RefreshToken`, `UserRoleId`; `application.yml` thêm `hibernate.jdbc.time_zone: UTC`; tài liệu `02-identity-data-model.md` viết lại, `01-overview.md` (Auth), `use-case.md`, `api-design-java-api.md`.
- Verified via (agent): `sh ./mvnw -B verify` BUILD SUCCESS, **Tests run 61**, Failures 0, Errors 0, Skipped 0 (36 → 61); TDD thấy fail trước (schema test mới: 8 failures + 11 errors với V2 cũ); psql trên Postgres 16: 6 bảng, 3 vai trò `is_system`, 12 quyền, ADMIN 12 / CUSTOMER 3 / STAFF 3, đúng 4 FK nội bộ; Flyway v1+v2 success; Hibernate `validate` qua; `/actuator/health` = UP.
- Verified via (PM, independent): `sh ./mvnw -B -q verify` exit 0, 61 test thật (một báo cáo surefire cũ của `BaseEntityTimestampTest` còn sót trong `target/` làm số đếm ban đầu thành 64; file test đã xóa); đọc V2 khớp thiết kế v1.0 và ADR 0009; không có `@Data`, `@EqualsAndHashCode`, `@SQLRestriction`, `ORDINAL`; `@Enumerated(EnumType.STRING)` ở `User.status`, `SecurityEvent.result/eventType`; `PermissionCode` có `getCode()` ổn định; `findEffectiveCodesByUserId` là JPQL lọc `deleted_at IS NULL` ở cả 5 chỗ; cổng 8081 trống, không còn container.
- Evidence: qa dựng Postgres 16 tạm, chạy TC-01..17/28/32/33 bằng SQL thật, dựng lại truy vấn quyền hiệu lực bằng SQL cho TC-21..23, đối chiếu 51/51 cột và 16/16 chỉ mục/constraint với tài liệu (TC-29), kiểm Javadoc 28 file (TC-30), `clean verify` 61 test (TC-26).
- Docs: `docs/backlog-0024-identity-rbac-foundation/` (use-case, api-design-java-api "không có endpoint", test-cases 34 TC, qa-report mới) và `backend/documents/architecture/02-identity-data-model.md`.
- QA: **PASS** — 34 passed / 0 failed / 0 blocked, thêm 15 case QA-NN không có case nào fail; [qa-report](../docs/backlog-0024-identity-rbac-foundation/qa-report.md) (evidence text trong `qa-evidence/`).
- Rulings (PM, Owner có thể đổi): (1) viết lại `V2` tại chỗ thay vì thêm `V3` — cost nếu sai: dev nào đã chạy `V2` cũ phải xóa DB dev (checksum Flyway); (2) mặc định cho 7 điểm mở của tài liệu v1.0 (ADR 0009), đáng kể nhất là ADMIN được cấp cả 12 quyền và cho phép tái dùng email/username sau soft delete — cost nếu sai: thêm migration; (3) giữ `Role` không có `@ManyToMany` tới `Permission` (join table có xóa mềm) — cost nếu sai: đổi mô hình entity, schema không đổi; (4) lớp base chia hai nhánh để entity không mang cột thừa, chấp nhận lặp `deletedAt` ở hai lớp; (5) vẫn chạy `qa` dù Owner nói không cần reviewer, vì là cổng của quy trình repo.
- Quan sát của QA cho các lát sau (không phải lỗi): DB không chặn username rỗng, email có khoảng trắng đầu/cuối, `assigned_by` trùng chính user, `LOCKED` không có `locked_until`, `event_type` rỗng hoặc lạ → service phải validate; `roles.code`/`permissions.code` phân biệt hoa thường (`admin` và `ADMIN` cùng tồn tại được); `findEffectiveCodesByUserId` chưa lọc `users.status` (việc của lát đăng nhập); 6 file `package-info.java` còn tiếng Anh (có từ ticket 0001).
- **Chờ Owner quyết (trong `decisions/CANDIDATES.md`):** hồ sơ khách hàng (họ tên, SĐT…) nằm ở đâu; `username` do ai nhập; xác nhận chính sách tái dùng username/email và ngưỡng khóa; sự kiện `REGISTERED`; cách tạo `ADMIN` đầu tiên (trước lát 8); lệch ADR 0002/0005 với bố cục repo.
- Harness delta: (1) test Postgres bị abort transaction khi vi phạm constraint → test "từ chối" phải chạy `@SpringBootTest` không transactional có dọn dữ liệu, test dùng rollback chỉ cho truy vấn đọc (chưa đưa vào `coding-conventions.md`; ghi ở đây, Owner quyết); (2) báo cáo surefire cũ trong `target/` làm sai số đếm test → đếm từ log Maven hoặc `clean verify`, nên nhắc vào checklist nghiệm thu; (3) khi Owner đưa tài liệu thiết kế gốc, ghi nó thành ADR "adopt" kèm bảng giải các điểm mở (ADR 0009) trước khi giao agent sửa code; (4) cần xác định `package-info.java` có thuộc quy ước Javadoc tiếng Việt hay không.


