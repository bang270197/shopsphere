# Test cases — Identity: hoàn thiện entity (ticket 0025)

**Ticket:** [backlog/0025-identity-entity-finalization.md](../../backlog/0025-identity-entity-finalization.md) · **Source:** BA · **Date:** 2026-12-22
**Căn cứ:** [ADR 0011](../../decisions/0011-customer-profile-columns-stay-in-users.md), [ADR 0009](../../decisions/0009-adopt-identity-access-design-v1.md). Các TC này **thay** TC-03 (cột `users`) và TC-31/TC-34 liên quan của ticket 0024 khi chúng mâu thuẫn; mọi TC còn lại của 0024 vẫn phải đúng.

## Scope
Cột hồ sơ mới trong `users`, enum `Gender` và `REGISTERED`, và hành vi nghiệp vụ của entity. Chưa có endpoint: kiểm bằng SQL (`psql`) trên Postgres thật và test tự động (unit thuần không DB cho hành vi entity). Thời gian trong test dùng `Instant` cố định.

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 Schema | DB mới, Flyway chạy | Liệt kê cột `identity.users` | Đủ 16 cột: `id, username, email, password_hash, full_name, phone, gender, birth_date, status, failed_login_attempts, locked_until, password_changed_at, last_login_at, created_at, updated_at, deleted_at`; `full_name`, `phone` NOT NULL; `gender`, `birth_date` nullable |
| TC-02 | P0 | UC-1 | Như trên | Chèn user với `phone = '0912345678'`, `gender = 'FEMALE'`, `birth_date = '1990-05-20'` | Thành công |
| TC-03 | P0 | UC-1 | Như trên | Chèn user với `phone` 9 chữ số; `phone` 10 số không bắt đầu bằng 0; `phone = '09123456a8'` | Cả ba bị từ chối (`ck_users_phone`) |
| TC-04 | P1 | UC-1 | Như trên | Chèn user với `gender = 'X'` | Bị từ chối (`ck_users_gender`) |
| TC-05 | P1 | UC-1 | Như trên | Chèn hai user khác nhau cùng `phone` | Thành công (không unique) |
| TC-06 | P1 | UC-1 | Như trên | Chèn user thiếu `full_name` hoặc `phone` | Bị từ chối (NOT NULL) |
| TC-07 | P0 | UC-1 | Như trên | So 6 bảng, 3 vai trò, 12 quyền, ma trận 3/3/12, 4 FK, các unique có điều kiện | Không đổi so với ticket 0024 |
| TC-08 | P0 | UC-2 Enum | — | `Gender.values()`; lưu user `gender = FEMALE`, đọc cột bằng SQL | 3 giá trị; chuỗi `FEMALE` (STRING, không phải số) |
| TC-09 | P0 | UC-2 | — | `SecurityEventType.values()` | 11 giá trị, gồm `REGISTERED`; lưu sự kiện `REGISTERED` thành công (DB không check `event_type`) |
| TC-10 | P1 | UC-2 | — | Mọi `Gender` được check constraint chấp nhận; giá trị ngoài enum bị từ chối | Khớp |
| TC-11 | P0 | UC-3 Tạo user | — | `new User(username, email, hash, fullName, phone)` | `status = ACTIVE`, `failedLoginAttempts = 0`, `lockedUntil = null`; tham số null → `NullPointerException` |
| TC-12 | P1 | UC-3 | User mới | `updateProfile(fullName, phone, gender, birthDate)` | Bốn trường đổi đúng; `gender`/`birthDate` nhận `null` |
| TC-13 | P0 | UC-4 Đăng nhập sai | User mới, `maxAttempts = 5`, `lockFor = 15 phút` | `recordLoginFailure` 4 lần | Mỗi lần trả `false`; `failedLoginAttempts` = 1..4; `lockedUntil = null`; `status = ACTIVE` |
| TC-14 | P0 | UC-4 | Như trên, đã sai 4 lần | `recordLoginFailure` lần 5 tại `now` | Trả `true`; `lockedUntil = now + 15 phút`; `failedLoginAttempts` về 0; `status` vẫn `ACTIVE` |
| TC-15 | P0 | UC-4 | User đang khóa tạm | `canLogin(now)` với `now` trước `lockedUntil`; rồi `now` bằng và sau `lockedUntil` | `false`; sau đó `true` (hết khóa tự nhiên, `lockedUntil` bằng `now` coi như đã hết) |
| TC-16 | P0 | UC-4 | User đã sai 3 lần | `recordLoginSuccess(now)` | `lastLoginAt = now`; `failedLoginAttempts = 0`; `lockedUntil = null` |
| TC-17 | P1 | UC-4 | `maxAttempts = 1` | `recordLoginFailure` | Khóa ngay lần đầu, trả `true` |
| TC-18 | P1 | UC-4 | `maxAttempts <= 0` hoặc `lockFor` âm/zero hoặc tham số null | `recordLoginFailure` | Ném `IllegalArgumentException`/`NullPointerException`, trạng thái không đổi |
| TC-19 | P0 | UC-5 Trạng thái | User `ACTIVE` | `disable()`, `canLogin`; `lock()`, `canLogin` | `status = DISABLED`/`LOCKED`; cả hai `canLogin = false` |
| TC-20 | P0 | UC-5 | User `LOCKED` và đang khóa tạm với bộ đếm khác 0 | `activate()` | `status = ACTIVE`; `lockedUntil = null`; `failedLoginAttempts = 0`; `canLogin = true` |
| TC-21 | P0 | UC-5 | User `ACTIVE` đã `markDeleted` | `canLogin(now)` | `false` |
| TC-22 | P0 | UC-6 Mật khẩu | User mới | `changePassword("hashMoi", now)` | `passwordHash = "hashMoi"`; `passwordChangedAt = now` |
| TC-23 | P1 | UC-6 | — | `changePassword` với hash rỗng/blank/null | Bị từ chối, không đổi gì |
| TC-24 | P0 | UC-6 | — | `user.toString()` sau mọi thao tác trên | Không chứa `passwordHash`, `phone`, `fullName`; có id/username/email/status |
| TC-25 | P0 | UC-7 Role | — | `new Role("SUPPORT", "Hỗ trợ", "Mô tả", false, true)` | Trường đúng; `code`/`name` null → `NullPointerException` |
| TC-26 | P1 | UC-7 | Role vừa tạo | `updateDetails(name, description)`; `changeAssignable(false)` | Đổi đúng; `code` và `system` không đổi |
| TC-27 | P0 | UC-7 | — | Lưu `Role` mới vào DB thật rồi đọc bằng `RoleRepository` | Lưu được; `findByCodeAndDeletedAtIsNull` trả về |
| TC-28 | P0 | UC-8 Gán | — | Tạo `UserRole`/`RolePermission`, **trước khi lưu** đọc `getAssignedAt()`; lưu rồi đọc lại | Trước lưu `null`; sau lưu có giá trị, không đổi khi cập nhật lại |
| TC-29 | P0 | UC-8 | Một `UserRole` mới | `isActive()`; `revoke(at)`; `isActive()` | `true`; sau thu hồi `deletedAt = at` và `false` |
| TC-30 | P0 | UC-9 Không phá cũ | — | `sh ./mvnw -B verify`; `ModuleBoundaryTest`; `/actuator/health`; Javadoc tiếng Việt; tài liệu dữ liệu khớp migration | `BUILD SUCCESS`, số test tăng, 0 lỗi; `UP`; không thiếu Javadoc; mọi bảng/cột/ràng buộc/enum/hành vi trong tài liệu khớp code |

Priority: **P0** = phải qua mới giao · **P1** = nên qua · **P2** = tùy chọn. P0/P1 fail → `FAIL`.

## Test data
Dữ liệu giả: email `a@x.com`, username `alice`, `password_hash` giả `'x'`, SĐT `0912345678`, `Instant` cố định như `2026-12-22T10:00:00Z`. Không dùng dữ liệu thật.

## Out of scope
Endpoint, JWT, băm mật khẩu thật, validation tầng service (trim/lowercase email), module `customer`, sổ địa chỉ, tạo ADMIN đầu tiên, frontend.
