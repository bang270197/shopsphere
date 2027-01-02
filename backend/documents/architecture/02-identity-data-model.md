# Mô hình dữ liệu — module `identity`

Nguồn sự thật: migration `src/main/resources/db/migration/V2__identity_rbac.sql`, `V3__identity_refresh_tokens.sql`, `V4__identity_user_unique_never_reused.sql` và `V5__identity_user_delete_permission.sql` (tickets [0024](../../../management/backlog/0024-identity-rbac-foundation.md), [0025](../../../management/backlog/0025-identity-entity-finalization.md) và [0026](../../../management/backlog/0026-identity-security-principles-entities.md) và [0027](../../../management/backlog/0027-api-foundation-envelope-errorcode.md), ADR [0009](../../../management/decisions/0009-adopt-identity-access-design-v1.md), [0015](../../../management/decisions/0015-register-api-contract-and-api-conventions.md), [0011](../../../management/decisions/0011-customer-profile-columns-stay-in-users.md) và [0013](../../../management/decisions/0013-identity-security-principles.md)), theo thiết kế gốc [`ShopSphere_Identity_Access_Database_Design_v1.0.md`](../../../management/decisions/ShopSphere_Identity_Access_Database_Design_v1.0.md). Mọi bảng nằm trong schema `identity`. Mọi migration sau này đổi bảng của `identity` **phải cập nhật tài liệu này trong cùng thay đổi**.

**Khác thiết kế gốc v1.0 (mục 5.1 `users`):** theo ADR 0011, bốn cột hồ sơ khách `full_name`, `phone`, `gender`, `birth_date` **ở lại trong `users`** (v1.0 đã bỏ chúng sang một schema `customer` chưa tồn tại); `username` do người dùng nhập; thêm sự kiện `USER_REGISTERED`. Mọi phần khác theo v1.0.

**Khác thiết kế gốc v1.0 (ADR 0015, ticket 0027):** v1.0 mục 8.2 và 11.2 cho **tái dùng** username/email sau xóa mềm (unique có điều kiện). Owner quyết định ngược lại: `users.username` và `users.email` **không bao giờ được tái dùng**, kể cả tài khoản đã xóa mềm, nên `ux_users_username_lower` và `ux_users_email_lower` **không còn điều kiện `WHERE deleted_at IS NULL`** (migration `V4`, tạo lại cùng tên); `username` giảm từ `varchar(100)` còn `varchar(50)`; `SecurityEventType.REGISTERED` đổi tên thành `USER_REGISTERED`. Ứng dụng không hard-delete `User` (ArchUnit canh). Chỉ hai cột này đổi: `roles.code`, `permissions.code`, `user_roles`, `role_permissions` vẫn unique có điều kiện.

**Khác thiết kế gốc v1.0 (ADR 0013, ticket 0026):** v1.0 mục 1.2 không có bảng `refresh_tokens` ("khi thực sự cần"); Owner chọn chiến lược access token 15 phút + refresh token xoay vòng nên **thêm bảng `refresh_tokens`** (migration `V3`, mục 3.7), **mở rộng `SecurityEventType` từ 10 lên 22 loại** (mục 5), **thêm `@SQLRestriction` cho 5 entity xóa mềm** (mục 2) và **cờ quyền chỉ-ADMIN** `PermissionCode.isAdminOnly()` (mục 7). Số khóa ngoại nội bộ từ 4 lên 5 (v1.0 mục 7 cho phép FK nội bộ schema).

Mô hình RBAC: **quyền gắn vào vai trò, người dùng chỉ được gán vai trò**. Quyền hiệu lực của một người = hợp quyền của mọi vai trò họ đang có, tính trên các bản ghi chưa xóa mềm (mục 6).

*Cập nhật lần cuối: 2027-01-02 (ticket 0046: không đổi schema (không V9), `DELETE /roles/{id}` xóa mềm `roles` (tăng `version`) và `role_permissions`, giữ `user_roles`, sự kiện `ROLE_DELETED`; 2026-12-31 ticket 0045: `V8` thêm cột `roles.version` (khóa lạc quan), sự kiện `ROLE_UPDATED` do `PATCH /roles/{id}`; ticket 0044: `V7` thay `ux_roles_code` bằng `uq_roles_code` trên `upper(code)` không lọc xóa mềm, sự kiện `ROLE_CREATED` do `POST /roles`; 2026-12-30 ticket 0043: `V6` thêm quyền `role:read`, ADMIN 14 quyền, `RoleRepository.findAllSummaries` cho `GET /roles`; 2026-12-29 ticket 0042: `V5` thêm quyền `user:delete`, ADMIN 13 quyền, `softDelete` và sự kiện `ACCOUNT_DELETED` do `DELETE /users/{id}`; 2026-12-28 ticket 0040: không đổi schema, `PATCH /users/{id}` thêm hai loại sự kiện `USERNAME_CHANGED`, `EMAIL_CHANGED`, khóa advisory bảo vệ ADMIN cuối; 2026-12-25 ticket 0034: không đổi schema, đổi mật khẩu cập nhật `users` và thu hồi `refresh_tokens`, ghi `PASSWORD_CHANGED`; ticket 0032: không đổi schema, đăng xuất thu hồi `refresh_tokens` hàng loạt và ghi `LOGOUT`; trước đó 2026-12-24 ticket 0031: ghi chú dùng `refresh_tokens`/sự kiện đăng nhập, truy vấn đăng nhập, không đổi schema; trước đó 2026-12-23 ticket 0028: không đổi schema, thêm 2 truy vấn native kiểm trùng gồm cả bản ghi đã xóa mềm và luồng đăng ký ghi 3 bản ghi trong một transaction; trước đó ticket 0027: `V4` — unique `username`/`email` không điều kiện và không tái dùng, `username` `varchar(50)`, `USER_REGISTERED`; trước đó 2026-12-22 ticket 0026: bảng `refresh_tokens` (V3), `@SQLRestriction`, 22 loại sự kiện, quyền chỉ-ADMIN, chiến lược JWT).*

## 1. Sơ đồ quan hệ (ER)

Đường nét liền là khóa ngoại thật (5 cái). `user_security_events` và các cột `assigned_by`, `actor_user_id` chỉ là tham chiếu logic tới `users.id` (không có khóa ngoại).

```mermaid
erDiagram
    users ||--o{ user_roles : "được gán (FK)"
    roles ||--o{ user_roles : "gán cho (FK)"
    roles ||--o{ role_permissions : "chứa (FK)"
    permissions ||--o{ role_permissions : "thuộc (FK)"
    users ||--o{ refresh_tokens : "sở hữu (FK)"
    users ||..o{ user_security_events : "phát sinh (logic, không FK)"

    users {
        uuid id PK
        varchar username "50, unique lower(), không tái dùng"
        varchar email "unique lower(), không tái dùng"
        varchar password_hash
        varchar full_name "NOT NULL"
        varchar phone "NOT NULL, 0 + 9 chữ số, không unique"
        varchar gender "MALE FEMALE OTHER, null được"
        date birth_date "null được"
        varchar status "ACTIVE LOCKED DISABLED"
        int failed_login_attempts
        timestamptz locked_until
        timestamptz password_changed_at
        timestamptz last_login_at
        timestamptz created_at
        timestamptz updated_at
        timestamptz deleted_at
    }
    roles {
        uuid id PK
        varchar code "unique, chưa xóa"
        varchar name
        varchar description
        boolean is_system
        boolean is_assignable
        timestamptz created_at
        timestamptz updated_at
        timestamptz deleted_at
    }
    permissions {
        uuid id PK
        varchar code "unique, chưa xóa"
        varchar name
        varchar resource
        varchar action
        varchar description
        timestamptz created_at
        timestamptz updated_at
        timestamptz deleted_at
    }
    user_roles {
        uuid id PK
        uuid user_id FK
        uuid role_id FK
        timestamptz assigned_at
        uuid assigned_by "logic, không FK"
        timestamptz deleted_at
    }
    role_permissions {
        uuid id PK
        uuid role_id FK
        uuid permission_id FK
        timestamptz assigned_at
        timestamptz deleted_at
    }
    user_security_events {
        uuid id PK
        uuid user_id "logic, có thể null"
        uuid actor_user_id "logic, có thể null"
        varchar event_type
        varchar result "SUCCESS FAILURE"
        varchar ip_address
        varchar user_agent
        varchar description
        jsonb metadata
        timestamptz created_at
    }
    refresh_tokens {
        uuid id PK
        uuid user_id FK
        uuid family_id "chuỗi xoay vòng"
        varchar token_hash "unique, SHA-256 hex 64"
        timestamptz expires_at "check > created_at"
        timestamptz revoked_at
        uuid replaced_by "logic, không FK"
        varchar ip_address
        varchar user_agent
        timestamptz created_at
    }
```

## 2. Quy ước chung

- **Khóa chính:** cả 7 bảng đều `uuid PRIMARY KEY DEFAULT gen_random_uuid()`. Hai bảng nối (`user_roles`, `role_permissions`) có id UUID riêng, không dùng khóa kép.
- **Thời gian:** mọi cột `*_at`, `locked_until` là `timestamptz`; ứng dụng đọc/ghi theo UTC (`spring.jpa.properties.hibernate.jdbc.time_zone=UTC`).
- **Xóa mềm:** `users`, `roles`, `permissions`, `user_roles`, `role_permissions` có `deleted_at`; `NULL` là hiện hành. `user_security_events` chỉ ghi thêm; `refresh_tokens` **không** xóa mềm (thu hồi bằng `revoked_at`). Entity xóa mềm gắn `@SQLRestriction("deleted_at IS NULL")` (ADR 0013): xem mục 2.1.
- **Duy nhất có điều kiện:** unique của `roles.code`, `permissions.code`, `user_roles` và `role_permissions` có `WHERE deleted_at IS NULL`, nên sau xóa mềm dùng lại được giá trị. **Ngoại lệ (ADR 0015, `V4`):** `ux_users_username_lower` và `ux_users_email_lower` **không có điều kiện** nên username/email của tài khoản đã xóa mềm vẫn bị giữ, không ai đăng ký lại được.
- **Khóa ngoại:** đúng 5 FK nội bộ (bảng dưới). `assigned_by`, `actor_user_id`, `user_security_events.user_id` là tham chiếu logic, cố ý không FK.

| Bảng nguồn | Cột | Bảng đích |
|---|---|---|
| `user_roles` | `user_id` | `users.id` |
| `user_roles` | `role_id` | `roles.id` |
| `role_permissions` | `role_id` | `roles.id` |
| `role_permissions` | `permission_id` | `permissions.id` |
| `refresh_tokens` | `user_id` | `users.id` (tên ràng buộc do Postgres đặt: `refresh_tokens_user_id_fkey`) |

### 2.1 Xóa mềm an toàn mặc định (`@SQLRestriction`, ADR 0013 nguyên tắc 5)

- `User`, `Role`, `Permission`, `UserRole`, `RolePermission` đều gắn `@SQLRestriction("deleted_at IS NULL")` (Hibernate `org.hibernate.annotations.SQLRestriction`). Mọi truy vấn qua JPA, kể cả `findById`, `findAll`, `existsById`, `count`, JPQL và derived query, tự thêm điều kiện này nên **bản ghi đã xóa không lọt ra từ các truy vấn gửi xuống DB** nếu quên lọc. Giới hạn cần nhớ: trong **cùng một persistence context**, entity vừa `markDeleted` và đã nằm trong bộ nhớ vẫn được `findById` trả về từ cache cấp 1 cho tới khi `flush()` rồi `clear()` (hoặc transaction kết thúc); service không được dựa vào `findById` để kiểm tra "đã xóa" ngay sau khi xóa trong cùng transaction mà phải dùng chính entity đang giữ (`isDeleted()`).
- `markDeleted` + flush rồi đọc lại (sau `clear()`) thì bản ghi biến mất khỏi JPA, nhưng **vẫn còn vật lý trong DB**. Muốn xem bản ghi đã xóa (lịch sử gán vai trò, kiểm toán) phải dùng truy vấn **native có chủ đích** (`JdbcTemplate`/`@Query(nativeQuery = true)`) kèm comment nêu lý do.
- Truy vấn bảo mật **vẫn lọc tường minh** (không dựa riêng vào annotation): `PermissionRepository.findEffectiveCodesByUserId` lọc `deleted_at IS NULL` ở cả 5 chỗ; các `...AndDeletedAtIsNull` giữ nguyên.
- `RefreshToken` **không** có `@SQLRestriction` và không có `deleted_at`: token đã thu hồi phải còn đọc được để phát hiện dùng lại token đã thay thế.
- Test: `SoftDeleteRestrictionTest` (cả 5 entity), `IdentityRepositoryTest` (quyền hiệu lực vẫn đúng).

## 3. Các bảng

### 3.1 `users`
**Mục đích:** tài khoản đăng nhập dùng chung cho khách và nhân viên (phân biệt bằng vai trò). Chứa hồ sơ khách cơ bản (họ tên, số điện thoại, giới tính, ngày sinh) theo ADR 0011; sổ địa chỉ **chưa** có (ticket riêng sau).

| Cột | Kiểu | Null | Mặc định | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | không | `gen_random_uuid()` | Khóa chính |
| `username` | varchar(50) | không | | Tên đăng nhập (đổi từ 100 xuống 50 bởi `V4`) |
| `email` | varchar(255) | không | | Email |
| `password_hash` | varchar(255) | không | | Mật khẩu đã băm (BCrypt ở lát sau), không bao giờ plaintext |
| `full_name` | varchar(150) | không | | Họ và tên đầy đủ. API đăng ký kiểm 1–150 code point, không rỗng sau khi cắt khoảng trắng Unicode (gồm NBSP), không có ký tự điều khiển (Postgres không nhận NUL trong `text`), surrogate lẻ (UTF-8 đổi thành `?`), U+2028/U+2029 hay ký tự định dạng tàng hình (trừ ZWJ/ZWNJ nối hai ký tự nhìn thấy) |
| `phone` | varchar(10) | không | | Số điện thoại: 10 chữ số, bắt đầu bằng 0; **không unique** |
| `gender` | varchar(10) | có | | Giới tính (enum `Gender`) |
| `birth_date` | date | có | | Ngày sinh |
| `status` | varchar(30) | không | `'ACTIVE'` | Trạng thái tài khoản (enum `UserStatus`) |
| `failed_login_attempts` | int | không | `0` | Số lần đăng nhập sai |
| `locked_until` | timestamptz | có | | Mốc hết khóa tạm thời |
| `password_changed_at` | timestamptz | có | | Lần đổi mật khẩu gần nhất |
| `last_login_at` | timestamptz | có | | Lần đăng nhập thành công gần nhất |
| `created_at` | timestamptz | không | `now()` | Mốc tạo |
| `updated_at` | timestamptz | không | `now()` | Mốc sửa |
| `deleted_at` | timestamptz | có | | Mốc xóa mềm |

**Khóa / chỉ mục / ràng buộc:**
- `ux_users_username_lower` unique `(lower(username))` — **không** điều kiện, không tái dùng sau xóa mềm (`V4`, ADR 0015)
- `ux_users_email_lower` unique `(lower(email))` — **không** điều kiện, không tái dùng sau xóa mềm (`V4`, ADR 0015)
- `ix_users_status` `(status)`
- `ck_users_phone`: `phone ~ '^0[0-9]{9}$'`
- `ck_users_gender`: `gender IN ('MALE','FEMALE','OTHER')` (null vẫn hợp lệ)
- `ck_users_status`: `status IN ('ACTIVE','LOCKED','DISABLED')`
- `ck_users_failed_login_attempts`: `failed_login_attempts >= 0`

**Ví dụ:** `alice` / `a@x.com` / `Nguyễn Thị Alice` / `0912345678` / `FEMALE` / `1990-05-20` / `status = ACTIVE`. Hai tài khoản cùng `phone` vẫn hợp lệ; `phone = 091234567` (9 số) hoặc `1912345678` bị từ chối.  Thêm `ALICE` hoặc `A@X.com` khi `alice` còn hiện hành → bị từ chối. Sau khi `alice` bị xóa mềm thì thêm lại được.

### 3.2 `roles`
**Mục đích:** danh mục vai trò. `code` là định danh ổn định, không phụ thuộc tên hiển thị.

| Cột | Kiểu | Null | Mặc định | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | không | `gen_random_uuid()` | Khóa chính |
| `code` | varchar(50) | không | | Mã vai trò, ví dụ `ADMIN` |
| `name` | varchar(100) | không | | Tên hiển thị |
| `description` | varchar(255) | có | | Mô tả |
| `is_system` | boolean | không | `false` | Vai trò hệ thống (không được xóa/đổi mã; bảo vệ thật ở service) |
| `is_assignable` | boolean | không | `true` | Có được gán cho người dùng không |
| `version` | bigint | không | `0` | Khóa lạc quan JPA `@Version` (migration `V8`, ticket 0045): tăng 1 mỗi lần sửa thật qua `PATCH /roles/{id}` và khi xóa mềm qua `DELETE /roles/{id}` (ticket 0046); không bao giờ ra response |
| `created_at`, `updated_at` | timestamptz | không | `now()` | Mốc tạo, sửa |
| `deleted_at` | timestamptz | có | | Mốc xóa mềm |

**Chỉ mục:** `uq_roles_code` unique `(upper(code))` **không** điều kiện `deleted_at` (migration `V7`, ticket 0044, ADR 0030: mã role không phân biệt hoa/thường và không bao giờ dùng lại, kể cả đã xóa mềm; thay `ux_roles_code (code) WHERE deleted_at IS NULL` của `V2`).
**Ví dụ (seed):** `ADMIN | Quản trị viên | is_system = true | is_assignable = true`.

### 3.3 `permissions`
**Mục đích:** quyền nhỏ nhất mà backend kiểm tra (`hasAuthority('order:update')`).

| Cột | Kiểu | Null | Mặc định | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | không | `gen_random_uuid()` | Khóa chính |
| `code` | varchar(100) | không | | Mã `resource:action` |
| `name` | varchar(100) | không | | Tên hiển thị |
| `resource` | varchar(50) | không | | Tài nguyên, ví dụ `order` |
| `action` | varchar(50) | không | | Hành động, ví dụ `read_own` |
| `description` | varchar(255) | có | | Mô tả |
| `created_at`, `updated_at` | timestamptz | không | `now()` | Mốc tạo, sửa |
| `deleted_at` | timestamptz | có | | Mốc xóa mềm |

**Ràng buộc:** `ux_permissions_code` unique `(code) WHERE deleted_at IS NULL`; `ck_permissions_code`: `code = resource || ':' || action`.
**Ví dụ (seed):** `order:read_own | Xem đơn của mình | order | read_own`.

### 3.4 `user_roles`
**Mục đích:** gán vai trò cho người dùng. Thu hồi bằng `deleted_at`; gán lại tạo dòng mới.

| Cột | Kiểu | Null | Mặc định | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | không | `gen_random_uuid()` | Khóa chính |
| `user_id` | uuid | không | | FK → `users.id` |
| `role_id` | uuid | không | | FK → `roles.id` |
| `assigned_at` | timestamptz | không | `now()` | Mốc gán |
| `assigned_by` | uuid | có | | Người gán (tham chiếu logic, không FK; null khi hệ thống tự gán) |
| `deleted_at` | timestamptz | có | | Mốc thu hồi |

**Chỉ mục:** `ux_user_roles_active` unique `(user_id, role_id) WHERE deleted_at IS NULL`; `ix_user_roles_user_id`; `ix_user_roles_role_id`.
**Ví dụ:** user A có 2 dòng `STAFF`: một dòng đã thu hồi (`deleted_at` có giá trị) và một dòng hiện hành.

### 3.5 `role_permissions`
**Mục đích:** gán quyền cho vai trò (ma trận ở mục 4). Thu hồi bằng `deleted_at`.

| Cột | Kiểu | Null | Mặc định | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | không | `gen_random_uuid()` | Khóa chính |
| `role_id` | uuid | không | | FK → `roles.id` |
| `permission_id` | uuid | không | | FK → `permissions.id` |
| `assigned_at` | timestamptz | không | `now()` | Mốc gán |
| `deleted_at` | timestamptz | có | | Mốc thu hồi |

**Chỉ mục:** `ux_role_permissions_active` unique `(role_id, permission_id) WHERE deleted_at IS NULL`; `ix_role_permissions_role_id`; `ix_role_permissions_permission_id`.
**Ví dụ:** `STAFF` ↔ `order:update`.

### 3.6 `user_security_events`
**Mục đích:** nhật ký bảo mật chỉ ghi thêm (không sửa, không xóa mềm).

| Cột | Kiểu | Null | Mặc định | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | không | `gen_random_uuid()` | Khóa chính |
| `user_id` | uuid | có | | Người chịu tác động (logic, không FK; null khi tài khoản không tồn tại) |
| `actor_user_id` | uuid | có | | Người thực hiện (logic, không FK) |
| `event_type` | varchar(50) | không | | Loại sự kiện (enum `SecurityEventType`, mục 5) |
| `result` | varchar(30) | không | | `SUCCESS` hoặc `FAILURE` |
| `ip_address` | varchar(45) | có | | Địa chỉ IP |
| `user_agent` | varchar(500) | có | | Trình duyệt/thiết bị |
| `description` | varchar(500) | có | | Mô tả |
| `metadata` | jsonb | không | `'{}'` | Thông tin bổ sung không nhạy cảm |
| `created_at` | timestamptz | không | `now()` | Mốc xảy ra |

**Chỉ mục / ràng buộc:** `ix_user_security_events_user_created` `(user_id, created_at DESC)`; `ck_user_security_events_result`: `result IN ('SUCCESS','FAILURE')`. **Không** check `event_type` (danh sách còn mở rộng) và **không** index `actor_user_id` (chưa có nhu cầu tra cứu).
**Ví dụ:** ADMIN gán vai trò: `user_id` = người bị tác động, `actor_user_id` = ADMIN, `event_type = ROLE_ASSIGNED`, `result = SUCCESS`, `metadata = {"role":"STAFF"}`.

### 3.7 `refresh_tokens`
**Mục đích:** refresh token đã phát hành (ADR 0013): chuỗi ngẫu nhiên không đọc được, **chỉ lưu bản băm SHA-256** (hex 64 ký tự, băm ở service), xoay vòng mỗi lần dùng. Các token sinh ra từ cùng một lần đăng nhập chung `family_id`; dùng lại token đã bị thay thế = thu hồi cả chuỗi. Thu hồi bằng `revoked_at` (không xóa mềm).

| Cột | Kiểu | Null | Mặc định | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | không | `gen_random_uuid()` | Khóa chính |
| `user_id` | uuid | không | | FK → `users.id` |
| `family_id` | uuid | không | | Chuỗi xoay vòng |
| `token_hash` | varchar(64) | không | | Bản băm SHA-256 của token; unique; không bao giờ lưu token gốc |
| `expires_at` | timestamptz | không | | Mốc hết hạn (đúng bằng mốc này là đã hết hạn) |
| `revoked_at` | timestamptz | có | | Mốc thu hồi; null là chưa thu hồi |
| `replaced_by` | uuid | có | | Id token thay thế khi xoay vòng (tham chiếu logic, không FK) |
| `ip_address` | varchar(45) | có | | IP lúc phát hành |
| `user_agent` | varchar(500) | có | | Trình duyệt/thiết bị lúc phát hành |
| `created_at` | timestamptz | không | `now()` | Mốc phát hành |

**Chỉ mục / ràng buộc:** `ux_refresh_tokens_token_hash` unique `(token_hash)` (toàn bảng, không điều kiện); `ck_refresh_tokens_expiry`: `expires_at > created_at`; `ix_refresh_tokens_user_id`; `ix_refresh_tokens_family_id`; FK `user_id → users(id)`.
**Phát hành lúc đăng nhập (ticket 0031):** mỗi lần `POST /auth/login` thành công thêm đúng 1 dòng với `family_id` mới, `expires_at` theo `REFRESH_TOKEN_EXPIRATION_DAYS` (7); đăng nhập thất bại không thêm dòng. Giá trị thô chỉ đi qua cookie `HttpOnly`, không lưu ở đâu.
**Ví dụ:** chuỗi `F1` có token cũ (`revoked_at` có giá trị, `replaced_by` = id token mới) và token mới (`revoked_at` null). Dùng lại token cũ ⇒ `revokeFamily(F1, now)` thu hồi mọi token chưa thu hồi của `F1`.

```mermaid
stateDiagram-v2
    [*] --> HoatDong: new RefreshToken
    HoatDong --> DaThayThe: rotate(newId, now)
    HoatDong --> DaThuHoi: revoke(now)
    HoatDong --> HetHan: now >= expiresAt
    DaThayThe --> [*]: dùng lại = bị đánh cắp, revokeFamily
    note right of HoatDong: isUsable = chưa thu hồi và expiresAt sau now
```

## 4. Seed và ma trận vai trò × quyền

3 vai trò hệ thống (`is_system = true`): `CUSTOMER`, `STAFF`, `ADMIN`. 14 quyền (12 của `V2`, `user:delete` của `V5` ticket 0042 và `role:read` của `V6` ticket 0043). `ADMIN` được cấp cả 14 qua `role_permissions`; `CUSTOMER` 3 và `STAFF` 3 quyền không đổi (không có ngoại lệ "ADMIN vượt mọi kiểm tra").

| Quyền | `CUSTOMER` | `STAFF` | `ADMIN` |
|---|:-:|:-:|:-:|
| `product:read` | x | x | x |
| `product:manage` | | | x |
| `order:create` | x | | x |
| `order:read_own` | x | | x |
| `order:read` | | x | x |
| `order:update` | | x | x |
| `order:manage` | | | x |
| `inventory:manage` | | | x |
| `user:read` | | | x |
| `user:update` | | | x |
| `user:delete` (V5) | | | x |
| `role:manage` | | | x |
| `role:read` (V6) | | | x |
| `permission:manage` | | | x |
| **Tổng** | **3** | **3** | **14** |

Khi thêm quyền mới, migration của module đó phải thêm dòng `permissions` và cập nhật `role_permissions` của `ADMIN`.

**Quyền chỉ-ADMIN (ADR 0013 nguyên tắc 1):** `role:manage` và `permission:manage` (`PermissionCode.isAdminOnly() == true`); service từ chối gán chúng cho bất kỳ vai trò nào khác `ADMIN`. Entity chỉ cung cấp cờ, việc chặn nằm ở service (lát quản trị).

## 5. Loại sự kiện bảo mật (`event_type`) — 24 giá trị

10 giá trị của Design v1.0, `USER_REGISTERED` (ADR 0011, đổi tên từ `REGISTERED` bởi ADR 0015), 11 giá trị bổ sung theo ADR 0013 (nguyên tắc 6) và `USERNAME_CHANGED`, `EMAIL_CHANGED` (ticket 0040, ADR 0026). DB không check `event_type` nên mở rộng không đổi schema.

| Giá trị | Ý nghĩa |
|---|---|
| `LOGIN_SUCCESS` | Đăng nhập thành công |
| `LOGIN_FAILED` | Đăng nhập thất bại (ghi bằng transaction độc lập) |
| `LOGOUT` | Đăng xuất |
| `PASSWORD_CHANGED` | Đổi mật khẩu |
| `PASSWORD_RESET` | Đặt lại mật khẩu |
| `ACCOUNT_LOCKED` | Khóa tài khoản |
| `ACCOUNT_UNLOCKED` | Mở khóa tài khoản |
| `ACCOUNT_DISABLED` | Vô hiệu hóa tài khoản |
| `ROLE_ASSIGNED` | Gán vai trò cho người dùng |
| `ROLE_REVOKED` | Thu hồi vai trò khỏi người dùng |
| `USER_REGISTERED` | Đăng ký tài khoản mới (ADR 0011; tên cũ `REGISTERED`, đổi bởi ADR 0015) |
| `ADMIN_BOOTSTRAPPED` | Tạo ADMIN đầu tiên bằng bootstrap (ADR 0012) |
| `ACCOUNT_ACTIVATED` | Kích hoạt (mở lại) tài khoản |
| `ACCOUNT_DELETED` | Xóa mềm tài khoản |
| `ROLE_CREATED` | Tạo vai trò (ticket 0044: `POST /roles`, `user_id` NULL, `actor_user_id` = ADMIN, metadata `roleId, roleCode, roleName, isSystem=false, clientMessageId`) |
| `ROLE_UPDATED` | Cập nhật vai trò (ticket 0045: `PATCH /roles/{id}`, chỉ khi có thay đổi thật; `user_id` NULL, `actor_user_id` = ADMIN, metadata `roleId, roleCode, changes{field:{oldValue,newValue}}` chỉ gồm trường đổi, `clientMessageId`) |
| `ROLE_DELETED` | Xóa mềm vai trò (ticket 0046: `DELETE /roles/{id}`, chỉ khi xóa thành công; `user_id` NULL, `actor_user_id` = ADMIN, metadata `source, roleId, roleCode, roleName, isSystem=false, deletedAt, clientMessageId`) |
| `ROLE_PERMISSION_GRANTED` | Gán quyền cho vai trò |
| `ROLE_PERMISSION_REVOKED` | Thu hồi quyền khỏi vai trò |
| `ACCESS_DENIED` | Truy cập bị từ chối (ghi bằng transaction độc lập) |
| `TOKEN_REFRESHED` | Làm mới token thành công |
| `TOKEN_REUSE_DETECTED` | Phát hiện dùng lại refresh token đã thay thế, cả chuỗi bị thu hồi |
| `USERNAME_CHANGED` | ADMIN đổi tên đăng nhập của người dùng (ticket 0040, ADR 0026); `metadata` có `before`/`after` |
| `EMAIL_CHANGED` | ADMIN đổi email của người dùng (ticket 0040, ADR 0026); `metadata` có `before`/`after` |

Quy tắc: không ghi mật khẩu, access/refresh token, `phone`, `email` hay thông tin xác thực nhạy cảm vào `description` hoặc `metadata`. **Ngoại lệ có chủ đích (ADR 0026 điểm 10):** `USERNAME_CHANGED` và `EMAIL_CHANGED` ghi giá trị trước/sau của đúng trường đã đổi (`metadata.before`, `metadata.after`) để truy vết thay đổi do ADMIN; email vẫn **không bao giờ** vào log ứng dụng. `ACCOUNT_LOCKED`/`ACCOUNT_DISABLED`/`ACCOUNT_ACTIVATED` do ADMIN đổi trạng thái ghi `metadata` `{field: "status", before, after, source: "ADMIN_MANUAL", clientMessageId}` (kèm `revokedSessions` khi khóa/vô hiệu hóa).

## 6. Quy tắc nghiệp vụ gắn với dữ liệu

- **Quyền hiệu lực** = chuỗi `users → user_roles → roles → role_permissions → permissions`, lọc `deleted_at IS NULL` ở cả 5 bảng (người dùng, hai bảng nối, vai trò, quyền). `PermissionRepository.findEffectiveCodesByUserId` làm đúng việc này; không có quyền thì trả tập rỗng. Role/Permission đang gán bị xóa mềm thì không được tính (ADR 0009 điểm 5). Hiện chưa lọc theo `users.status`: kiểm `status`/`locked_until` thuộc lát đăng nhập.
- **Tìm tài khoản** theo email/username không phân biệt hoa/thường, chỉ bản ghi chưa xóa (dùng cho đăng nhập). **Kiểm trùng khi đăng ký** phải xét cả bản ghi đã xóa mềm (truy vấn native cố ý bỏ qua `@SQLRestriction`, ADR 0015 mục 16) vì username/email không bao giờ được tái dùng.
- **Bảo vệ ADMIN** (không xóa/đổi mã vai trò `ADMIN`, ADMIN cuối cùng, chỉ ADMIN gán/thu hồi vai trò, không tự đăng ký ra ADMIN) thực thi ở service ở các lát sau, không chỉ dựa vào cột `is_system`/`is_assignable`.
- **Bootstrap ADMIN đầu tiên** chưa làm: sau `V2` chưa có tài khoản nào.
- **Gán/thu hồi vai trò** phải ghi `ROLE_ASSIGNED`/`ROLE_REVOKED` (lát quản trị).
- **Ngưỡng đăng nhập sai / thời gian khóa** do lát đăng nhập quyết (truyền vào `User.recordLoginFailure`); quy tắc khóa nằm trong entity (mục 10).
- **Chuẩn hóa dữ liệu vào** (ADR 0015 mục 8, thay quy tắc 'email chữ thường' của ADR 0011): username và email chỉ cắt khoảng trắng đầu/cuối, giữ nguyên hoa/thường để hiển thị; so sánh bằng `LOWER()`. Làm ở service đăng ký, không ở entity.
- Xóa cứng `users` không động tới `user_security_events` (không FK). Ứng dụng **không** hard-delete `User`: ArchUnit (`UserHardDeleteRuleTest`) cấm gọi `UserRepository.delete*`; username/email đã dùng không bao giờ được trả lại.

## 7. Enum Java khớp với DB

Quy ước: hằng số tập cố định là `enum`, lưu bằng `@Enumerated(EnumType.STRING)` (không bao giờ `ORDINAL`); DB giữ `varchar` + check constraint.

| Enum (`identity/domain`) | Cột | Giá trị | Ghi chú |
|---|---|---|---|
| `UserStatus` | `users.status` | `ACTIVE`, `LOCKED`, `DISABLED` | check `ck_users_status` |
| `Gender` | `users.gender` | `MALE`, `FEMALE`, `OTHER` | check `ck_users_gender`; null được |
| `SecurityEventResult` | `user_security_events.result` | `SUCCESS`, `FAILURE` | check `ck_user_security_events_result` |
| `SecurityEventType` | `user_security_events.event_type` | 24 giá trị mục 5 | DB không check |
| `SystemRole` | `roles.code` (3 dòng seed) | `CUSTOMER`, `STAFF`, `ADMIN` | `getCode()`, `matches()`, `fromCode()`; `Role.code` vẫn `String` vì vai trò có thể tạo động; `Role.isSystemAdmin()` dùng `SystemRole.ADMIN.matches(code)` |
| `PermissionCode` | `permissions.code` (14 dòng seed) | 14 mã mục 4 (thêm `USER_DELETE` = `user:delete`, ticket 0042, và `ROLE_READ` = `role:read`, ticket 0043; `isAdminOnly()` vẫn chỉ đúng với `ROLE_MANAGE`, `PERMISSION_MANAGE`) | `getCode()` = `resource:action`, `getResource()`, `getAction()`, `isAdminOnly()` (đúng với `ROLE_MANAGE`, `PERMISSION_MANAGE`); `Permission.code` vẫn `String` |

`@PreAuthorize` cần hằng chuỗi lúc biên dịch; chưa có lớp hằng chuỗi (để lát phân quyền quyết). Test `IdentityEnumTest` giữ cho enum và DB không lệch nhau (mọi `PermissionCode`/`SystemRole` có đúng một dòng seed; check constraint chấp nhận đúng tập giá trị enum).

## 8. Entity và lớp base (`common/persistence`)

Mỗi entity kế thừa đúng lớp cha khớp cột bảng của nó; không thêm cột vào bảng chỉ để dùng chung lớp cha.

```mermaid
classDiagram
    BaseEntity <|-- SoftDeletableEntity
    BaseEntity <|-- CreatedAtEntity
    CreatedAtEntity <|-- AuditableEntity
    AuditableEntity <|-- SoftDeletableAuditableEntity
    SoftDeletableEntity <|-- UserRole
    SoftDeletableEntity <|-- RolePermission
    CreatedAtEntity <|-- SecurityEvent
    CreatedAtEntity <|-- RefreshToken
    SoftDeletableAuditableEntity <|-- User
    SoftDeletableAuditableEntity <|-- Role
    SoftDeletableAuditableEntity <|-- Permission
    class BaseEntity { id UUID }
    class SoftDeletableEntity { deletedAt }
    class CreatedAtEntity { createdAt }
    class AuditableEntity { updatedAt }
    class SoftDeletableAuditableEntity { deletedAt }
```

| Lớp | Cột mang | Dùng cho |
|---|---|---|
| `BaseEntity` | `id` | gốc của mọi entity |
| `SoftDeletableEntity` | `id`, `deleted_at` | `user_roles`, `role_permissions` (có `assigned_at` riêng, không có `created_at`/`updated_at`) |
| `CreatedAtEntity` | `id`, `created_at` | `user_security_events`, `refresh_tokens` |
| `AuditableEntity` | `id`, `created_at`, `updated_at` | trung gian |
| `SoftDeletableAuditableEntity` | `id`, `created_at`, `updated_at`, `deleted_at` | `users`, `roles`, `permissions` |

`deleted_at` nằm ở hai lớp vì Java chỉ cho kế thừa một lớp cha. Test `BaseEntityTest.everyEntityMapsExactlyTheColumnsOfItsTable` chứng minh mỗi entity ánh xạ đúng và đủ cột của bảng. Entity không định nghĩa `equals/hashCode` tự động (ADR 0008); `User.toString()` chỉ in id, username, email, status (không in `passwordHash`, `phone`, `fullName`).

## 9. Cách tạo lại DB dev
`V2` đã được viết lại tại chỗ (ADR 0009). DB dev nào đã chạy `V2` cũ (trước khi Owner commit) sẽ báo lỗi checksum của Flyway: xóa DB dev rồi chạy lại. Từ lúc Owner commit, `V2` và `V3` là bất biến; DB đã chạy chúng chỉ cần chạy tiếp `V4` (không cần xóa). `V5` (ticket 0042) chỉ chèn quyền `user:delete` và cấp cho ADMIN, có `NOT EXISTS` nên an toàn trên DB đã có dữ liệu (đã kiểm DB ở V4 có user/role/token); `V4` an toàn vì bảng `users` còn rỗng; nếu DB đã có dữ liệu thì kiểm trùng `lower(username)`, `lower(email)` và `username` dài hơn 50 trước (câu SELECT nằm trong comment của file `V4`). Thay đổi sau đó đi bằng migration `V4+` và cập nhật tài liệu này.

## 10. Hành vi của entity

Entity không có setter rời (trừ khi ghi chú khác); thay đổi đi qua method có tên. Thời điểm hiện tại luôn do người gọi truyền vào. Entity **không** chuẩn hóa dữ liệu vào (đó là việc của service).

### 10.1 `User`
| Method | Hành vi |
|---|---|
| `new User(username, email, passwordHash, fullName, phone)` | Cả 5 tham số bắt buộc (null → `NullPointerException`); `status = ACTIVE`, bộ đếm 0, không khóa. `gender`/`birthDate` đặt sau bằng `updateProfile`. |
| `updateProfile(fullName, phone, gender, birthDate)` | Đổi bốn trường; `fullName`/`phone` bắt buộc, `gender`/`birthDate` nhận null. |
| `recordLoginSuccess(now)` | `lastLoginAt = now`, `failedLoginAttempts = 0`, `lockedUntil = null`. |
| `recordLoginFailure(now, maxAttempts, lockFor) → boolean` | Tăng bộ đếm; nếu đạt/vượt `maxAttempts` thì `lockedUntil = now + lockFor`, bộ đếm về 0, trả `true`; ngược lại `false`. `status` **không đổi**. `maxAttempts <= 0` hoặc `lockFor` không dương → `IllegalArgumentException`; tham số null → `NullPointerException`; cả hai trường hợp không đổi trạng thái. |
| `changePassword(newPasswordHash, now)` | Đặt hash mới (không được rỗng/blank) và `passwordChangedAt = now`. |
| `disable()` / `lock()` / `activate()` | `DISABLED` / `LOCKED` (ADMIN khóa thủ công) / `ACTIVE` kèm xóa `lockedUntil` và bộ đếm. |
| `isTemporarilyLocked(now)` | `lockedUntil != null && lockedUntil.isAfter(now)` (đúng mốc hết hạn coi như đã hết khóa). |
| `canLogin(now)` | Chưa xóa mềm **và** `status == ACTIVE` **và** không khóa tạm. |

**Hai loại khóa:** (cập nhật 2026-12-25) đường đăng nhập thật dùng `recordFailedAttempt` (ADR 0019): đủ ngưỡng thì `status = LOCKED` kèm `lockedUntil` (tự mở lười khi hết hạn); các API `/me`, đổi mật khẩu trả 403 cho mọi user `LOCKED`. API cũ `recordLoginFailure` (chỉ đặt `lockedUntil`, `status` vẫn `ACTIVE`) không còn được login dùng; `status = LOCKED` do ADMIN đặt thủ công và chỉ `activate()` mới mở.

```mermaid
stateDiagram-v2
    [*] --> ACTIVE: new User
    ACTIVE --> TamKhoa: recordLoginFailure đạt ngưỡng (đặt lockedUntil)
    TamKhoa --> ACTIVE: hết lockedUntil, hoặc recordLoginSuccess, hoặc activate
    ACTIVE --> LOCKED: lock (ADMIN)
    ACTIVE --> DISABLED: disable
    LOCKED --> ACTIVE: activate
    DISABLED --> ACTIVE: activate
    note right of TamKhoa: status vẫn ACTIVE; canLogin = false
```

### 10.2 `Role`, `Permission`, bảng nối
- `Role`: `new Role(code, name, description, system, assignable)` (`code`, `name` bắt buộc), `updateDetails(name, description)`, `changeAssignable(boolean)`. Entity **không** cấm xóa hay đổi mã vai trò hệ thống; việc bảo vệ đó ở service.
- `Permission`: chỉ đọc (quyền chỉ thêm bằng migration).
- `UserRole`, `RolePermission`: `assignedAt` là `null` đến lúc lưu, `@PrePersist` đặt giá trị (không đổi khi cập nhật); `isActive()` = `deletedAt == null`; `revoke(at)` gọi `markDeleted(at)`.

### 10.3 `RefreshToken` (ADR 0013)
Entity không có setter; thời điểm hiện tại do người gọi truyền vào. Băm SHA-256 do service làm, entity chỉ nhận chuỗi băm.

| Method | Hành vi |
|---|---|
| `new RefreshToken(userId, familyId, tokenHash, expiresAt, ipAddress, userAgent)` | Bốn tham số đầu bắt buộc (null → `NullPointerException`); `ipAddress`/`userAgent` nhận null; chưa thu hồi, chưa thay thế. |
| `isUsable(now)` | Chưa thu hồi **và** `expiresAt` sau `now` (đúng bằng `expiresAt` là hết hạn). |
| `revoke(now)` | Đặt `revokedAt = now`; idempotent, giữ mốc thu hồi đầu tiên. |
| `rotate(replacedById, now)` | `revoke(now)` và ghi `replacedBy`. |
| `isReplaced()` | `replacedBy != null`. |

`toString()` chỉ in id, userId, familyId, expiresAt, revokedAt, replacedBy; **không** in `tokenHash`, `ipAddress`, `userAgent`.

`RefreshTokenRepository`: `findByTokenHash(String)`, `findAllByFamilyId(UUID)`, và hai câu `@Modifying` JPQL tường minh trả số dòng, chỉ đụng token **chưa thu hồi** (`revoked_at IS NULL`): `int revokeAllActiveByUserId(userId, now)` và `int revokeFamily(familyId, now)` (cả hai `flushAutomatically` và `clearAutomatically`).

## 10A. Chiến lược JWT (tóm tắt ADR 0013)

- **Access token (JWT) sống 15 phút:** claim `sub` (userId), `jti`, `iat`, `exp`, `roles` (mã vai trò), `perms` (mã quyền); không chứa email, họ tên, SĐT hay trạng thái khác. Ký bằng `JWT_SECRET`.
- **Refresh token:** chuỗi ngẫu nhiên không đọc được (không phải JWT), sống nhiều ngày (cấu hình, đề xuất 7), chỉ lưu bản băm SHA-256 trong `refresh_tokens`, xoay vòng mỗi lần dùng; dùng lại token đã thay thế = thu hồi cả chuỗi `family_id` và ghi `TOKEN_REUSE_DETECTED`.
- **Làm mới token** nạp lại vai trò, quyền từ DB và kiểm tài khoản còn hoạt động (chưa xóa mềm, `status = ACTIVE`, không khóa tạm).
- **Độ trễ chấp nhận được:** đổi quyền hay vô hiệu hóa có hiệu lực trên access token đã phát hành tối đa 15 phút; đổi vai trò, đổi quyền của role, vô hiệu hóa, khóa, xóa mềm, đổi mật khẩu **thu hồi mọi refresh token** của người bị ảnh hưởng; thao tác quản trị đọc lại actor từ DB. Đăng xuất thu hồi refresh token (không có danh sách đen access token).
- Phần entity/schema của chiến lược này (bảng, repository thu hồi, cờ) nằm ở ticket 0026; ký/đọc JWT, băm, xoay vòng, thu hồi hàng loạt khi đổi quyền là việc của các lát service/API sau.

## 11. Ghi chú thay đổi
- **2027-01-02 (ticket 0046, ADR 0032):** không đổi schema (không V9; V1–V8 nguyên vẹn, checksum không đổi). `DELETE /roles/{id}` trong một transaction: khóa dòng `roles` (`SELECT ... FOR UPDATE`, `lock_timeout` cục bộ 3 giây), kiểm `is_system`, kiểm `user_roles` (`deleted_at IS NULL`) nối `users` (`deleted_at IS NULL`) không lọc trạng thái user, rồi `UPDATE roles SET deleted_at = updated_at = now, version = version + 1`, `UPDATE role_permissions SET deleted_at = now WHERE role_id = ? AND deleted_at IS NULL` (mapping đã thu hồi từ trước giữ nguyên `deleted_at`), ghi `ROLE_DELETED`. `user_roles` và `permissions` không bị đụng; `code` vẫn bị giữ bởi `uq_roles_code` (V7) nên không tạo lại được. Index `ix_user_roles_role_id` (V2) phục vụ kiểm "đang dùng".
- **2026-12-30 (ticket 0043, ADR 0029):** thêm `V6__identity_role_read_permission.sql` (V1–V5 nguyên vẹn, checksum không đổi): chèn một dòng `permissions` (`role:read`, `resource=role`, `action=read`) và một dòng `role_permissions` cấp cho `ADMIN`; mỗi INSERT có `NOT EXISTS` (an toàn nếu quyền đã có hoặc có bản xóa mềm); STAFF/CUSTOMER không đổi; `role:manage` giữ nguyên và độc lập với `role:read`. `PermissionCode.ROLE_READ` (14 mã). `GET /roles` chỉ đọc: `RoleRepository.findAllSummaries` là một truy vấn JPQL chọn tám cột của `roles` (`deleted_at IS NULL`, `ORDER BY created_at ASC, code ASC`), không JOIN `permissions`/`role_permissions`; không ghi sự kiện bảo mật. Seed `V2` đặt `ADMIN.is_assignable = true` và API trả đúng giá trị DB.
- **2026-12-31 (ticket 0045, ADR 0031):** thêm `V8__identity_role_version.sql` (V1–V7 nguyên vẹn, checksum không đổi): `ALTER TABLE identity.roles ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0` (dòng sẵn có, kể cả đã xóa mềm, nhận 0; chạy lại an toàn). `Role` thêm `@Version` và `@DynamicUpdate`; `PATCH /roles/{id}` ghi `UPDATE ... WHERE id = ? AND version = ?`, request thua trong hai transaction chồng nhau nhận `409 ROLE_UPDATE_CONFLICT`. Khi có API xóa mềm role, xóa mềm phải tăng `version`.
- **2026-12-31 (ticket 0044, ADR 0030):** thêm `V7__identity_role_code_unique.sql` (V1–V6 nguyên vẹn): khối `DO` kiểm hai `code` chỉ khác hoa/thường (kể cả đã xóa mềm) và `RAISE EXCEPTION` nếu có (không tự sửa dữ liệu), rồi `CREATE UNIQUE INDEX IF NOT EXISTS uq_roles_code ON identity.roles (upper(code))` và `DROP INDEX IF EXISTS identity.ux_roles_code`. Không đổi bảng/cột khác, không quyền mới (`role:manage` có từ V2). `POST /roles` ghi một dòng `roles` (`is_system=false`, `is_assignable=true`) và một sự kiện `ROLE_CREATED` trong một transaction; `RoleRepository.existsByCodeIgnoreCaseIncludingDeleted` là truy vấn native (bỏ qua `@SQLRestriction`).
- **2026-12-29 (ticket 0042, ADR 0028):** thêm `V5__identity_user_delete_permission.sql` (V1–V4 nguyên vẹn, checksum không đổi): chèn một dòng `permissions` (`user:delete`, `resource=user`, `action=delete`) và một dòng `role_permissions` cấp cho `ADMIN`; mỗi INSERT có `NOT EXISTS` (an toàn nếu quyền đã có hoặc có bản xóa mềm); STAFF/CUSTOMER không đổi. `PermissionCode.USER_DELETE` (13 mã). `DELETE /users/{id}` xóa mềm trong một transaction: khóa dòng `users` (`FOR UPDATE`), khi đích là ADMIN ACTIVE lấy khóa advisory của `LastAdminGuard` và đếm ADMIN ACTIVE khác, `UPDATE identity.users SET deleted_at = :now, updated_at = :now WHERE id = :id AND deleted_at IS NULL` (`UserRepository.softDelete`, `now` cắt mili giây), thu hồi `refresh_tokens` bằng `revokeActiveReturningFamilies`, ghi một dòng `user_security_events` `ACCOUNT_DELETED` (giá trị enum có sẵn; `actor_user_id` = người gọi, `user_id` = đích, `metadata {source=ADMIN_MANUAL, oldStatus, deletedAt, revokedSessions, clientMessageId}`). `user_roles`/`roles` giữ nguyên; username/email không tái dùng (V4). Không thêm cột lý do thu hồi (lý do chỉ ở metadata sự kiện).
- **2026-12-28 (ticket 0040, ADR 0026):** không đổi schema (V1–V4 nguyên vẹn, không migration). `PATCH /users/{id}` khóa dòng `users` (`SELECT ... FOR UPDATE`) rồi, khi một ADMIN ACTIVE bị đưa ra khỏi ACTIVE, lấy khóa advisory transaction `pg_advisory_xact_lock(LastAdminGuard.LOCK_KEY)` và đếm ADMIN ACTIVE khác (user ACTIVE chưa xóa mềm có `user_roles` chưa thu hồi tới `roles.code = 'ADMIN'` chưa xóa mềm); đổi `username`/`email` dựa vào hai unique index `LOWER(...)` của V4 làm chốt cuối (409 theo tên chỉ mục); khóa/vô hiệu hóa thu hồi `refresh_tokens` bằng `revokeActiveReturningFamilies`; thêm hai giá trị `USERNAME_CHANGED`, `EMAIL_CHANGED` vào `SecurityEventType` (24 giá trị; cột `event_type` không có CHECK nên không migration). `User.lock()` nay luôn xóa `locked_until`.
- **2026-12-25 (ticket 0034, ADR 0022):** không đổi schema (V1–V4 nguyên vẹn, không migration). `POST /auth/change-password` khóa dòng `users` (`SELECT ... FOR UPDATE`, không lọc `deleted_at`) rồi đặt `password_hash` (BCrypt mới), `password_changed_at`, `failed_login_attempts = 0` và `updated_at`; **không** đổi `status`, `locked_until`. Thu hồi mọi `refresh_tokens` của user (`revoked_at IS NULL` và `expires_at > now`, `revokeActiveReturningFamilies`); "phiên" = `family_id`, không có bảng `refresh_sessions` (design gốc lệch, ADR 0022 điểm 1). Ghi một dòng `user_security_events` `PASSWORD_CHANGED` (`result = SUCCESS`, `user_id = actor_user_id`, `metadata = {revokedSessions, reason, clientMessageId}`, IP, user agent; không có mật khẩu/hash/token). Sai mật khẩu hiện tại không ghi gì. Cả ba thay đổi cùng một transaction. `User.changePassword` nay cũng đặt bộ đếm sai về 0.
- **2026-12-25 (ticket 0032, ADR 0020):** không đổi schema (V1–V4 nguyên vẹn, không migration). `POST /auth/logout` dùng bảng sẵn có. "Phiên" = một `family_id` của `refresh_tokens` (không có bảng `refresh_sessions`). Đăng xuất thu hồi mọi token của user (`user_id` = `sub` của access token) có `revoked_at IS NULL` **và** `expires_at > now` bằng một câu `UPDATE ... RETURNING family_id` (`RefreshTokenRepository.revokeActiveReturningFamilies`, native; chỉ mục `ix_refresh_tokens_user_id`); token đã thu hồi giữ nguyên mốc cũ, token đã hết hạn không bị chạm. `revokedSessions` = số `family_id` khác nhau trong tập trả về. Cùng transaction ghi một dòng `user_security_events`: `event_type = LOGOUT`, `result = SUCCESS`, `user_id` = `actor_user_id` = `sub`, `ip_address` (`getRemoteAddr()` cắt 45), `user_agent` (cắt 500), `description`, `metadata {scope: ALL_DEVICES, revokedSessions, reason: LOGOUT_ALL, clientMessageId}`; luôn ghi kể cả khi `revokedSessions = 0` (mỗi lần gọi một dòng). `user_id` của sự kiện không có FK nên token hợp lệ của user không tồn tại vẫn ghi được. Không có cột `status`/`revocation_reason` (lý do nằm trong metadata).
- **2026-12-24 (ticket 0031, ADR 0019):** không đổi schema (V1–V4 nguyên vẹn). `POST /auth/login` dùng bảng sẵn có: `users` (`failed_login_attempts`, `locked_until`, `status`, `last_login_at`; khóa 5 lần sai = `status LOCKED`, `failed_login_attempts = 5`, `locked_until = now + 15 phút`, mở khóa lazy đưa về `ACTIVE`/0/NULL), `refresh_tokens` (mỗi lần đăng nhập thành công **một** dòng mới: `family_id` mới, `token_hash` = SHA-256 hex của chuỗi 256 bit sinh bằng `SecureRandom`, `expires_at = now + 7 ngày`, `ip_address` từ `getRemoteAddr()` cắt 45, `user_agent` cắt 500) và `user_security_events` (`LOGIN_SUCCESS`, `LOGIN_FAILED`, `ACCOUNT_LOCKED`, `ACCOUNT_UNLOCKED`; `metadata` có `reason` = `BAD_PASSWORD`/`DISABLED`/`LOCKED`, `failedAttempts`, `lockMinutes`, `clientMessageId`; identifier không tồn tại **không** được ghi). Repository mới: `UserRepository.findByIdentifier` (`LOWER(username)` hoặc `LOWER(email)`, xóa mềm do `@SQLRestriction`), `findByIdForUpdate` (`PESSIMISTIC_WRITE`), `RoleRepository.findEffectiveCodesByUserId`. `User` thêm `recordFailedAttempt`, `unlockIfExpired`, `isLockedOut`; `recordLoginFailure` (ticket 0027, reset bộ đếm khi khóa, không đổi `status`) giữ nguyên nhưng API đăng nhập không dùng.
- **2026-12-23 (ticket 0027, ADR 0015):** thêm `V4__identity_user_unique_never_reused.sql` (xóa và tạo lại `ux_users_username_lower`, `ux_users_email_lower` cùng tên nhưng không điều kiện `WHERE`; `username` `varchar(50)`; không sửa `V2`/`V3`); `SecurityEventType.REGISTERED` đổi thành `USER_REGISTERED` (vẫn 22 giá trị); `User.username` có `length = 50`; thêm quy tắc ArchUnit cấm hard-delete `User`. Các test/tài liệu từng khẳng định 'tái dùng được sau xóa mềm' (tickets 0024, 0025) bị thay.
- **2026-12-22 (ticket 0026):** thêm `V3__identity_refresh_tokens.sql` (bảng `refresh_tokens`, FK thứ 5; không sửa `V2`), entity/repository `RefreshToken`, `@SQLRestriction("deleted_at IS NULL")` trên 5 entity xóa mềm, `SecurityEventType` 22 giá trị, `PermissionCode.isAdminOnly()`, `Role.isSystemAdmin()`. Lệch Design v1.0 có chủ ý, xem ADR 0013.
- **2026-12-22 (ticket 0025):** thêm `full_name`, `phone`, `gender`, `birth_date` và hai check constraint vào `users` (sửa `V2` tại chỗ, ADR 0011; DB dev đã chạy `V2` cũ phải xóa); thêm `Gender`, `SecurityEventType.REGISTERED`; thay `@Setter status` bằng method nghiệp vụ; thêm hành vi cho `Role`, `UserRole`, `RolePermission`.
- **2026-12-23 (ticket 0028):** không đổi schema. `UserRepository` thêm `existsUsernameIncludingDeleted` / `existsEmailIncludingDeleted` (native, `lower()`, cố ý bỏ qua xóa mềm vì `@SQLRestriction`). Đăng ký (`POST /api/v1/auth/register`) ghi trong **một transaction** `users` (ACTIVE, `password_changed_at` = lúc tạo), `user_roles` (`CUSTOMER`, `assigned_by` NULL) và `user_security_events` (`USER_REGISTERED`, `SUCCESS`, `actor_user_id` NULL, `metadata={"role":"CUSTOMER"}`); vi phạm `ux_users_username_lower`/`ux_users_email_lower` lúc đồng thời được dịch thành 409 theo tên chỉ mục. Xem `management/docs/backlog-0028-identity-register-api/api-design-java-api.md`.
