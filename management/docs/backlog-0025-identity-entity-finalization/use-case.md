# Use cases — Identity: hoàn thiện entity (hồ sơ khách, hành vi nghiệp vụ)

**Ticket:** [backlog/0025-identity-entity-finalization.md](../../backlog/0025-identity-entity-finalization.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-22
**Test cases:** [test-cases.md](test-cases.md) · **API design:** [api-design-java-api.md](api-design-java-api.md) · **Mô hình dữ liệu:** [02-identity-data-model.md](../../../backend/documents/architecture/02-identity-data-model.md)
**Quyết định:** [ADR 0011](../../decisions/0011-customer-profile-columns-stay-in-users.md) (thay một phần [ADR 0009](../../decisions/0009-adopt-identity-access-design-v1.md))

## Summary
Chốt thiết kế entity của module `identity` trước khi làm API: `users` có thêm bốn cột hồ sơ khách (`full_name`, `phone`, `gender`, `birth_date`), enum `Gender`, sự kiện `REGISTERED`, và entity có hành vi nghiệp vụ (đăng nhập sai và khóa tạm, trạng thái, đổi mật khẩu, tạo/sửa vai trò, gán và thu hồi). **Chưa có endpoint**: các lát API chỉ việc gọi method của entity. "Người dùng" của lát này là service ở các lát sau.

## Actors
- **Service của `identity` (lát đăng ký, đăng nhập, quản trị):** gọi method của entity, truyền thời điểm `now` và ngưỡng khóa.
- **Lập trình viên / Owner:** đọc tài liệu dữ liệu để xây các lát sau.
- **Flyway / Hibernate:** áp `V2` đã sửa và `validate` entity với schema.

## Use cases

### UC-1 — Schema `users` có hồ sơ khách
- **Actor:** Flyway · **Trigger:** ứng dụng khởi động trên DB mới.
- **Main flow:** 1. Flyway áp `V2` (sửa tại chỗ). 2. `users` có 16 cột. 3. Hibernate `validate` khớp entity.
- **Alternative / error flows:** `phone` không khớp `^0[0-9]{9}$` → `ck_users_phone` từ chối; `gender` ngoài `MALE/FEMALE/OTHER` → `ck_users_gender` từ chối; thiếu `full_name`/`phone` → NOT NULL từ chối; hai tài khoản cùng `phone` → được (không unique). DB dev đã chạy `V2` cũ → lỗi checksum, xóa DB dev.
- **Postconditions:** 6 bảng, seed 3 vai trò / 12 quyền / ma trận 3-3-12, 4 FK không đổi.
- **Business rules:** `V1` không đổi, không thêm `V3` (V2 chưa commit, ADR 0011).

```mermaid
flowchart TD
  A[Ghi users] --> B{full_name, phone có?}
  B -- không --> X[Từ chối NOT NULL]
  B -- có --> C{phone khớp 0 + 9 số?}
  C -- không --> Y[Từ chối ck_users_phone]
  C -- có --> D{gender null hoặc MALE/FEMALE/OTHER?}
  D -- không --> Z[Từ chối ck_users_gender]
  D -- có --> E[Lưu]
```

### UC-2 — Enum `Gender` và sự kiện `REGISTERED`
- **Actor:** service · **Main flow:** dùng `Gender` (lưu `STRING`) cho `users.gender`; ghi sự kiện `REGISTERED` khi đăng ký (11 giá trị `SecurityEventType`).
- **Business rules:** check `ck_users_gender` khớp đúng enum; DB không check `event_type`.

### UC-3 — Tạo tài khoản và cập nhật hồ sơ
- **Actor:** service đăng ký · **Main flow:** 1. `new User(username, email, passwordHash, fullName, phone)`: `ACTIVE`, bộ đếm 0, không khóa. 2. `updateProfile(...)` đặt hoặc xóa `gender`/`birthDate`.
- **Alternative / error flows:** tham số bắt buộc null → `NullPointerException`.
- **Business rules:** entity không băm mật khẩu, không cắt khoảng trắng hay hạ chữ thường email (việc của service, ADR 0011).

### UC-4 — Đăng nhập sai và khóa tạm
- **Actor:** service đăng nhập · **Main flow:** 1. Kiểm `canLogin(now)`. 2. Sai mật khẩu → `recordLoginFailure(now, max, lockFor)`; trả `true` nếu vừa bị khóa. 3. Đúng → `recordLoginSuccess(now)`.
- **Alternative / error flows:** `max <= 0`, `lockFor` không dương → `IllegalArgumentException`, không đổi trạng thái. Khóa tạm tự hết khi `now >= lockedUntil`.
- **Business rules:** đạt ngưỡng thì `lockedUntil = now + lockFor`, bộ đếm về 0, **`status` vẫn `ACTIVE`**.

```mermaid
flowchart TD
  A[Đăng nhập] --> B{canLogin now?}
  B -- không --> R[Từ chối: khóa, vô hiệu hoặc đã xóa]
  B -- có --> C{Mật khẩu đúng?}
  C -- đúng --> S[recordLoginSuccess: lastLoginAt, xóa bộ đếm và khóa tạm]
  C -- sai --> F[recordLoginFailure]
  F --> G{Đạt ngưỡng?}
  G -- có --> L[lockedUntil = now + lockFor, bộ đếm 0, trả true]
  G -- không --> N[Bộ đếm + 1, trả false]
```

### UC-5 — Trạng thái do ADMIN đặt
- **Actor:** service quản trị · **Main flow:** `disable()` → `DISABLED`; `lock()` → `LOCKED`; `activate()` → `ACTIVE` và xóa khóa tạm, bộ đếm.
- **Business rules:** `canLogin` = chưa xóa mềm, `ACTIVE` và không khóa tạm.

```mermaid
stateDiagram-v2
    [*] --> ACTIVE
    ACTIVE --> LOCKED: lock
    ACTIVE --> DISABLED: disable
    LOCKED --> ACTIVE: activate
    DISABLED --> ACTIVE: activate
```

### UC-6 — Đổi mật khẩu
- **Actor:** service · **Main flow:** `changePassword(newHash, now)` đặt hash mới và `passwordChangedAt`.
- **Alternative / error flows:** hash rỗng hoặc blank → `IllegalArgumentException`; null → `NullPointerException`; không đổi gì.
- **Business rules:** `toString()` của `User` không in `passwordHash`, `phone`, `fullName`.

### UC-7 — Vai trò tạo và sửa được
- **Actor:** service quản trị · **Main flow:** `new Role(code, name, description, system, assignable)`, `updateDetails`, `changeAssignable`; lưu và tìm lại bằng `findByCodeAndDeletedAtIsNull`.
- **Business rules:** cấm xóa/đổi mã vai trò hệ thống thực thi ở service; `Permission` chỉ đọc.

### UC-8 — Gán và thu hồi
- **Actor:** service quản trị · **Main flow:** `UserRole`/`RolePermission` mới có `assignedAt = null`, `@PrePersist` đặt khi lưu lần đầu; `isActive()`; `revoke(at)` xóa mềm.

### UC-9 — Không phá chức năng cũ
- **Main flow:** `sh ./mvnw -B verify` xanh (kể cả `ModuleBoundaryTest`), `/actuator/health` = `UP`, tài liệu dữ liệu khớp migration, Javadoc tiếng Việt đầy đủ.

## Non-functional notes
- **Dữ liệu cá nhân:** `full_name`, `phone`, `email` nằm trong `users`; không ghi vào log, `toString`, hay `metadata` của sự kiện bảo mật.
- **Kiểm thử được:** thời gian luôn là tham số, test dùng `Instant` cố định.

## Assumptions & open questions
- Assumption: ngưỡng đăng nhập sai và thời gian khóa do service đăng nhập chọn (entity nhận tham số).
- Open (lát đăng ký): định dạng `phone` chỉ kiểm ở DB; service nên kiểm trước để trả lỗi thân thiện.
- Open: quy tắc chuẩn hóa email/username (ADR 0011) do service đăng ký thực thi.

## Out of scope
Mọi endpoint, JWT, băm mật khẩu thật, `ErrorCode`/MapStruct, module `customer`, sổ địa chỉ, tạo ADMIN đầu tiên, frontend.

## Related
API design: [api-design-java-api.md](api-design-java-api.md) · Ticket [0025](../../backlog/0025-identity-entity-finalization.md) · ADR 0006, 0008, 0009, 0011
