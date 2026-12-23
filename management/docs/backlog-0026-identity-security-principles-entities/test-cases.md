# Test cases — Identity: nguyên tắc bảo mật trong entity (ticket 0026)

**Ticket:** [backlog/0026-identity-security-principles-entities.md](../../backlog/0026-identity-security-principles-entities.md) · **Source:** BA · **Date:** 2026-12-22
**Căn cứ:** [ADR 0013](../../decisions/0013-identity-security-principles.md). Các TC này **thay** những TC của 0024/0025 nói "đúng 6 bảng", "không có `refresh_tokens`", "4 FK nội bộ", "10/11 loại sự kiện" khi mâu thuẫn; mọi TC khác của 0024/0025 vẫn phải đúng.

## Scope
Bảng `refresh_tokens` (migration `V3`), entity/repository `RefreshToken`, `@SQLRestriction` cho 5 entity xóa mềm, 22 loại sự kiện, cờ quyền chỉ-ADMIN. Chưa có endpoint: kiểm bằng SQL (`psql`) trên Postgres thật và test tự động (unit thuần không DB cho hành vi entity, `@DataJpaTest` cho repository). Thời gian dùng `Instant` cố định.

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 Schema | DB mới, Flyway chạy V1+V2+V3 | Liệt kê bảng trong schema `identity` | Đúng 7 bảng: 6 bảng cũ + `refresh_tokens`; `flyway_schema_history` có V1, V2, V3 thành công; V2 không đổi (checksum như đã commit) |
| TC-02 | P0 | UC-1 | Như trên | Cột của `refresh_tokens` | Đúng 10 cột: `id uuid`, `user_id uuid NN`, `family_id uuid NN`, `token_hash varchar(64) NN`, `expires_at timestamptz NN`, `revoked_at timestamptz`, `replaced_by uuid`, `ip_address varchar(45)`, `user_agent varchar(500)`, `created_at timestamptz NN DEFAULT now()` |
| TC-03 | P0 | UC-1 | Như trên | Chèn hai dòng cùng `token_hash`; chèn `token_hash` 65 ký tự | Cả hai bị từ chối (`ux_refresh_tokens_token_hash`; `varchar(64)`) |
| TC-04 | P0 | UC-1 | Như trên | Chèn `refresh_tokens` với `user_id` không tồn tại; liệt kê FK của schema `identity` | Bị từ chối (FK); tổng đúng **5** FK nội bộ (4 cũ + `refresh_tokens.user_id`); `replaced_by` **không** là FK |
| TC-05 | P1 | UC-1 | Như trên | Chèn `expires_at <= created_at` | Bị từ chối (`ck_refresh_tokens_expiry`) |
| TC-06 | P1 | UC-1 | Như trên | Chỉ mục | Có `ix_refresh_tokens_user_id`, `ix_refresh_tokens_family_id` |
| TC-07 | P0 | UC-1 | Như trên | So 6 bảng cũ, seed (3 vai trò, 12 quyền, ma trận 3/3/12), 4 FK cũ, partial unique | Không đổi |
| TC-08 | P0 | UC-2 Enum | — | `SecurityEventType.values()`; lưu từng giá trị mới (`ACCESS_DENIED`, `TOKEN_REUSE_DETECTED`...) và đọc cột bằng SQL | Đúng 22 giá trị gồm 12 giá trị mới; chuỗi lưu đúng tên enum (STRING) |
| TC-09 | P0 | UC-2 | — | `PermissionCode.isAdminOnly()` cho 12 mã | `true` đúng cho `ROLE_MANAGE` và `PERMISSION_MANAGE`; `false` cho 10 mã còn lại |
| TC-10 | P1 | UC-2 | — | `Role.isSystemAdmin()` với role mã `ADMIN`, `STAFF`, `admin`, `SUPPORT` | `true` chỉ với `ADMIN` (khớp `SystemRole.ADMIN`, phân biệt hoa/thường) |
| TC-11 | P0 | UC-3 RefreshToken | — | `new RefreshToken(userId, familyId, hash, expiresAt, ip, ua)`; truyền `null` cho 4 tham số đầu | `revokedAt = null`, `replacedBy = null`; `null` → `NullPointerException`; `ipAddress`/`userAgent` được phép null; lưu vào DB thì `id` và `createdAt` được đặt |
| TC-12 | P0 | UC-3 | Token `expiresAt = T` | `isUsable(now)` với `now` trước `T`, bằng `T`, sau `T`; token đã `revoke` | `true`; `false` (biên: đúng bằng `T` là hết hạn); `false`; `false` |
| TC-13 | P0 | UC-3 | Token chưa thu hồi | `revoke(t1)` rồi `revoke(t2)` | `revokedAt = t1` (lần hai không ghi đè); `isUsable` = false |
| TC-14 | P0 | UC-3 | Token mới | `rotate(newId, now)`; `isReplaced()`; `revoke(later)` | Đã thu hồi tại `now`, `replacedBy = newId`, `isReplaced = true`; `revoke` sau đó không đổi `revokedAt`; `rotate(null, ...)` → `NullPointerException` |
| TC-15 | P0 | UC-3 | — | `toString()` của token | Không chứa `tokenHash`; không chứa `ipAddress`/`userAgent` |
| TC-16 | P0 | UC-4 Repository | Có token hash `h1` | `findByTokenHash("h1")`, `findByTokenHash("x")` | Tìm thấy; rỗng |
| TC-17 | P1 | UC-4 | Hai chuỗi `F1` (2 token) và `F2` (1 token) | `findAllByFamilyId(F1)` | Đúng 2 token của `F1` |
| TC-18 | P0 | UC-4 | User A có 2 token hoạt động + 1 đã thu hồi; user B có 1 token hoạt động | `revokeAllActiveByUserId(A, now)` | Trả 2; token đã thu hồi giữ nguyên mốc cũ; token của B không đổi |
| TC-19 | P0 | UC-4 | Chuỗi `F1` có 1 token đã bị thay thế, 1 token hoạt động; chuỗi `F2` hoạt động | `revokeFamily(F1, now)` | Trả số token chưa thu hồi của `F1`; mọi token `F1` đã thu hồi; `F2` không đổi |
| TC-20 | P0 | UC-5 Soft delete | Mỗi entity (`User`, `Role`, `Permission`, `UserRole`, `RolePermission`) có một bản ghi đã `markDeleted` và một bản ghi hiện hành | `findById(đãXóa)`, `findAll()`, `existsById(đãXóa)`, `count()` (xóa persistence context trước khi đọc) | `findById` rỗng; `findAll` chỉ có bản ghi hiện hành; `existsById` false; `count` chỉ đếm hiện hành — cho cả 5 entity |
| TC-21 | P0 | UC-5 | Seed + dữ liệu thử | Chạy lại `findEffectiveCodesByUserId` với các tình huống đã có (thu hồi mapping, xóa mềm role/permission/role_permission/user) | Kết quả như trước (xanh): lọc tường minh vẫn đúng |
| TC-22 | P1 | UC-5 | Một `user_roles` đã thu hồi | Đọc bằng `JdbcTemplate` (native) | Bản ghi vẫn còn trong DB (xóa mềm không xóa vật lý); đường xem lịch sử là native có chủ đích |
| TC-23 | P0 | UC-6 Không phá cũ | — | `sh ./mvnw -B clean verify`; `ModuleBoundaryTest`; `/actuator/health`; Javadoc tiếng Việt trên class/method viết tay mới | `BUILD SUCCESS`, số test tăng, 0 lỗi; `UP`; không thiếu Javadoc |
| TC-24 | P1 | UC-6 | — | Đối chiếu `02-identity-data-model.md` với `V1..V3` | Có 7 bảng trong ER, mục `refresh_tokens`, chiến lược JWT, 22 loại sự kiện, 5 FK, `@SQLRestriction`, `adminOnly`; mọi cột/ràng buộc/chỉ mục khớp migration |

Priority: **P0** = phải qua mới giao · **P1** = nên qua · **P2** = tùy chọn. P0/P1 fail → `FAIL`.

## Test data
Dữ liệu giả: email `a@x.com`, username `alice`, `password_hash` giả `'x'`, SĐT `0912345678`, `token_hash` giả 64 ký tự hex, `Instant` cố định như `2026-12-22T10:00:00Z`.

## Out of scope
Endpoint, ký/đọc JWT, `PasswordEncoder`, băm SHA-256 thật (service), quy tắc service (kiểm actor, ADMIN cuối cùng, thu hồi hàng loạt khi đổi quyền role), khóa advisory, `.env.example`, frontend.
