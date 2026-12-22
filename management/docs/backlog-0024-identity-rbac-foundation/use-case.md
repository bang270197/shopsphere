# Use cases — Identity: nền dữ liệu RBAC

> **Đã được cập nhật bởi ticket 0025 (2026-12-22):** bảng `users` có thêm `full_name`, `phone`, `gender`, `birth_date` và `SecurityEventType` có 11 giá trị (ADR 0011). Bản hiện hành: `backend/documents/architecture/02-identity-data-model.md` và `docs/backlog-0025-identity-entity-finalization/`.

**Ticket:** [backlog/0024-identity-rbac-foundation.md](../../backlog/0024-identity-rbac-foundation.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-22 (cập nhật Phase 4 theo Design v1.0)
**Test cases:** [test-cases.md](test-cases.md) · **API design:** [api-design-java-api.md](api-design-java-api.md) · **Mô hình dữ liệu:** [02-identity-data-model.md](../../../backend/documents/architecture/02-identity-data-model.md)
**Thiết kế gốc:** [Identity & Access Database Design v1.0](../../decisions/ShopSphere_Identity_Access_Database_Design_v1.0.md) · [ADR 0009](../../decisions/0009-adopt-identity-access-design-v1.md)

## Summary
Lát cắt 1 của epic Identity & RBAC dựng nền dữ liệu cho mọi chức năng đăng ký, đăng nhập và phân quyền về sau: **6 bảng** trong schema `identity` (khóa chính UUID, xóa mềm bằng `deleted_at`), dữ liệu seed 3 vai trò, 12 quyền dạng `resource:action` và ma trận vai trò × quyền (`CUSTOMER` 3 / `STAFF` 3 / `ADMIN` 12), cùng entity, enum và repository. **Chưa có endpoint**, nên "người dùng" của lát này là các lát sau (service) và lập trình viên đọc tài liệu.

## Actors
- **Lập trình viên / Owner:** đọc mô hình dữ liệu để hiểu và xây các lát sau.
- **Service của `identity` (lát 2 trở đi):** dùng repository để đăng ký, đăng nhập, kiểm quyền.
- **Flyway:** chạy `V2` khi ứng dụng khởi động.

## Use cases

### UC-1 — Dựng schema và dữ liệu seed
- **Actor:** Flyway · **Preconditions:** DB Postgres đã có schema `identity` (từ `V1`) · **Trigger:** ứng dụng khởi động.
- **Main flow:** 1. Flyway áp `V2__identity_rbac.sql`. 2. Tạo 6 bảng. 3. Seed 3 vai trò, 12 quyền và các dòng `role_permissions`. 4. Hibernate `validate` đối chiếu entity với schema.
- **Alternative / error flows:** migration lỗi → ứng dụng không khởi động (Flyway chạy trong transaction nên không có schema nửa vời). DB dev đã chạy `V2` cũ → lỗi checksum, phải xóa DB dev (ADR 0009).
- **Postconditions:** 6 bảng; `CUSTOMER` 3 quyền, `STAFF` 3, `ADMIN` 12; không có bảng `refresh_tokens`.
- **Business rules:** `V1` không bị sửa; `ADMIN` được cấp quyền qua `role_permissions` (không có ngoại lệ vượt quyền).

```mermaid
flowchart TD
  A[Ứng dụng khởi động] --> B[Flyway áp V2]
  B --> C[Tạo 6 bảng trong schema identity]
  C --> D[Seed 3 vai trò, 12 quyền, ma trận 3/3/12]
  D --> E{Hibernate validate khớp entity?}
  E -- có --> F[Ứng dụng sẵn sàng]
  E -- không --> G[Dừng khởi động]
```

### UC-2 — DB tự bảo vệ tính đúng đắn dữ liệu
- **Actor:** service (lát sau) · **Preconditions:** schema đã dựng · **Trigger:** ghi dữ liệu vi phạm ràng buộc.
- **Main flow:** 1. Ghi người dùng/vai trò/sự kiện. 2. DB kiểm ràng buộc. 3. Vi phạm → DB từ chối.
- **Alternative / error flows:**
  - Email/username trùng (kể cả khác hoa/thường) với tài khoản chưa xóa → từ chối (`ux_users_email_lower`, `ux_users_username_lower`); nếu bản cũ đã xóa mềm thì được dùng lại.
  - Gán trùng vai trò đang hiệu lực, hoặc trùng cặp (vai trò, quyền) đang hiệu lực → từ chối; sau khi thu hồi (`deleted_at`) thì gán lại được.
  - `status` ngoài `ACTIVE/LOCKED/DISABLED`, `failed_login_attempts < 0`, `result` ngoài `SUCCESS/FAILURE`, `code` quyền không bằng `resource:action` → từ chối (check constraint).
  - `user_roles` trỏ tới user/vai trò không tồn tại → từ chối (FK).
  - `assigned_by`, `actor_user_id`, `user_security_events.user_id` là tham chiếu logic: ghi UUID bất kỳ vẫn được; xóa cứng user không đụng tới nhật ký.
- **Postconditions:** dữ liệu sai không vào được DB; nhật ký bảo mật không mất.
- **Business rules:** các ràng buộc do DB bảo đảm, không chỉ validation ở tầng Java; chỉ 4 FK nội bộ.

```mermaid
flowchart TD
  A[Ghi dữ liệu] --> B{Vi phạm ràng buộc?}
  B -- không --> C[Lưu thành công]
  B -- có --> D[DB từ chối: DataIntegrityViolation]
  E[Thu hồi vai trò/quyền] --> F[Đặt deleted_at, giữ dòng]
  F --> G[Cho phép gán lại bằng dòng mới]
```

### UC-3 — Quyền hiệu lực và truy vấn
- **Actor:** service của `identity` · **Preconditions:** có dữ liệu · **Trigger:** gọi repository.
- **Main flow:** 1. Tìm người dùng theo email/username (không phân biệt hoa/thường, chỉ chưa xóa). 2. Tính quyền hiệu lực = hợp quyền của mọi vai trò hiện hành (`findEffectiveCodesByUserId`). 3. Liệt kê sự kiện mới nhất trước, có phân trang.
- **Alternative / error flows:** không có quyền (không vai trò, hoặc bị loại do xóa mềm) → trả **tập rỗng**, không `null`. Có nhiều vai trò trùng quyền → mã không lặp.
- **Postconditions:** không thay đổi dữ liệu (chỉ đọc).
- **Business rules:** quyền hiệu lực chỉ tính khi user, `user_roles`, `roles`, `role_permissions`, `permissions` đều chưa xóa mềm; điều kiện `deleted_at IS NULL` viết rõ trong câu truy vấn.

```mermaid
flowchart TD
  U[userId] --> UC{User chưa xóa?}
  UC -- không --> E[Set rỗng]
  UC -- có --> R[user_roles hiện hành]
  R --> RO[roles chưa xóa]
  RO --> RP[role_permissions hiện hành]
  RP --> P[permissions chưa xóa]
  P --> T[Set mã quyền resource:action, không trùng]
```

### UC-4 — Không phá chức năng cũ
- **Actor:** lập trình viên · **Trigger:** `./mvnw -B verify`.
- **Main flow:** toàn bộ test cũ cùng `ModuleBoundaryTest` vẫn xanh; ứng dụng khởi động (Hibernate `validate` qua schema mới) và `/actuator/health` = `UP`; cấu hình có `hibernate.jdbc.time_zone=UTC`.
- **Business rules:** entity chỉ nằm trong `identity/domain`; không module nào khác phụ thuộc vào đó.

### UC-5 — Tài liệu khớp migration
- **Actor:** Owner · **Trigger:** đọc `02-identity-data-model.md`.
- **Main flow:** mọi bảng, cột, chỉ mục, ràng buộc trong tài liệu trùng `V2__identity_rbac.sql`; có ER 6 bảng, ma trận vai trò × quyền, bảng 10 loại sự kiện, mục entity base; mọi class và method viết tay có Javadoc tiếng Việt.
- **Business rules:** migration sau đổi bảng `identity` phải cập nhật tài liệu cùng thay đổi.

### UC-6 — Enum khớp DB
- **Actor:** lập trình viên · **Trigger:** viết service dùng trạng thái, vai trò, quyền.
- **Main flow:** dùng `UserStatus`, `SecurityEventResult`, `SecurityEventType`, `SystemRole`, `PermissionCode` thay cho chuỗi; entity lưu bằng `EnumType.STRING`; test bảo đảm enum và DB không lệch (mỗi `PermissionCode`/`SystemRole` có đúng một dòng seed; check constraint chấp nhận đúng tập giá trị enum).
- **Alternative flows:** `Role.code`/`Permission.code` là `String` (vai trò/quyền có thể tạo động); so sánh an toàn qua `SystemRole.matches`, `PermissionCode.fromCode`.
- **Business rules:** `PermissionCode.getCode()` là mã ổn định `resource:action`, không phụ thuộc `name()`.

## Non-functional notes
- **Bảo mật:** `password_hash` không bao giờ ra log hay `metadata`; `User.toString()` không in `passwordHash`.
- **Dữ liệu cá nhân:** `users` chỉ giữ username và email (hồ sơ cá nhân thuộc module khác, ADR 0009); chưa có endpoint nên chưa có đường lộ ra ngoài.
- **Hiệu năng:** unique/FK đều có chỉ mục; sự kiện theo người dùng có `(user_id, created_at DESC)`.

## Assumptions & open questions
- Assumption: UC-1..UC-6 theo cách gọi trong `test-cases.md`.
- Open (Owner, ADR 0009 điểm 2): tái sử dụng email/username sau xóa mềm đang được cho phép, chưa xác nhận về nghiệp vụ.
- Open (Owner, trước lát quản trị): sau `V2` chưa có tài khoản `ADMIN` nào; đề xuất tạo `ADMIN` đầu tiên từ biến môi trường.
- Open (Owner): hồ sơ khách hàng (họ tên, số điện thoại...) không còn trong `users`; cần quyết module chứa trước lát đăng ký.

## Out of scope
Mọi endpoint, JWT, băm mật khẩu, hồ sơ khách hàng, `refresh_tokens`, tài khoản `ADMIN` đầu tiên, `SecurityConfig`, frontend.

## Related
- API design: [api-design-java-api.md](api-design-java-api.md) · Ticket [0024](../../backlog/0024-identity-rbac-foundation.md) · ADR 0003, 0006, 0007, 0008, 0009
