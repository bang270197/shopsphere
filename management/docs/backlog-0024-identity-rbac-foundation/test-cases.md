# Test cases — Identity: nền dữ liệu RBAC (theo Design v1.0)

**Ticket:** [backlog/0024-identity-rbac-foundation.md](../../backlog/0024-identity-rbac-foundation.md) · **Source:** BA · **Date:** 2026-12-22 (viết lại theo Phase 4, thay bản 20 case cũ)
**Thiết kế gốc:** [ShopSphere_Identity_Access_Database_Design_v1.0.md](../../decisions/ShopSphere_Identity_Access_Database_Design_v1.0.md) · [ADR 0009](../../decisions/0009-adopt-identity-access-design-v1.md)

## Scope
Mô hình dữ liệu của module `identity` (6 bảng) trong Postgres thật qua Flyway `V2` (viết lại), entity và repository. Chưa có endpoint nên kiểm bằng SQL (`psql`) và test tự động của `java-api`. Môi trường: dev local, Postgres 16.

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 Dựng schema | DB mới, đã chạy Flyway | Liệt kê bảng trong schema `identity` | Đúng 6 bảng: `users`, `roles`, `user_roles`, `permissions`, `role_permissions`, `user_security_events`; **không có** `refresh_tokens` |
| TC-02 | P0 | UC-1 | Như trên | Kiểm kiểu cột `id` của cả 6 bảng | Tất cả `uuid` |
| TC-03 | P0 | UC-1 | Như trên | Kiểm cột của `users` | Có `username`, `email`, `password_hash`, `status`, `failed_login_attempts`, `locked_until`, `password_changed_at`, `last_login_at`, `created_at`, `updated_at`, `deleted_at`; **không có** `full_name`, `phone`, `gender`, `birth_date`, `active` |
| TC-04 | P0 | UC-1 | Như trên | `select code,is_system,is_assignable from identity.roles` | `CUSTOMER`, `STAFF`, `ADMIN`; cả 3 `is_system = true` |
| TC-05 | P0 | UC-1 | Như trên | Liệt kê `permissions` | Đúng 12 mã: `product:read`, `product:manage`, `order:create`, `order:read_own`, `order:read`, `order:update`, `order:manage`, `inventory:manage`, `user:read`, `user:update`, `role:manage`, `permission:manage`; mỗi dòng `code = resource \|\| ':' \|\| action` |
| TC-06 | P0 | UC-1 | Như trên | Đếm quyền hiệu lực của từng vai trò qua `role_permissions` (`deleted_at is null`) | `CUSTOMER` 3 (`product:read`, `order:create`, `order:read_own`); `STAFF` 3 (`product:read`, `order:read`, `order:update`); `ADMIN` 12 |
| TC-07 | P0 | UC-2 Ràng buộc | Có user `a@x.com`, username `alice` (chưa xóa) | Chèn user email `A@X.com`; rồi chèn user username `ALICE` | Cả hai bị DB từ chối (unique có điều kiện, không phân biệt hoa/thường) |
| TC-08 | P0 | UC-2 | User `a@x.com` đã soft delete (`deleted_at` có giá trị) | Chèn user mới email `a@x.com` | Thành công (partial unique cho phép tái sử dụng) |
| TC-09 | P0 | UC-2 | User có vai trò `STAFF` đang hiệu lực | Gán `STAFF` lần nữa cho cùng user | DB từ chối (unique `(user_id, role_id)` có điều kiện) |
| TC-10 | P0 | UC-2 | Mapping `STAFF` của user đã thu hồi (`deleted_at` có giá trị) | Gán lại `STAFF` | Thành công; có 2 dòng (1 đã thu hồi, 1 hiệu lực) |
| TC-11 | P1 | UC-2 | Role `STAFF` đã có quyền `product:read` hiệu lực | Gán trùng `(role_id, permission_id)` | DB từ chối; sau khi thu hồi (`deleted_at`) thì gán lại được |
| TC-12 | P1 | UC-2 | — | Chèn user với `status = 'FOO'`; `failed_login_attempts = -1` | Cả hai bị từ chối (check constraint) |
| TC-13 | P1 | UC-2 | — | Chèn `user_security_events` với `result = 'MAYBE'` | Bị từ chối (check constraint) |
| TC-14 | P1 | UC-2 | — | Chèn permission có `code` không khớp `resource:action` | Bị từ chối (check constraint) |
| TC-15 | P0 | UC-2 | — | Chèn `user_roles` với `user_id` hoặc `role_id` không tồn tại | Bị từ chối (FK nội bộ) |
| TC-16 | P0 | UC-2 | — | Chèn `user_roles.assigned_by` và `user_security_events.actor_user_id`/`user_id` bằng UUID ngẫu nhiên không có trong `users` | Thành công (tham chiếu logic, không FK) |
| TC-17 | P1 | UC-2 | Có sự kiện của một user | Xóa cứng dòng user (chỉ ở DB test) | Sự kiện vẫn còn nguyên, `user_id` không đổi |
| TC-18 | P0 | UC-3 Quyền hiệu lực | User có `ADMIN` | `PermissionRepository` lấy mã quyền hiệu lực | Đúng 12 mã |
| TC-19 | P0 | UC-3 | User chỉ có `CUSTOMER` | Như trên | 3 mã; user không có vai trò nào → `Set` rỗng, không `null` |
| TC-20 | P1 | UC-3 | User có `CUSTOMER` và `STAFF` | Như trên | 5 mã (hợp, `product:read` không trùng) |
| TC-21 | P0 | UC-3 | User có `STAFF`, mapping `user_roles` đã thu hồi | Như trên | Không tính quyền của `STAFF` |
| TC-22 | P0 | UC-3 | Role `STAFF` soft delete; permission `order:update` soft delete; mapping `role_permissions` soft delete (3 trường hợp riêng) | Như trên | Mỗi trường hợp: quyền tương ứng **không** xuất hiện |
| TC-23 | P0 | UC-3 | User bị soft delete | Như trên | `Set` rỗng |
| TC-24 | P1 | UC-3 | User email `A@x.com` (chưa xóa) và một user đã soft delete cùng email | `findByEmail...IgnoreCase` | Chỉ trả user chưa xóa; user đã xóa không bị tìm thấy |
| TC-25 | P1 | UC-3 | Nhiều sự kiện của một user | Truy vấn theo `user_id` có `Pageable` | Mới nhất trước, phân trang đúng |
| TC-26 | P0 | UC-4 Không phá cũ | — | `./mvnw -B verify` | `BUILD SUCCESS`; `ModuleBoundaryTest` xanh; số test ghi rõ |
| TC-27 | P0 | UC-4 | — | Chạy ứng dụng profile `dev`, `GET /actuator/health` | `UP`; Hibernate `validate` qua với schema mới |
| TC-28 | P1 | UC-4 | — | Đọc cấu hình | Có `hibernate.jdbc.time_zone=UTC`; cột thời gian là `timestamptz` |
| TC-29 | P1 | UC-5 Tài liệu | — | Đối chiếu `02-identity-data-model.md` với `V2__identity_rbac.sql` | Từng bảng, cột, chỉ mục, ràng buộc khớp; có ER Mermaid 6 bảng, ma trận vai trò × quyền, loại sự kiện (10 giá trị của Design v1.0); không còn nhắc `refresh_tokens` như bảng hiện hành |
| TC-30 | P1 | UC-5 | — | Kiểm Javadoc trên class/method viết tay mới | Mọi class và method viết tay có Javadoc tiếng Việt (ADR 0006) |
| TC-31 | P1 | UC-5 | — | `toString()` của `User` | Không chứa `password_hash` (đã có test) |
| TC-32 | P0 | UC-6 Enum | Lưu user `status = DISABLED`, event `result = FAILURE`, `eventType = LOGIN_FAILED` | Đọc cột bằng SQL | Chuỗi đúng `DISABLED`, `FAILURE`, `LOGIN_FAILED` (lưu bằng `STRING`, không phải số thứ tự) |
| TC-33 | P0 | UC-6 | — | Đối chiếu enum với DB | Mọi `PermissionCode` có đúng một dòng trong `permissions` (đúng `code`, `resource`, `action`); mọi `SystemRole` có một dòng trong `roles`; mọi `UserStatus` và `SecurityEventResult` được check constraint chấp nhận, và check constraint không chấp nhận giá trị ngoài enum |
| TC-34 | P1 | UC-6 | — | Đọc `PermissionCode`, `SystemRole` | Có Javadoc tiếng Việt; `PermissionCode.getCode()` trả `resource:action` ổn định, không phụ thuộc `name()` |

Priority: **P0** = phải qua mới giao · **P1** = nên qua · **P2** = tùy chọn. P0/P1 fail → verdict `FAIL`.

## Test data
Chỉ dữ liệu giả trong test (email `a@x.com`, username `alice`, `password_hash` giả `'x'`). Không dùng thông tin thật.

## Out of scope
Endpoint, JWT, băm mật khẩu thật, hồ sơ khách hàng (họ tên, số điện thoại…), `refresh_tokens`, tài khoản `ADMIN` đầu tiên, frontend, hiệu năng.
