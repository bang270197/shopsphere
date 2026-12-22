# ShopSphere -- Identity & Access Database Design

> **Tài liệu:** Identity & Access -- Database Design Baseline\
> **Phiên bản:** 1.0\
> **Trạng thái:** Bản tổng hợp các quyết định đã thống nhất trong giai
> đoạn thiết kế\
> **Phạm vi:** Modular Monolith, PostgreSQL, schema `identity`

------------------------------------------------------------------------

## 1. Mục tiêu và phạm vi

Thiết kế module **Identity & Access** chịu trách nhiệm quản lý:

-   Tài khoản người dùng và trạng thái bảo mật.
-   Role-Based Access Control (RBAC).
-   Gán và thu hồi Role cho User.
-   Gán Permission cho Role.
-   Nhật ký các sự kiện bảo mật liên quan đến tài khoản.

Thiết kế hướng đến MVP nhưng có khả năng mở rộng khi ShopSphere phát
triển.

### 1.1. Phạm vi MVP

Sử dụng RBAC cơ bản với 5 bảng quản lý phân quyền:

1.  `users`
2.  `roles`
3.  `user_roles`
4.  `permissions`
5.  `role_permissions`

Bổ sung một bảng nhật ký bảo mật:

6.  `user_security_events`

**Tổng cộng: 6 bảng trong schema `identity`.**

### 1.2. Ngoài phạm vi hiện tại

Chưa tạo các bảng sau trong giai đoạn thiết kế này:

-   `refresh_tokens`
-   `password_reset_tokens`
-   `user_sessions`
-   `login_attempts`

Chỉ bổ sung khi thiết kế và triển khai các chức năng tương ứng cho thấy
thực sự cần thiết.

------------------------------------------------------------------------

## 2. Các quyết định kiến trúc đã thống nhất

  -----------------------------------------------------------------------
  Nội dung                            Quyết định
  ----------------------------------- -----------------------------------
  Mô hình phân quyền                  RBAC

  Số Role trên một User               Một User có thể có nhiều Role

  Quan hệ User -- Role                Many-to-Many qua `user_roles`

  Quan hệ Role -- Permission          Many-to-Many qua `role_permissions`

  Role đặc quyền cao nhất             `ADMIN`

  Quản lý Role và Permission          Chỉ ADMIN

  Gán/thu hồi Role của User           Chỉ ADMIN

  Lưu mật khẩu                        Chỉ lưu password hash, không lưu
                                      plaintext

  Hash mật khẩu                       BCrypt trong MVP

  Nhật ký bảo mật                     Một bảng `user_security_events`

  Xóa dữ liệu                         Soft delete đối với dữ liệu có thể
                                      xóa

  Nhật ký bảo mật                     Append-only, không chỉnh sửa/xóa
                                      lịch sử thông thường

  Database                            PostgreSQL

  Schema                              `identity`

  Primary key                         UUID

  Naming convention                   snake_case

  Timestamp                           `TIMESTAMPTZ`, lưu và xử lý theo
                                      UTC

  Foreign Key                         Cho phép FK nội bộ schema; không
                                      dùng FK giữa các schema

  Optimistic locking                  Không bắt buộc cho các bảng
                                      Identity trong MVP
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 3. Mô hình RBAC

### 3.1. Quan hệ tổng quát

-   Một User có thể được gán nhiều Role.
-   Một Role có thể được gán cho nhiều User.
-   Một Role có thể có nhiều Permission.
-   Một Permission có thể được gán cho nhiều Role.

Hai quan hệ Many-to-Many được triển khai bằng bảng trung gian:

-   `user_roles`: liên kết User và Role.
-   `role_permissions`: liên kết Role và Permission.

### 3.2. Ví dụ gán Role

Một User có thể đồng thời mang nhiều Role:

``` text
User A
 ├── CUSTOMER
 └── STAFF

User B
 └── STAFF

User C
 └── ADMIN
```

Ví dụ này cho phép một nhân viên vừa sử dụng chức năng mua hàng như
Customer, vừa thực hiện nghiệp vụ nhân viên.

### 3.3. Ví dụ Role và Permission

  -----------------------------------------------------------------------
  Role                                Permission minh họa
  ----------------------------------- -----------------------------------
  `CUSTOMER`                          `product:read`, `order:create`,
                                      `order:read_own`

  `STAFF`                             `product:read`, `order:read`,
                                      `order:update`

  `ADMIN`                             `user:read`, `user:update`,
                                      `role:manage`, `permission:manage`,
                                      `product:manage`, `order:manage`,
                                      `inventory:manage`
  -----------------------------------------------------------------------

Các Permission trên là ví dụ định hướng. Danh sách Permission chính thức
sẽ được hoàn thiện khi thiết kế chức năng và API của từng module.

### 3.4. Cách kiểm tra quyền

Backend kiểm tra Permission tương ứng với chức năng, thay vì rải rác
hard-code điều kiện Role trong từng nghiệp vụ.

Ví dụ với Spring Security:

``` java
@PreAuthorize("hasAuthority('order:update')")
public void updateOrder(...) {
    // ...
}
```

Không xem việc ẩn nút hoặc menu trên giao diện là cơ chế bảo mật. Mọi
quyền phải được kiểm tra tại Backend.

### 3.5. Phạm vi triển khai RBAC trong MVP

-   Không triển khai Role Hierarchy (kế thừa Role) trong MVP.
-   Không cần hard-code ngoại lệ để ADMIN tự động vượt qua mọi kiểm tra
    Permission.
-   Đề xuất cấp đầy đủ Permission cần thiết cho `ADMIN` thông qua
    `role_permissions`.
-   Khi thêm Permission mới, cần cập nhật tập Permission của ADMIN bằng
    migration hoặc quy trình quản trị được kiểm soát.

------------------------------------------------------------------------

## 4. Quy tắc quản trị Role và Permission

### 4.1. Quyền của ADMIN

Chỉ User có Role `ADMIN` đang hoạt động mới được phép:

-   Gán Role cho User.
-   Thu hồi Role khỏi User.
-   Tạo, cập nhật hoặc vô hiệu hóa Role.
-   Gán Permission cho Role.
-   Thu hồi Permission khỏi Role.
-   Quản lý các tài khoản và quyền truy cập theo chính sách hệ thống.

`STAFF` và `CUSTOMER` không được tự cấp hoặc thu hồi Role cho chính mình
hay User khác.

### 4.2. Bảo vệ Role ADMIN

`ADMIN` là Role hệ thống có đặc quyền cao nhất. Các nguyên tắc bảo vệ:

1.  Không cho phép xóa Role `ADMIN`.
2.  Không cho phép đổi mã định danh `ADMIN`.
3.  Không cho phép User tự đăng ký rồi tự cấp Role `ADMIN`.
4.  Chỉ ADMIN hiện hữu được thực hiện thao tác quản trị Role.
5.  Không cho phép thu hồi Role `ADMIN`, vô hiệu hóa hoặc soft delete
    tài khoản ADMIN cuối cùng nếu chưa có ADMIN khác thay thế.
6.  Các thao tác gán/thu hồi Role phải được ghi nhật ký.

Các quy tắc bảo vệ cần được thực thi tại Backend Service. Không chỉ dựa
vào giao diện hoặc các cột đánh dấu trong Database.

### 4.3. Bootstrap ADMIN đầu tiên

Hệ thống phải có quy trình khởi tạo tài khoản ADMIN đầu tiên an toàn, ví
dụ thông qua cấu hình triển khai hoặc quy trình bootstrap có kiểm soát.

Không cung cấp API đăng ký công khai có khả năng tự cấp Role `ADMIN`.

------------------------------------------------------------------------

## 5. Thiết kế các bảng

> Các bảng dưới đây là thiết kế logic và danh sách thuộc tính dự kiến.
> Đây chưa phải DDL cuối cùng. Kiểu dữ liệu, constraint và index sẽ được
> rà soát trong bước hoàn thiện ERD trước khi viết Flyway migration.

### 5.1. `identity.users`

Lưu tài khoản đăng nhập và trạng thái bảo mật.

  -------------------------------------------------------------------------
  Column                    Kiểu dữ liệu dự kiến    Ý nghĩa
  ------------------------- ----------------------- -----------------------
  `id`                      UUID                    Primary key

  `username`                VARCHAR(100)            Tên đăng nhập

  `email`                   VARCHAR(255)            Email

  `password_hash`           VARCHAR(255)            Mật khẩu đã hash

  `status`                  VARCHAR(30)             Trạng thái tài khoản

  `failed_login_attempts`   INT                     Số lần đăng nhập thất
                                                    bại

  `locked_until`            TIMESTAMPTZ             Thời điểm kết thúc khóa
                                                    tạm thời

  `password_changed_at`     TIMESTAMPTZ             Thời điểm đổi mật khẩu
                                                    gần nhất

  `last_login_at`           TIMESTAMPTZ             Thời điểm đăng nhập
                                                    thành công gần nhất

  `created_at`              TIMESTAMPTZ             Thời điểm tạo

  `updated_at`              TIMESTAMPTZ             Thời điểm cập nhật

  `deleted_at`              TIMESTAMPTZ             Thời điểm soft delete
  -------------------------------------------------------------------------

#### Quy ước

-   Không lưu mật khẩu plaintext.
-   Sử dụng BCrypt để hash mật khẩu trong MVP.
-   `status` và `locked_until` có ý nghĩa khác nhau:
    -   `status` thể hiện trạng thái tài khoản, ví dụ `ACTIVE`,
        `LOCKED`, `DISABLED`.
    -   `locked_until` thể hiện thời điểm kết thúc khóa tạm thời.
-   `failed_login_attempts` phục vụ chính sách giới hạn số lần đăng nhập
    thất bại.
-   Tài khoản bị xóa logic được đánh dấu bằng `deleted_at`.

### 5.2. `identity.roles`

Lưu danh sách Role của hệ thống.

  Column            Kiểu dữ liệu dự kiến   Ý nghĩa
  ----------------- ---------------------- ---------------------------------------------
  `id`              UUID                   Primary key
  `code`            VARCHAR(50)            Mã Role, ví dụ `CUSTOMER`, `STAFF`, `ADMIN`
  `name`            VARCHAR(100)           Tên hiển thị
  `description`     VARCHAR(255)           Mô tả
  `is_system`       BOOLEAN                Đánh dấu Role hệ thống
  `is_assignable`   BOOLEAN                Role có được phép gán cho User hay không
  `created_at`      TIMESTAMPTZ            Thời điểm tạo
  `updated_at`      TIMESTAMPTZ            Thời điểm cập nhật
  `deleted_at`      TIMESTAMPTZ            Thời điểm soft delete

#### Quy ước

-   `code` là định danh ổn định, không phụ thuộc tên hiển thị.
-   Role hệ thống như `ADMIN`, `STAFF`, `CUSTOMER` không được xóa hoặc
    đổi mã tùy tiện.
-   `is_system` và `is_assignable` hỗ trợ quản lý, không thay thế các
    kiểm tra bảo mật tại Backend.

### 5.3. `identity.user_roles`

Bảng trung gian liên kết User và Role.

  Column          Kiểu dữ liệu dự kiến   Ý nghĩa
  --------------- ---------------------- ---------------------------------
  `id`            UUID                   Primary key
  `user_id`       UUID                   Tham chiếu logic đến `users.id`
  `role_id`       UUID                   Tham chiếu logic đến `roles.id`
  `assigned_at`   TIMESTAMPTZ            Thời điểm gán Role
  `assigned_by`   UUID                   User thực hiện gán Role
  `deleted_at`    TIMESTAMPTZ            Thời điểm thu hồi logic

#### Quy ước

-   Một User có thể có nhiều Role.
-   Khi thu hồi Role, cập nhật `deleted_at`, không xóa vật lý bản ghi.
-   `assigned_by` dùng để truy vết người thực hiện.
-   Chỉ ADMIN được phép gán hoặc thu hồi Role.
-   Cần ngăn chặn bản ghi đang hoạt động trùng cặp `(user_id, role_id)`.

### 5.4. `identity.permissions`

Lưu các quyền nhỏ nhất mà Backend có thể kiểm tra.

  -----------------------------------------------------------------------
  Column                  Kiểu dữ liệu dự kiến    Ý nghĩa
  ----------------------- ----------------------- -----------------------
  `id`                    UUID                    Primary key

  `code`                  VARCHAR(100)            Mã Permission, ví dụ
                                                  `product:read`

  `name`                  VARCHAR(100)            Tên Permission

  `resource`              VARCHAR(50)             Tài nguyên, ví dụ
                                                  `product`, `order`,
                                                  `user`

  `action`                VARCHAR(50)             Hành động, ví dụ
                                                  `read`, `create`,
                                                  `update`, `delete`

  `description`           VARCHAR(255)            Mô tả

  `created_at`            TIMESTAMPTZ             Thời điểm tạo

  `updated_at`            TIMESTAMPTZ             Thời điểm cập nhật

  `deleted_at`            TIMESTAMPTZ             Thời điểm soft delete
  -----------------------------------------------------------------------

#### Quy ước

-   `code` là mã Permission ổn định để Backend kiểm tra.
-   Tách `resource` và `action` để thuận tiện lọc, quản lý và hiển thị.
-   Ví dụ:
    -   `resource = product`, `action = read`, `code = product:read`
    -   `resource = order`, `action = update`, `code = order:update`

### 5.5. `identity.role_permissions`

Bảng trung gian liên kết Role và Permission.

  Column            Kiểu dữ liệu dự kiến   Ý nghĩa
  ----------------- ---------------------- ---------------------------------------
  `id`              UUID                   Primary key
  `role_id`         UUID                   Tham chiếu logic đến `roles.id`
  `permission_id`   UUID                   Tham chiếu logic đến `permissions.id`
  `assigned_at`     TIMESTAMPTZ            Thời điểm gán Permission
  `deleted_at`      TIMESTAMPTZ            Thời điểm thu hồi logic

#### Quy ước

-   Một Role có thể có nhiều Permission.
-   Một Permission có thể được gán cho nhiều Role.
-   Khi thu hồi Permission, cập nhật `deleted_at`.
-   Chỉ ADMIN được phép quản lý việc gán Permission cho Role.
-   Cần ngăn chặn bản ghi đang hoạt động trùng cặp
    `(role_id, permission_id)`.

### 5.6. `identity.user_security_events`

Lưu nhật ký đăng nhập và các sự kiện bảo mật của tài khoản.

  Column            Kiểu dữ liệu dự kiến   Ý nghĩa
  ----------------- ---------------------- -------------------------------------------
  `id`              UUID                   Primary key
  `user_id`         UUID                   User chịu tác động hoặc phát sinh sự kiện
  `actor_user_id`   UUID                   User thực hiện hành động, nếu có
  `event_type`      VARCHAR(50)            Loại sự kiện
  `result`          VARCHAR(30)            Kết quả, ví dụ `SUCCESS`, `FAILURE`
  `ip_address`      VARCHAR(45)            Địa chỉ IP
  `user_agent`      VARCHAR(500)           Thông tin trình duyệt/thiết bị
  `description`     VARCHAR(500)           Mô tả
  `metadata`        JSONB                  Thông tin bổ sung không nhạy cảm
  `created_at`      TIMESTAMPTZ            Thời điểm xảy ra

#### Các loại sự kiện dự kiến

  Event type           Ý nghĩa
  -------------------- ------------------------
  `LOGIN_SUCCESS`      Đăng nhập thành công
  `LOGIN_FAILED`       Đăng nhập thất bại
  `LOGOUT`             Đăng xuất
  `PASSWORD_CHANGED`   Đổi mật khẩu
  `PASSWORD_RESET`     Reset mật khẩu
  `ACCOUNT_LOCKED`     Khóa tài khoản
  `ACCOUNT_UNLOCKED`   Mở khóa tài khoản
  `ACCOUNT_DISABLED`   Vô hiệu hóa tài khoản
  `ROLE_ASSIGNED`      Gán Role cho User
  `ROLE_REVOKED`       Thu hồi Role khỏi User

#### Quy ước bảo mật

-   Bảng nhật ký theo hướng append-only.
-   Không ghi password cũ/mới, access token, refresh token hoặc thông
    tin xác thực nhạy cảm.
-   Với thao tác ADMIN tác động lên User khác:
    -   `user_id`: User bị tác động.
    -   `actor_user_id`: ADMIN thực hiện hành động.
-   `metadata` chỉ lưu dữ liệu bổ sung không nhạy cảm, ví dụ Role được
    gán hoặc thu hồi.
-   Nhật ký không được chỉnh sửa/xóa trong quy trình vận hành thông
    thường.

------------------------------------------------------------------------

## 6. Mô hình quan hệ ERD

``` mermaid
erDiagram
    USERS {
        UUID id PK
        VARCHAR username
        VARCHAR email
        VARCHAR password_hash
        VARCHAR status
        INT failed_login_attempts
        TIMESTAMPTZ locked_until
        TIMESTAMPTZ deleted_at
    }

    ROLES {
        UUID id PK
        VARCHAR code
        VARCHAR name
        BOOLEAN is_system
        BOOLEAN is_assignable
        TIMESTAMPTZ deleted_at
    }

    USER_ROLES {
        UUID id PK
        UUID user_id FK
        UUID role_id FK
        UUID assigned_by
        TIMESTAMPTZ assigned_at
        TIMESTAMPTZ deleted_at
    }

    PERMISSIONS {
        UUID id PK
        VARCHAR code
        VARCHAR resource
        VARCHAR action
        TIMESTAMPTZ deleted_at
    }

    ROLE_PERMISSIONS {
        UUID id PK
        UUID role_id FK
        UUID permission_id FK
        TIMESTAMPTZ assigned_at
        TIMESTAMPTZ deleted_at
    }

    USER_SECURITY_EVENTS {
        UUID id PK
        UUID user_id
        UUID actor_user_id
        VARCHAR event_type
        VARCHAR result
        VARCHAR ip_address
        JSONB metadata
        TIMESTAMPTZ created_at
    }

    USERS ||--o{ USER_ROLES : has
    ROLES ||--o{ USER_ROLES : assigned_to
    ROLES ||--o{ ROLE_PERMISSIONS : contains
    PERMISSIONS ||--o{ ROLE_PERMISSIONS : assigned_to
    USERS ||--o{ USER_SECURITY_EVENTS : generates
```

### 6.1. Giải thích quan hệ

-   `users` -- `user_roles`: One-to-Many.
-   `roles` -- `user_roles`: One-to-Many.
-   `roles` -- `role_permissions`: One-to-Many.
-   `permissions` -- `role_permissions`: One-to-Many.
-   `users` -- `user_security_events`: One-to-Many theo User phát
    sinh/chịu tác động.

Các quan hệ trong ERD biểu diễn quan hệ logic. Chính sách FK cụ thể được
quy định tại mục 7.

------------------------------------------------------------------------

## 7. Foreign Key và tính toàn vẹn dữ liệu

Quyết định đã thống nhất:

-   Không sử dụng Foreign Key giữa các schema.
-   Khuyến nghị sử dụng FK nội bộ trong cùng schema `identity` để bảo vệ
    tính toàn vẹn dữ liệu.

Các FK nội bộ dự kiến:

  Bảng nguồn           Column            Bảng đích       Column
  -------------------- ----------------- --------------- --------
  `user_roles`         `user_id`         `users`         `id`
  `user_roles`         `role_id`         `roles`         `id`
  `role_permissions`   `role_id`         `roles`         `id`
  `role_permissions`   `permission_id`   `permissions`   `id`

Các cột `assigned_by`, `actor_user_id` có thể được xem là tham chiếu
logic đến `users.id`; không nhất thiết tạo FK trong thiết kế này.

Với các schema khác như `customer`, `catalog`, `ordering`, `inventory`,
`payment`, không tạo FK vật lý đến `identity.users`. Module tương ứng
quản lý dữ liệu theo ID và giao tiếp qua contract của module Identity.

------------------------------------------------------------------------

## 8. Soft Delete và Unique Constraint

### 8.1. Chính sách Soft Delete

Các bảng dữ liệu quản lý có thể xóa sử dụng `deleted_at`:

-   `users`
-   `roles`
-   `user_roles`
-   `permissions`
-   `role_permissions`

Khi xóa/thu hồi, cập nhật `deleted_at` thay vì xóa vật lý.

`user_security_events` là bảng lịch sử append-only, không áp dụng soft
delete trong luồng vận hành thông thường.

### 8.2. Partial Unique Index

Vì dữ liệu được soft delete, unique constraint thông thường có thể ngăn
việc tái sử dụng giá trị đã thuộc về bản ghi bị xóa logic.

Đề xuất dùng PostgreSQL Partial Unique Index, chỉ áp dụng cho bản ghi
chưa bị xóa:

-   `users.username` unique khi `deleted_at IS NULL`.
-   `users.email` unique khi `deleted_at IS NULL`.
-   `roles.code` unique khi `deleted_at IS NULL`.
-   `permissions.code` unique khi `deleted_at IS NULL`.
-   `user_roles(user_id, role_id)` unique khi `deleted_at IS NULL`.
-   `role_permissions(role_id, permission_id)` unique khi
    `deleted_at IS NULL`.

Chính sách tái sử dụng username/email sau khi soft delete cần được xác
nhận cùng quy trình nghiệp vụ và bảo mật trước khi triển khai.

------------------------------------------------------------------------

## 9. Index và các ràng buộc cần có

Các index/constraint sẽ được chốt trong bước DDL, nhưng định hướng ban
đầu:

### 9.1. Index

-   `users.username` (unique có điều kiện).
-   `users.email` (unique có điều kiện).
-   `users.status`.
-   `user_roles.user_id`.
-   `user_roles.role_id`.
-   `role_permissions.role_id`.
-   `role_permissions.permission_id`.
-   `permissions.code` (unique có điều kiện).
-   `roles.code` (unique có điều kiện).
-   `user_security_events(user_id, created_at)`.
-   `user_security_events(actor_user_id, created_at)` nếu nhu cầu tra
    cứu audit theo người thực hiện đủ lớn.

Không tạo index tràn lan; cần đối chiếu với các truy vấn thực tế.

### 9.2. Check constraint

Cần xem xét các ràng buộc:

-   `failed_login_attempts >= 0`.
-   `status` chỉ nhận các giá trị hợp lệ.
-   `event_type` và `result` thuộc tập giá trị hợp lệ nếu chọn kiểm soát
    ở Database.
-   Các trường bắt buộc như `created_at`, `code`, `password_hash` phải
    `NOT NULL` phù hợp với nghiệp vụ.

------------------------------------------------------------------------

## 10. Các luồng nghiệp vụ bảo mật chính

### 10.1. Đăng nhập thành công

1.  Tìm User theo username/email.
2.  Kiểm tra User tồn tại, chưa soft delete và được phép đăng nhập.
3.  Kiểm tra trạng thái khóa.
4.  Verify password hash.
5.  Cập nhật `last_login_at`.
6.  Reset `failed_login_attempts` theo chính sách.
7.  Ghi `LOGIN_SUCCESS` vào `user_security_events`.

### 10.2. Đăng nhập thất bại

1.  Xác định tài khoản nếu có thể.
2.  Tăng `failed_login_attempts` theo chính sách.
3.  Nếu đạt ngưỡng, khóa tài khoản theo chính sách.
4.  Ghi `LOGIN_FAILED`.
5.  Nếu phát sinh khóa, ghi thêm `ACCOUNT_LOCKED`.

Không ghi password người dùng đã nhập vào log.

### 10.3. Đổi mật khẩu

1.  Xác thực người dùng và kiểm tra mật khẩu hiện tại theo chính sách.
2.  Hash mật khẩu mới.
3.  Cập nhật `password_hash`.
4.  Cập nhật `password_changed_at`.
5.  Ghi `PASSWORD_CHANGED`.

### 10.4. ADMIN gán Role

1.  Xác thực người thực hiện có quyền quản trị phù hợp.
2.  Kiểm tra User đích tồn tại và đang hoạt động.
3.  Kiểm tra Role tồn tại, chưa bị soft delete và được phép gán.
4.  Kiểm tra chưa có mapping đang hoạt động trùng lặp.
5.  Tạo bản ghi `user_roles`.
6.  Ghi `ROLE_ASSIGNED`, lưu người thực hiện và Role trong metadata.

### 10.5. ADMIN thu hồi Role

1.  Xác thực người thực hiện có quyền quản trị phù hợp.
2.  Kiểm tra mapping User-Role đang hoạt động.
3.  Kiểm tra quy tắc bảo vệ ADMIN cuối cùng.
4.  Cập nhật `deleted_at` cho mapping.
5.  Ghi `ROLE_REVOKED`.

### 10.6. Tính Permission hiệu lực

Permission hiệu lực của User được xác định từ các Role đang hoạt động và
các Permission đang hoạt động tương ứng.

``` text
User
  -> active user_roles
      -> active roles
          -> active role_permissions
              -> active permissions
```

Không tính mapping hoặc Role/Permission đã soft delete.

------------------------------------------------------------------------

## 11. Những điểm cần chốt ở bước thiết kế chi tiết

Các mục sau chưa phải quyết định cuối cùng; cần xác nhận trước hoặc
trong bước hoàn thiện ERD/DDL:

1.  Chính sách username/email có phân biệt chữ hoa và chữ thường hay
    không.
2.  Có cho phép tái sử dụng username/email sau khi tài khoản soft delete
    hay không.
3.  Ngưỡng đăng nhập sai, thời gian khóa tạm thời và quy trình mở khóa.
4.  Có cho phép ADMIN tự thu hồi Role ADMIN của chính mình khi còn ADMIN
    khác hay không.
5.  Chính sách xử lý khi Role/Permission đang được gán bị vô hiệu hóa.
6.  Thời gian lưu nhật ký bảo mật và chính sách lưu trữ/ẩn danh IP.
7.  Danh sách Permission chính thức cho từng module.

Các điểm trên không làm thay đổi mô hình 6 bảng cốt lõi, nhưng ảnh hưởng
đến constraint, index và xử lý nghiệp vụ.

------------------------------------------------------------------------

## 12. Checklist baseline Identity

-   [x] Chọn RBAC làm mô hình phân quyền MVP.
-   [x] Một User có thể có nhiều Role.
-   [x] Một Role có thể có nhiều Permission.
-   [x] Chỉ ADMIN được gán/thu hồi Role.
-   [x] Chỉ ADMIN được quản lý Role và Permission.
-   [x] ADMIN là Role có đặc quyền cao nhất.
-   [x] Có cơ chế bảo vệ ADMIN cuối cùng.
-   [x] Có bảng nhật ký đăng nhập và sự kiện bảo mật.
-   [x] Soft delete cho dữ liệu quản lý có thể xóa.
-   [x] Nhật ký bảo mật theo hướng append-only.
-   [x] Không dùng FK giữa các schema.
-   [x] Khuyến nghị FK nội bộ trong schema `identity`.
-   [ ] Hoàn thiện ERD vật lý và kiểu dữ liệu cuối cùng.
-   [ ] Chốt toàn bộ constraint và index.
-   [ ] Viết PostgreSQL DDL.
-   [ ] Tạo Flyway migration.
-   [ ] Thiết kế Entity/Repository/Service và API tương ứng.

------------------------------------------------------------------------

## 13. Nguyên tắc triển khai tiếp theo

Thứ tự triển khai được đề xuất:

1.  Review và chốt ERD Identity & Access.
2.  Chốt kiểu dữ liệu, PK/FK, unique/check constraint và index.
3.  Viết PostgreSQL DDL.
4.  Tạo Flyway migration.
5.  Seed Role và Permission hệ thống.
6.  Thiết kế Entity và Repository.
7.  Triển khai Service quản lý User, Role, Permission.
8.  Tích hợp Spring Security và kiểm tra Permission.
9.  Kiểm thử các trường hợp bảo mật, đặc biệt là gán/thu hồi Role và bảo
    vệ ADMIN cuối cùng.

**Nguyên tắc:** Chỉ chuyển sang bước tiếp theo sau khi thiết kế hiện tại
được review và xác nhận.
