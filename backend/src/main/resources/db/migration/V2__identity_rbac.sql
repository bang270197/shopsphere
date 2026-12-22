-- Module identity: nền dữ liệu RBAC theo "Identity & Access - Database Design v1.0" (ADR 0009).
-- 6 bảng trong schema identity; mọi khóa chính là uuid; xóa mềm bằng deleted_at (trừ nhật ký chỉ ghi thêm).
-- Chỉ 4 khóa ngoại nội bộ (user_roles và role_permissions); assigned_by, actor_user_id, user_id của sự kiện
-- là tham chiếu logic, không có khóa ngoại. Tài liệu: documents/architecture/02-identity-data-model.md
-- (phải cập nhật cùng migration này). Thời gian dùng timestamptz, ứng dụng xử lý theo UTC.

-- Tài khoản đăng nhập kèm hồ sơ khách (ADR 0011: full_name, phone, gender, birth_date ở lại trong users;
-- phone không unique). Email và username duy nhất (không phân biệt hoa/thường) trong các bản ghi chưa xóa.
CREATE TABLE identity.users (
    id                    uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    username              varchar(100) NOT NULL,
    email                 varchar(255) NOT NULL,
    password_hash         varchar(255) NOT NULL,
    full_name             varchar(150) NOT NULL,
    phone                 varchar(10)  NOT NULL,
    gender                varchar(10)  NULL,
    birth_date            date         NULL,
    status                varchar(30)  NOT NULL DEFAULT 'ACTIVE',
    failed_login_attempts int          NOT NULL DEFAULT 0,
    locked_until          timestamptz  NULL,
    password_changed_at   timestamptz  NULL,
    last_login_at         timestamptz  NULL,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now(),
    deleted_at            timestamptz  NULL,
    CONSTRAINT ck_users_phone CHECK (phone ~ '^0[0-9]{9}$'),
    CONSTRAINT ck_users_gender CHECK (gender IN ('MALE', 'FEMALE', 'OTHER')),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'LOCKED', 'DISABLED')),
    CONSTRAINT ck_users_failed_login_attempts CHECK (failed_login_attempts >= 0)
);
CREATE UNIQUE INDEX ux_users_username_lower ON identity.users (lower(username)) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX ux_users_email_lower ON identity.users (lower(email)) WHERE deleted_at IS NULL;
CREATE INDEX ix_users_status ON identity.users (status);

-- Danh mục vai trò. code là định danh ổn định; is_system/is_assignable chỉ hỗ trợ quản lý (bảo vệ thật ở service).
CREATE TABLE identity.roles (
    id            uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    code          varchar(50)  NOT NULL,
    name          varchar(100) NOT NULL,
    description   varchar(255) NULL,
    is_system     boolean      NOT NULL DEFAULT false,
    is_assignable boolean      NOT NULL DEFAULT true,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    deleted_at    timestamptz  NULL
);
CREATE UNIQUE INDEX ux_roles_code ON identity.roles (code) WHERE deleted_at IS NULL;

-- Danh mục quyền nhỏ nhất mà backend kiểm tra; code luôn bằng resource:action.
CREATE TABLE identity.permissions (
    id          uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    code        varchar(100) NOT NULL,
    name        varchar(100) NOT NULL,
    resource    varchar(50)  NOT NULL,
    action      varchar(50)  NOT NULL,
    description varchar(255) NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    deleted_at  timestamptz  NULL,
    CONSTRAINT ck_permissions_code CHECK (code = resource || ':' || action)
);
CREATE UNIQUE INDEX ux_permissions_code ON identity.permissions (code) WHERE deleted_at IS NULL;

-- Người dùng được gán vai trò nào. Thu hồi bằng deleted_at; không trùng cặp (user_id, role_id) đang hiệu lực.
CREATE TABLE identity.user_roles (
    id          uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid        NOT NULL REFERENCES identity.users (id),
    role_id     uuid        NOT NULL REFERENCES identity.roles (id),
    assigned_at timestamptz NOT NULL DEFAULT now(),
    assigned_by uuid        NULL,
    deleted_at  timestamptz NULL
);
CREATE UNIQUE INDEX ux_user_roles_active ON identity.user_roles (user_id, role_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_user_roles_user_id ON identity.user_roles (user_id);
CREATE INDEX ix_user_roles_role_id ON identity.user_roles (role_id);

-- Quyền nào thuộc vai trò nào. Thu hồi bằng deleted_at; không trùng cặp (role_id, permission_id) đang hiệu lực.
CREATE TABLE identity.role_permissions (
    id            uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    role_id       uuid        NOT NULL REFERENCES identity.roles (id),
    permission_id uuid        NOT NULL REFERENCES identity.permissions (id),
    assigned_at   timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz NULL
);
CREATE UNIQUE INDEX ux_role_permissions_active ON identity.role_permissions (role_id, permission_id)
    WHERE deleted_at IS NULL;
CREATE INDEX ix_role_permissions_role_id ON identity.role_permissions (role_id);
CREATE INDEX ix_role_permissions_permission_id ON identity.role_permissions (permission_id);

-- Nhật ký bảo mật chỉ ghi thêm. user_id có thể rỗng (đăng nhập sai với tài khoản không tồn tại).
-- Không check event_type ở DB vì danh sách loại sự kiện còn mở rộng.
CREATE TABLE identity.user_security_events (
    id            uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id       uuid         NULL,
    actor_user_id uuid         NULL,
    event_type    varchar(50)  NOT NULL,
    result        varchar(30)  NOT NULL,
    ip_address    varchar(45)  NULL,
    user_agent    varchar(500) NULL,
    description   varchar(500) NULL,
    metadata      jsonb        NOT NULL DEFAULT '{}',
    created_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_user_security_events_result CHECK (result IN ('SUCCESS', 'FAILURE'))
);
CREATE INDEX ix_user_security_events_user_created ON identity.user_security_events (user_id, created_at DESC);

-- Seed: 3 vai trò hệ thống.
INSERT INTO identity.roles (code, name, description, is_system, is_assignable) VALUES
    ('CUSTOMER', 'Khách hàng', 'Khách hàng mua sắm, không có quyền quản trị', true, true),
    ('STAFF', 'Nhân viên', 'Nhân viên vận hành cửa hàng', true, true),
    ('ADMIN', 'Quản trị viên', 'Quản trị viên, đặc quyền cao nhất', true, true);

-- Seed: 12 quyền dạng resource:action (mục 3.3 của thiết kế).
INSERT INTO identity.permissions (code, name, resource, action, description) VALUES
    ('product:read', 'Xem sản phẩm', 'product', 'read', 'Xem danh sách và chi tiết sản phẩm'),
    ('product:manage', 'Quản lý sản phẩm', 'product', 'manage', 'Thêm, sửa, xóa sản phẩm'),
    ('order:create', 'Tạo đơn hàng', 'order', 'create', 'Đặt đơn hàng mới'),
    ('order:read_own', 'Xem đơn của mình', 'order', 'read_own', 'Xem đơn hàng do chính mình đặt'),
    ('order:read', 'Xem đơn hàng', 'order', 'read', 'Xem mọi đơn hàng'),
    ('order:update', 'Cập nhật đơn hàng', 'order', 'update', 'Cập nhật trạng thái đơn hàng'),
    ('order:manage', 'Quản lý đơn hàng', 'order', 'manage', 'Quản lý toàn bộ đơn hàng'),
    ('inventory:manage', 'Quản lý tồn kho', 'inventory', 'manage', 'Xem và điều chỉnh tồn kho'),
    ('user:read', 'Xem người dùng', 'user', 'read', 'Xem tài khoản người dùng'),
    ('user:update', 'Cập nhật người dùng', 'user', 'update', 'Cập nhật tài khoản người dùng'),
    ('role:manage', 'Quản lý vai trò', 'role', 'manage', 'Tạo, sửa, gán và thu hồi vai trò'),
    ('permission:manage', 'Quản lý quyền', 'permission', 'manage', 'Gán và thu hồi quyền cho vai trò');

-- Seed: CUSTOMER 3 quyền.
INSERT INTO identity.role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM identity.roles r JOIN identity.permissions p
    ON p.code IN ('product:read', 'order:create', 'order:read_own')
WHERE r.code = 'CUSTOMER';

-- Seed: STAFF 3 quyền.
INSERT INTO identity.role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM identity.roles r JOIN identity.permissions p
    ON p.code IN ('product:read', 'order:read', 'order:update')
WHERE r.code = 'STAFF';

-- Seed: ADMIN cả 12 quyền (không có ngoại lệ "ADMIN vượt mọi kiểm tra": quyền được cấp qua role_permissions).
INSERT INTO identity.role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM identity.roles r CROSS JOIN identity.permissions p WHERE r.code = 'ADMIN';
