# Backlog 0043: Identity — API danh sách role `GET /api/v1/roles`

**Status:** Awaiting Owner  ·  **Priority:** High  ·  **Surfaces:** java-api  ·  **Doc tier:** Full  ·  **Doc lead:** java-api  ·  **Test cases:** [docs/backlog-0043-identity-list-roles/test-cases.md](../docs/backlog-0043-identity-list-roles/test-cases.md)  ·  **Opened:** 2026-12-30
**Epic:** ShopSphere Identity & RBAC (nhóm quản lý Role, API đầu tiên). **Phụ thuộc:** 0042 (mẫu migration V5), 0038 (envelope, `no-store`, 405), `RoleRepository`/`Role`.

## Context / problem
ADMIN cần xem danh sách role (system + custom) để quản lý và gán role. Hợp đồng gốc: [decisions/design-list-role.md](../decisions/design-list-role.md); điểm chốt thêm ở [ADR 0029](../decisions/0029-list-roles-api-contract.md) (thắng khi mâu thuẫn). **Read first:** `backend/documents/coding-conventions.md`, ADR 0020, 0024, 0028.

**Auto-persisted:** No — Owner giao triển khai theo design (2026-12-30); thêm quyền `role:read` bằng V6 theo tiền lệ V5; các điểm lệch (seed `ADMIN.is_assignable=true`, 429 hoãn, 405) PM chốt mặc định trong ADR 0029.

## Contract
- `GET /api/v1/roles`, Bearer, quyền `role:read` (claim `perms`), `X-Client-Message-Id` bắt buộc, không query/body. `200 {success, data:[RoleResponse], timestamp}`, `no-store`.
- `RoleResponse`: `id, code, name, description(nullable), isSystem, isAssignable, createdAt, updatedAt` (UTC ISO-8601). Không entity, không permissions/deletedAt.
- Chỉ role `deleted_at IS NULL`; sắp xếp `created_at ASC, code ASC`; rỗng → `[]`.
- Lỗi: 400 `CLIENT_MESSAGE_ID_INVALID`, 401 (4 mã token), 403 `FORBIDDEN`, 405 (`Allow: GET`), 500, 503. **Không 429** (0036).

## Việc cần làm (TDD)
1. **Migration V6** (`V6__identity_role_read_permission.sql`) theo mẫu V5: chèn `role:read`, cấp ADMIN, idempotent; không sửa V1–V5; kiểm Flyway trên Postgres 16 (DB mới và DB đã ở V5 có dữ liệu); `PermissionCode.ROLE_READ`; sửa test/tài liệu "13 quyền" → 14.
2. `SecurityConfig`: `GET /api/v1/roles` cần `role:read`; method khác 401 → 403 → 405 `Allow: GET`.
3. `RoleController` (`extends BaseController`, `@ApiVersion(1)`), `RoleService` (readOnly), `RoleResponse` (record + mapper), truy vấn sắp xếp cố định trên `RoleRepository` (chỉ lấy 8 cột cần, không N+1, không JOIN).
4. **Test trước:** theo `test-cases.md` (XR-01..24), HTTP thật; ArchUnit xanh.
5. **Tài liệu:** `use-case.md`, `api-design-java-api.md` (flowchart, sequence, bảng truy vết), cập nhật `01-overview.md`, `02-identity-data-model.md` (14 quyền), `backend/README.md` (curl), Permission Catalog, `docs/INDEX.md`; Javadoc tiếng Việt.

## Ngoài phạm vi
429 (0036); tạo/sửa/xóa role, gán role, xem permission của role, phân trang/lọc, frontend, sửa seed V2.

## Verification
`sh ./mvnw -B clean verify` BUILD SUCCESS (số test tăng so với 1587, 0 lỗi); `git diff` V1–V5 rỗng, chỉ thêm V6; chạy app profile dev và `curl` ADMIN/STAFF/không token. **Quy tắc agent:** không chạy lệnh git ghi; không sửa V1–V5; chỉ dữ liệu giả; build trên bản sao rsync ở scratchpad; Testcontainers qua `DOCKER_HOST=unix://$HOME/.kiri/run/docker.sock`; dọn container/tiến trình của mình, không đụng java cổng 18081; không sửa ADR/design/STATUS.md; `X-Client-Message-Id` dạng `<prefix>-yyyyMMddHHmmssSSS`.

## Outcome
**java-api, 2026-12-30.** Done theo ticket, TDD (test XR-01..24 viết cùng/trước code; compile đỏ tới khi có `RoleListService`, `RoleSummary`...).
- **Build:** `sh ./mvnw -B clean verify` (bản rsync ở scratchpad, `DOCKER_HOST=unix://$HOME/.kiri/run/docker.sock`): **BUILD SUCCESS**, `Tests run: 1622, Failures: 0, Errors: 0, Skipped: 0` (trước 1587, +35). ArchUnit (`ModuleBoundaryTest`, `ControllerRulesTest`) xanh.
- **Đã thêm:** `V6__identity_role_read_permission.sql` (chèn `role:read`, cấp ADMIN, `NOT EXISTS`); `PermissionCode.ROLE_READ` (14 mã); `SecurityConfig` (`/api/v1/roles` cần `role:read`, mọi method, + matcher Bearer); `RoleController`, `RoleListService`, `RoleListReader`, `RoleMapper`, `RoleResponse`, `RoleSummary`, `RoleRepository.findAllSummaries` (một truy vấn JPQL 8 cột, không JOIN). V1–V5 không đổi (`git status` chỉ thấy V6 là file mới).
- **Test mới:** `RoleListApiIntegrationTest` (15, HTTP thật + Postgres 16), `RoleListSecurityTest` (7), `RoleReadMigrationTest` (4: DB mới, nâng từ V5 có dữ liệu + checksum V1-V5 + chạy lại, quyền đã có, chỉ bản xóa mềm), `RoleListServiceTest` (6), `RoleMapperTest` (3). Sửa test cũ 13 → 14 quyền: `IdentityEnumTest`, `IdentitySchemaTest`, `IdentityRepositoryTest`, `AdminGuardFlagsTest`, `SoftDeleteRestrictionTest`, `UserDeleteMigrationTest` (ghim `target("5")`); thêm `@MockitoBean RoleListService` vào 5 `@WebMvcTest` nạp toàn bộ controller (`UserList/Detail/Update/DeleteSecurityTest`, `SecurityEnvelopeTest`). XR-12 hoãn (0036).
- **Chạy thật:** jar profile `dev`, cổng 18090, Postgres 16 container riêng (cổng 55432; Flyway tự áp V1-V6, ADMIN 14 / STAFF 3 / CUSTOMER 3). `curl` kèm `X-Client-Message-Id`: ADMIN `200` (3 role `ADMIN, CUSTOMER, STAFF`, `Cache-Control: no-store`, 8 khóa, `isAssignable:true`); STAFF `403 FORBIDDEN`; không token `401 MISSING_ACCESS_TOKEN`; token ADMIN thiếu `role:read` `403`; `POST` `405` + `Allow: GET`; thiếu header `400 CLIENT_MESSAGE_ID_INVALID`; `?page=1&keyword=x&sort=name` vẫn `200`. Token ký bằng secret dev với `perms` lấy từ DB (đăng nhập thật bị CAPTCHA chặn khi chạy tay; đăng nhập thật được phủ trong `loginIssuesRoleReadForAdminOnly`). Đã dừng java cổng 18090 và xóa container; không đụng java cổng 18081.
- **Tài liệu:** `docs/backlog-0043-identity-list-roles/{use-case,api-design-java-api}.md`; cập nhật `documents/architecture/01-overview.md`, `02-identity-data-model.md` (14 quyền, ma trận quyền sửa thêm `user:delete`), `documents/coding-conventions.md` (mục 10G), `backend/README.md` (curl), `docs/INDEX.md`. Không có file "Permission Catalog" riêng: bảng quyền nằm ở `02-identity-data-model.md` mục 4.
- **Điểm cần Owner/PM:**
  1. `test-cases.md` XR-01 ghi thứ tự "ADMIN, CUSTOMER, STAFF", nhưng 3 role seed cùng `created_at` nên thực tế `ADMIN, CUSTOMER, STAFF` (theo `code ASC`, đúng ADR 0029); đề nghị PM sửa test-cases.
  2. Seed `ADMIN.is_assignable = true` (design ví dụ `false`), API trả đúng DB (ADR 0029 điểm 4).
  3. Token ADMIN cấp trước V6 nhận 403 tới khi đăng nhập lại (tối đa 15 phút) — frontend/qa lưu ý.
  4. Test cũ `UserDetailSecurityTest.malformedIdIs400WithoutEcho` flaky có sẵn: xác nhận id `"123"` không có trong body nhưng `timestamp` có thể chứa `.123Z` (gặp 1 lần/3 lần chạy full, lần chạy lại xanh). Không sửa (ngoài phạm vi); nên mở bug nhỏ.
  5. `500` thay vì `503` khi DB dừng giữa truy vấn: chấp nhận như 0033–0042 (test chấp nhận 500 hoặc 503).
- **Harness-delta:** `none` (không đổi workflow/agent/skill/hook; lưu ý chung: mỗi controller mới phải `@MockitoBean` service ở mọi `@WebMvcTest` nạp toàn bộ controller — đã ghi ở coding-conventions 10G).
