# Identity RBAC — Nền tảng (lát cắt 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.
>
> **Quy tắc của workspace này (AGENTS.md):** PM **không viết code triển khai**. Task 1–4 là tài liệu/board do PM làm. Task 5 giao cho agent `java-api` qua file ticket. **Không có bước commit**: Owner tự commit (lane "Awaiting Owner").

**Goal:** Đặt quy ước và quyết định (comment tiếng Việt, RBAC), rồi dựng nền dữ liệu RBAC của module `identity` (migration + entity + repository + tài liệu mô hình dữ liệu), chưa có endpoint.

**Architecture:** Flyway `V2` tạo 7 bảng trong schema `identity` và seed vai trò/quyền. Entity JPA trong `identity/domain`, repository trong `identity/repository`. Quan hệ JPA chỉ nằm trong nội bộ module `identity`. Tài liệu `02-identity-data-model.md` viết từ migration thật.

**Tech Stack:** Java 21, Spring Boot 3.5.16, Spring Data JPA, PostgreSQL 16, Flyway, JUnit 5 + Testcontainers, ArchUnit (đã có).

**Spec:** `management/docs/superpowers/specs/2026-12-22-identity-rbac-design.md`

**Phạm vi plan này:** mục 5, 6, 9 và lát cắt 1 của spec. Lát cắt 2–10 (đăng ký, đăng nhập, …) mỗi lát có plan riêng sau khi lát 1 xong, vì mỗi lát phụ thuộc kết quả lát trước.

## Global Constraints

- Schema `identity`, đã tạo ở `V1__create_module_schemas.sql`. Migration mới là `V2__identity_rbac.sql`. Không sửa `V1`.
- `ddl-auto=validate`; Flyway là nguồn sự thật của schema.
- Module chỉ lộ ra ngoài qua package `api`; không FK chéo schema; `ModuleBoundaryTest` phải xanh.
- Entity JPA không bao giờ ra khỏi `service` (đã là luật trong `coding-conventions.md`).
- Javadoc tiếng Việt ngắn gọn cho **mỗi class và method**, nêu vai trò và lý do; comment inline chỉ ở chỗ khó; tên class/method/biến tiếng Anh.
- 3 vai trò seed: `CUSTOMER`, `STAFF`, `ADMIN`. 11 quyền seed: `dashboard.view`, `products.view`, `products.manage`, `categories.manage`, `inventory.view`, `inventory.adjust`, `orders.view`, `orders.manage`, `fulfilment.manage`, `staff.view`, `staff.manage`.
- Seed `role_permissions`: `ADMIN` = cả 11. `STAFF` = `dashboard.view`, `products.view`, `inventory.view`, `orders.view`, `orders.manage`, `fulfilment.manage` (6). `CUSTOMER` = rỗng.
- Cổng backend `:8081`. Lỗi trả về `{ code, message, details }`.

## Review Focus

Các đầu vào/điều kiện spec ngụ ý nhưng dễ bị bỏ sót, mỗi dòng có test ở Task 5:

1. Email trùng khác hoa/thường (`A@x.com` vs `a@x.com`) phải bị DB từ chối.
2. Xóa một người dùng không được làm mất nhật ký bảo mật của họ (`user_id` thành rỗng, dòng sự kiện còn).
3. Gán cùng một vai trò cho cùng một người hai lần phải bị DB từ chối.
4. Vai trò `CUSTOMER` không có quyền nào: truy vấn trả về tập rỗng, không phải `null`, không lỗi.
5. DB tự chặn dữ liệu sai (số điện thoại không phải 10 chữ số bắt đầu bằng 0; `gender` ngoài `MALE/FEMALE/OTHER`), không chỉ dựa vào validation ở tầng Java.

**Câu hỏi mở (không có test ở lát này):** sau `V2` chưa có tài khoản `ADMIN` nào, nên chưa ai quản trị được. Đề xuất: lát 8 thêm bước tạo `ADMIN` đầu tiên từ biến môi trường (`ADMIN_BOOTSTRAP_EMAIL`, `ADMIN_BOOTSTRAP_PASSWORD`), chỉ chạy khi chưa có `ADMIN`. Cần Owner chốt trước lát 8.

---

### Task 1: ADR 0006 — quy ước comment + sửa `coding-conventions.md`

**Files:**
- Create: `management/decisions/0006-vietnamese-javadoc-comment-convention.md` (theo `templates/adr.md`)
- Modify: `backend/documents/coding-conventions.md` (dòng **Comments**, thêm dòng **Data model docs**)
- Modify: `management/decisions/README.md` (hàng mới trong bảng Index)

**Interfaces:**
- Produces: quy ước mà agent `java-api` đọc ở Task 5.

- [ ] **Step 1: Viết ADR 0006** (Status `Accepted`, Date `2026-12-22`). Quyết định: mỗi class/method có Javadoc tiếng Việt ngắn gọn nêu vai trò và lý do; comment inline chỉ ở chỗ khó (JWT, transaction, validation, kiểm tra quyền); tên giữ tiếng Anh; không kể lịch sử ticket trong code. Phương án bị loại: giữ "why not what" (không đủ cho mục tiêu học tập); comment dày giải thích khái niệm Spring (code rối).
- [ ] **Step 2: Thay dòng `Comments`** trong `coding-conventions.md` bằng quy ước trên. Thêm dòng: `Data model docs: bảng của một module có tài liệu mô hình dữ liệu riêng trong documents/architecture/; mọi migration đổi bảng phải cập nhật tài liệu đó trong cùng thay đổi, kèm dòng "Cập nhật lần cuối".`
- [ ] **Step 3: Thêm hàng 0006 vào bảng Index** của `decisions/README.md`.
- [ ] **Step 4: Kiểm tra:** `grep -n "Comments\|Data model docs" backend/documents/coding-conventions.md` thấy đúng hai dòng mới; `grep -n 0006 management/decisions/README.md` thấy 1 hàng.

### Task 2: ADR 0007 — RBAC chuẩn + sửa `01-overview.md`

**Files:**
- Create: `management/decisions/0007-rbac-standard-model.md`
- Modify: `backend/documents/architecture/01-overview.md` (mục **Auth**, thêm dòng trỏ tới `02-identity-data-model.md`, cập nhật dòng "Last updated")
- Modify: `management/decisions/README.md` (hàng 0007), `management/decisions/CANDIDATES.md`

**Interfaces:**
- Produces: tên các bảng và 3 vai trò làm luật cho Task 5; mục "frontend cần chỉnh" làm đầu vào cho ticket frontend sau này.

- [ ] **Step 1: Viết ADR 0007** (Accepted, 2026-12-22): RBAC chuẩn gồm `users`, `roles`, `permissions`, `role_permissions`, `user_roles`, cộng `user_security_events` và `refresh_tokens`. Quyền gắn vào vai trò, người dùng chỉ được gán vai trò. Phương án loại: quyền riêng từng người (`user_permissions`, hai cơ chế chồng nhau), vai trò trong enum (không còn là RBAC). Hệ quả: frontend ticket 0023 phải đổi từ "chỉnh quyền từng nhân viên" sang "đổi vai trò nhân viên + quản lý vai trò"; ghi rõ đây là thay đổi hợp đồng cần ticket riêng.
- [ ] **Step 2: Sửa mục Auth của `01-overview.md`:** đổi "Roles: CUSTOMER, ADMIN" thành 3 vai trò (`CUSTOMER`, `STAFF`, `ADMIN`) + quyền trong DB, token chỉ chứa `userId` và vai trò, quyền nạp từ DB mỗi request; thêm một dòng "Mô hình dữ liệu identity: xem `02-identity-data-model.md`"; cập nhật dòng "Last updated: 2026-12-22".
- [ ] **Step 3: Thêm hàng 0007 vào Index; thêm vào `CANDIDATES.md`** hai mục: "Đổi frontend 0023 theo RBAC chuẩn (hợp đồng đổi)" và "Tạo ADMIN đầu tiên bằng biến môi trường (chốt trước lát 8)".
- [ ] **Step 4: Kiểm tra:** `grep -n "STAFF" backend/documents/architecture/01-overview.md` thấy vai trò mới; `grep -n "02-identity-data-model" backend/documents/architecture/01-overview.md` thấy liên kết.

### Task 3: Sửa đường dẫn trong định nghĩa agent và đồng bộ

**Files:**
- Modify: `management/AGENTS.md`, `management/agents/java-api.md`, `management/agents/app.md`, `management/agents/ops.md`, `management/agents/qa.md` (chỉ các chỗ có `projects/shopsphere/`)
- Regenerate: `.claude/`, `.codex/`, `.agents/` bằng script (không sửa tay)

**Interfaces:**
- Consumes: thư mục thật là `shopsphere/backend`, `shopsphere/frontend`, `shopsphere/infrastructure` (cùng cấp với `management/`). Đường dẫn từ `management/` là `../backend`, `../frontend`, `../infrastructure`.

- [ ] **Step 1: Liệt kê chỗ cần sửa:** `grep -rn "projects/shopsphere" AGENTS.md agents/ templates/ skills/ pm-playbook.md`. Ghi lại số dòng.
- [ ] **Step 2: Thay `../projects/shopsphere/` bằng `../` và `projects/shopsphere/` bằng đường dẫn tương ứng** trong các file nguồn tìm được. Với `ADR 0002` (đã Accepted) không sửa; nếu nó mô tả bố cục cũ thì thêm một dòng "Lưu ý 2026-12-22: thư mục thực tế nằm cùng cấp với `management/`" vào cuối thay vì viết lại.
- [ ] **Step 3: Chạy** `node scripts/sync-agents.mjs` rồi `node scripts/sync-agents.mjs --check`. Expected: lệnh thứ hai thoát mã 0.
- [ ] **Step 4: Kiểm tra:** `grep -rn "projects/shopsphere" AGENTS.md agents/` không còn kết quả; `git status` chỉ hiện file nguồn và file sinh ra tương ứng.

### Task 4: Mở ticket 0024 cho lát cắt 1 (dùng skill `ticket-new`)

**Files:**
- Create: `management/backlog/0024-identity-rbac-foundation.md`
- Modify: `management/backlog/STATUS.md` (lane Open, thêm epic "ShopSphere Identity & RBAC")

**Interfaces:**
- Consumes: ID kế tiếp lấy từ thư mục (`ls backlog | grep -E '^[0-9]{4}' | sort | tail -1` → 0023, nên là 0024), không lấy từ STATUS.
- Produces: file ticket là spec cho Task 5; `Doc tier: Full`; `Agents: java-api`.

- [ ] **Step 1: Gọi skill `ticket-new`.** Search-before-open: không có ticket backend nào trùng; gắn vào epic mới "ShopSphere Identity & RBAC" (lát 1–10 của spec là các phase).
- [ ] **Step 2: Điền ticket** với nội dung ở Task 5 (Interfaces + Tests), liên kết tới spec và hai ADR, "Out of scope: mọi endpoint, JWT, frontend", yêu cầu đọc `backend/documents/` trước. Nêu rõ **Doc tier: Full**, tài liệu cần có: `use-case.md` (ngắn), `api-design-java-api.md` ghi "không có endpoint ở lát này" kèm mô hình dữ liệu, và `02-identity-data-model.md`.
- [ ] **Step 3: Cập nhật `STATUS.md`:** thêm 0024 vào lane Open và vào bảng epic mới.
- [ ] **Step 4: Kiểm tra:** `ls backlog | grep 0024` có đúng 1 file; `grep -n 0024 backlog/STATUS.md` có 2 chỗ.

### Task 5: Giao `java-api` dựng nền RBAC (migration, entity, repository, tài liệu)

**Files (do agent `java-api` tạo, trong `backend/`):**
- Create: `src/main/resources/db/migration/V2__identity_rbac.sql`
- Create: `src/main/java/com/shopsphere/identity/domain/{User,Role,Permission,UserRole,UserRoleId,SecurityEvent,SecurityEventType,RefreshToken}.java`
- Create: `src/main/java/com/shopsphere/identity/repository/{UserRepository,RoleRepository,PermissionRepository,UserRoleRepository,SecurityEventRepository,RefreshTokenRepository}.java`
- Create: `documents/architecture/02-identity-data-model.md`
- Test: `src/test/java/com/shopsphere/identity/IdentitySchemaTest.java`, `src/test/java/com/shopsphere/identity/repository/IdentityRepositoryTest.java`
- Docs: `management/docs/backlog-0024-identity-rbac-foundation/{use-case.md,api-design-java-api.md}` và hàng trong `docs/INDEX.md`

**Interfaces (hợp đồng dữ liệu, mọi bảng trong schema `identity`):**
- `users(id uuid pk default gen_random_uuid(), email varchar(255) not null, password_hash varchar(100) not null, full_name varchar(150) not null, phone varchar(10) not null check (phone ~ '^0[0-9]{9}$'), gender varchar(10) null check (gender in ('MALE','FEMALE','OTHER')), birth_date date null, active boolean not null default true, failed_login_count int not null default 0, locked_until timestamptz null, last_login_at timestamptz null, created_at timestamptz not null default now(), updated_at timestamptz not null default now())` + unique index `ux_users_email_lower` trên `lower(email)`.
- `roles(id smallint pk generated always as identity, code varchar(30) not null unique, description varchar(255) not null)`; `permissions(id smallint pk generated always as identity, code varchar(60) not null unique, description varchar(255) not null)`.
- `role_permissions(role_id, permission_id)` khóa chính kép, FK `on delete cascade`, chỉ mục trên `permission_id`.
- `user_roles(user_id uuid, role_id smallint, assigned_by uuid null fk users, assigned_at timestamptz not null default now())` khóa chính `(user_id, role_id)`, FK `user_id on delete cascade`, chỉ mục trên `role_id`.
- `user_security_events(id bigint pk generated always as identity, user_id uuid null fk users on delete set null, event_type varchar(40) not null, actor_user_id uuid null, ip_address varchar(45) null, user_agent varchar(255) null, detail jsonb not null default '{}', created_at timestamptz not null default now())`, chỉ mục `(user_id, created_at desc)`. 11 giá trị `SecurityEventType` như mục 5 của spec.
- `refresh_tokens(id uuid pk, user_id uuid not null fk users on delete cascade, token_hash varchar(64) not null unique, expires_at timestamptz not null, revoked_at timestamptz null, replaced_by uuid null, created_at timestamptz not null default now())`.
- Repository (Spring Data): `UserRepository.findByEmailIgnoreCase(String): Optional<User>`; `UserRepository.existsByEmailIgnoreCase(String): boolean`; `PermissionRepository.findCodesByUserId(UUID): Set<String>` (truy vấn qua `user_roles` → `role_permissions` → `permissions`, trả `Set` rỗng khi không có); `RoleRepository.findByCode(String): Optional<Role>`; `UserRoleRepository.existsByIdUserIdAndIdRoleId(UUID, Short): boolean`; `SecurityEventRepository.findByUserIdOrderByCreatedAtDesc(UUID, Pageable): Page<SecurityEvent>`; `RefreshTokenRepository.findByTokenHash(String): Optional<RefreshToken>`.
- `Role` có `Set<Permission> permissions` qua `@ManyToMany` bảng `role_permissions`. `User` **không** giữ quan hệ JPA tới `UserRole` (truy vấn qua `UserRoleRepository`) để tránh nạp thừa.

- [ ] **Step 1: Kiểm tra môi trường trước khi giao:** Docker đang chạy (Testcontainers cần), `java -version` là 21, `lsof -i :8081` trống. Báo lại cho agent nếu máy khác ghi chú Windows trong `01-overview.md`.
- [ ] **Step 2: Giao việc** cho agent `java-api` bằng đường dẫn `management/backlog/0024-identity-rbac-foundation.md`, nhắc đọc `backend/documents/` trước và tuân quy ước comment mới (ADR 0006).
- [ ] **Step 3: Agent viết test thất bại trước** trong `IdentitySchemaTest` (chạy Postgres thật bằng Testcontainers, mẫu như `ApplicationIntegrationTest`), các tên test:
  - `createsAllSevenIdentityTables`
  - `seedsThreeRoles` (đúng `CUSTOMER`, `STAFF`, `ADMIN`)
  - `seedsElevenPermissions`
  - `seedsRolePermissionMatrix` (ADMIN 11, STAFF 6 đúng danh sách ở Global Constraints, CUSTOMER 0)
  - `rejectsDuplicateEmailIgnoringCase` (Review Focus 1)
  - `keepsSecurityEventsWhenUserDeleted` (Review Focus 2: `user_id` thành `null`, dòng còn)
  - `rejectsAssigningSameRoleTwice` (Review Focus 3)
  - `rejectsPhoneNotTenDigitsStartingWithZero` và `rejectsUnknownGender` (Review Focus 5)
- [ ] **Step 4: Chạy test, xác nhận thất bại vì chưa có bảng:** `./mvnw -B test -Dtest=IdentitySchemaTest`. Expected: FAIL (bảng chưa tồn tại).
- [ ] **Step 5: Agent viết `V2__identity_rbac.sql`** đúng hợp đồng trên, kèm dữ liệu seed. Chạy lại `IdentitySchemaTest`. Expected: PASS.
- [ ] **Step 6: Agent viết test repository thất bại** trong `IdentityRepositoryTest`:
  - `findsUserByEmailIgnoringCase`
  - `existsByEmailIgnoringCase`
  - `returnsAdminPermissionCodes` (11 mã)
  - `returnsEmptyPermissionSetForCustomer` (Review Focus 4: `isEmpty()`, không `null`)
  - `unionsPermissionsOfSeveralRoles` (người có STAFF + ADMIN → 11, không trùng)
  - `listsSecurityEventsNewestFirstWithPaging`
  - `findsRefreshTokenByHash`
  Chạy `./mvnw -B test -Dtest=IdentityRepositoryTest`. Expected: FAIL (chưa có entity/repository).
- [ ] **Step 7: Agent viết entity + repository** theo Interfaces, Javadoc tiếng Việt cho mỗi class và method. Chạy lại cả hai lớp test. Expected: PASS.
- [ ] **Step 8: Agent viết `02-identity-data-model.md` từ migration thật** theo mục 5 của spec (sơ đồ ER Mermaid 7 bảng; mỗi bảng: mục đích, bảng cột, khóa/chỉ mục, một dòng ví dụ; ma trận vai trò × quyền; bảng loại sự kiện bảo mật; quy tắc nghiệp vụ; dòng "Cập nhật lần cuối"). Viết `use-case.md`, `api-design-java-api.md` (ghi "không có endpoint" + liên kết tài liệu dữ liệu) và thêm hàng vào `docs/INDEX.md`.
- [ ] **Step 9: Agent chạy** `./mvnw -B verify`. Expected: `BUILD SUCCESS`, `ModuleBoundaryTest` vẫn xanh, test mới đều qua; báo số test theo `response-format.md`. Hành vi thật: khởi động `./mvnw spring-boot:run` với Postgres thật, kiểm tra bằng `psql` rằng 7 bảng và dữ liệu seed tồn tại, `GET /actuator/health` trả `UP`.
- [ ] **Step 10: PM kiểm độc lập:** chạy lại `./mvnw -B -q verify` (exit 0), đọc surefire XML lấy số test, đối chiếu từng cột trong `02-identity-data-model.md` với `V2__identity_rbac.sql`, kiểm tra Javadoc có trên mọi class/method mới (`grep -L "/\*\*"` trên các file mới).
- [ ] **Step 11: Đóng ticket bằng skill `ticket-close`:** điền Outcome (số test, kết quả verify của agent và của PM), harness-delta, chuyển 0024 sang lane Awaiting Owner. Báo Owner đọc code và tài liệu, rồi tự commit.

---

## Self-review

- **Spec coverage:** mục 5 (7 bảng, seed, tài liệu dữ liệu) → Task 5; mục 6 (comment) → Task 1 và ràng buộc ở Task 5; mục 8 quyết định 5 (seed quan hệ manage→view) → Global Constraints + test ma trận; mục 9 (ADR, sửa quy ước, đường dẫn, mở ticket) → Task 1–4. Mục 7 lát cắt 2–10 và mục 8 quyết định 1–4, 6–8 thuộc các plan sau (nêu ở "Phạm vi").
- **Nhất quán tên:** tên bảng, cột, lớp, phương thức giữ nguyên giữa Interfaces và các test.
- **Còn mở:** việc tạo `ADMIN` đầu tiên, ghi ở Review Focus và `CANDIDATES.md`.
