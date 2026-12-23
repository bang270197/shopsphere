# ADR 0009: Dùng "Identity & Access — Database Design v1.0" làm thiết kế gốc của module identity

**Status:** Accepted
**Date:** 2026-12-22
**Owner:** <the Owner>
**Bị thay một phần bởi:** [ADR 0011](0011-customer-profile-columns-stay-in-users.md) (cột hồ sơ trong `users`).
**Bị thay một phần bởi:** [ADR 0015](0015-register-api-contract-and-api-conventions.md) (không tái dùng username/email) và [ADR 0013](0013-identity-security-principles.md) (thêm `refresh_tokens`, mở rộng loại sự kiện).
**Supersedes (một phần):** [ADR 0007](0007-rbac-standard-model.md) — phần danh sách bảng, cột, quy tắc xóa, mã quyền và hạn chế token.

## Context

Owner cung cấp tài liệu thiết kế đầy đủ [`ShopSphere_Identity_Access_Database_Design_v1.0.md`](ShopSphere_Identity_Access_Database_Design_v1.0.md) và yêu cầu sửa phần đã build ở ticket 0024 theo tài liệu này. Bản đã build (theo spec `docs/superpowers/specs/2026-12-22-identity-rbac-design.md`) khác tài liệu ở nhiều điểm: 7 bảng có `refresh_tokens`, khóa nhỏ (`smallint`) cho roles/permissions, bảng nối khóa kép, xóa cứng, mã quyền dạng `products.manage`, hồ sơ cá nhân nằm trong `users`.

## Decision

Tài liệu v1.0 là **nguồn sự thật** cho dữ liệu `identity`. Mô hình RBAC (A) của ADR 0007 giữ nguyên. Thay đổi so với bản đã build:

- **6 bảng** (bỏ `refresh_tokens`): `users`, `roles`, `user_roles`, `permissions`, `role_permissions`, `user_security_events`. `refresh_tokens`, `password_reset_tokens`, `user_sessions`, `login_attempts` chỉ thêm khi chức năng thật sự cần. Hệ quả: lát "làm mới token" tạm hoãn, bắt đầu bằng access token.
- **Mọi khóa chính là UUID**; `user_roles` và `role_permissions` có khóa chính UUID riêng (không dùng khóa kép).
- **Soft delete** bằng `deleted_at` cho `users`, `roles`, `permissions`, `user_roles`, `role_permissions`; **unique có điều kiện** (`WHERE deleted_at IS NULL`). `user_security_events` chỉ ghi thêm.
- **Chỉ 4 FK nội bộ**: `user_roles` → `users`/`roles`, `role_permissions` → `roles`/`permissions`. `assigned_by`, `actor_user_id`, `user_security_events.user_id` là tham chiếu logic, **không FK**.
- **`users`**: có `username`, `status` (`ACTIVE`/`LOCKED`/`DISABLED`), `failed_login_attempts`, `password_changed_at`; **không còn** `full_name`, `phone`, `gender`, `birth_date` (hồ sơ khách thuộc module khác, xem Consequences).
- **Mã quyền** dạng `resource:action` (ví dụ `product:read`); kiểm tra bằng `hasAuthority('order:update')`. Không có ngoại lệ "ADMIN vượt mọi kiểm tra": `ADMIN` được cấp quyền qua `role_permissions`.
- **Timestamp** `TIMESTAMPTZ`, ứng dụng xử lý theo UTC.

### Cách giải các điểm mở ở mục 11 của tài liệu (PM chọn mặc định, Owner có thể đổi)

| # | Điểm mở | Mặc định |
|---|---|---|
| 1 | Hoa/thường của username, email | Không phân biệt: unique trên `lower(...)` có điều kiện `deleted_at IS NULL` |
| 2 | Tái sử dụng username/email sau soft delete | Cho phép (đúng đề xuất partial unique của tài liệu); **chưa xác nhận về mặt nghiệp vụ** |
| 3 | Ngưỡng đăng nhập sai / khóa | **Owner chốt 2026-12-22: 5 lần sai liên tiếp thì khóa tạm 15 phút**, cấu hình được qua `@ConfigurationProperties` (`maxFailedAttempts = 5`, `lockDuration = 15m`); hết thời gian tự mở khóa, ADMIN mở sớm bằng `activate()`; khóa tạm chỉ đặt `locked_until`, `status` giữ `ACTIVE` |
| 4 | ADMIN tự thu hồi Role ADMIN của mình | Mặc định **không cho** (an toàn); quyết ở lát quản trị người dùng, không ảnh hưởng schema |
| 5 | Role/Permission đang gán bị vô hiệu hóa | Không tính vào quyền hiệu lực (mục 10.6 của tài liệu) |
| 6 | Thời gian lưu nhật ký / ẩn danh IP | Chưa làm; không ảnh hưởng schema hiện tại |
| 7 | Danh sách Permission chính thức | Seed đúng danh sách minh họa của mục 3.3 (12 mã) và `ADMIN` được cấp **cả 12** (vì không có ngoại lệ vượt quyền); mỗi module bổ sung quyền bằng migration riêng khi thiết kế API của nó |

Các lựa chọn DDL không được tài liệu ghi (PM quyết): `username` `NOT NULL`; `user_security_events.user_id` cho phép `NULL` (đăng nhập sai với tài khoản không tồn tại); `metadata` `jsonb NOT NULL DEFAULT '{}'`; check constraint cho `status` (3 giá trị), `result` (`SUCCESS`/`FAILURE`), `failed_login_attempts >= 0`, và `permissions.code = resource || ':' || action`; **không** check `event_type` ở DB (danh sách còn mở rộng); không index `actor_user_id` (chưa có nhu cầu tra cứu).

## Alternatives considered

- **Giữ bản đã build (7 bảng, khóa nhỏ):** gọn hơn nhưng trái với tài liệu thiết kế mà Owner đã thống nhất.
- **Thêm migration `V3` biến đổi bản cũ sang bản mới:** giữ lịch sử, nhưng `V2` chưa từng được commit hay áp dụng ngoài DB tạm của QA, nên chỉ sinh thêm phức tạp. **Viết lại `V2` tại chỗ.**

## Consequences

- **`V2` được viết lại tại chỗ.** Dev nào đã chạy ứng dụng với `V2` cũ phải xóa DB dev (lỗi checksum của Flyway). Từ lúc Owner commit, `V2` mới là bất biến.
- **Hồ sơ khách hàng (họ tên, số điện thoại, giới tính, ngày sinh, địa chỉ) không còn trong `users`.** Tài liệu v1.0 nhắc tới schema `customer` nhưng ADR 0003 chưa có module này. Cần Owner quyết trước lát **đăng ký** (frontend đang gửi `name`, `phone`) — xem `CANDIDATES.md`.
- Tên schema trong tài liệu (`customer`, `ordering`) khác tên module trong ADR 0003 (`cart`, `order`) — cần đối chiếu khi tới các module đó.
- Hợp đồng frontend (11 mã quyền dạng `products.manage`, đăng nhập bằng email) phải được ánh xạ sang mã `resource:action` và `username` khi nối frontend với backend thật.
- Lát "làm mới token và đăng xuất" tạm hoãn; spec và ADR 0007 giữ nguyên làm lịch sử.

*2026-12-22: tài liệu gốc `ShopSphere_Identity_Access_Database_Design_v1.0.md` được khôi phục nguyên văn vào cùng thư mục này (lúc đó file biến mất khỏi repo). Hai chỗ lệch có chủ ý so với tài liệu: bốn cột hồ sơ trong `users` (ADR 0011) và danh sách loại sự kiện có thêm `REGISTERED` (ADR 0011).*
