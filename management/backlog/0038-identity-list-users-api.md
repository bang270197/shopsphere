# Backlog 0038: Identity — API danh sách user `GET /api/v1/users`

**Status:** Closed  ·  **Priority:** High  ·  **Surfaces:** java-api  ·  **Doc tier:** Full  ·  **Doc lead:** java-api  ·  **Test cases:** [docs/backlog-0038-identity-list-users/test-cases.md](../docs/backlog-0038-identity-list-users/test-cases.md)  ·  **Opened:** 2026-12-28
**Epic:** ShopSphere Identity & RBAC (nhóm chức năng quản lý user, API đầu tiên). **Phụ thuộc:** 0032 (bộ xác thực Bearer), 0035 (đã commit).

## Context / problem
ADMIN cần xem danh sách tài khoản (phân trang, tìm theo username/email, lọc status/role). Hợp đồng gốc do Owner viết ở [decisions/ShopSphere_List_Users_API_Design_v1.0.md](../decisions/ShopSphere_List_Users_API_Design_v1.0.md); **các điểm chốt thêm nằm ở [ADR 0024](../decisions/0024-list-users-api-contract.md)**, mâu thuẫn thì ADR 0024 thắng. **Read first:** `backend/documents/coding-conventions.md` (mục 10, 10B, 10C), ADR 0006, 0015, 0018, 0019, 0020, 0024, design List Users, ticket 0033 (mẫu `GET`) và 0035 (mẫu mới nhất). V1–V4 đã commit: **không sửa**; không thêm migration (cần thì dừng và hỏi).

**Auto-persisted:** No — Owner giao thiết kế và chốt ba điểm (quyền theo claim `perms`, hoãn 429 sang 0036, lọc `status` theo cột DB) qua hội thoại 2026-12-28.

## Contract
Theo design + ADR 0024. Tóm tắt:
- `GET /api/v1/users?page&size&keyword&status&role`, Bearer, quyền `user:read` (claim `perms`), `X-Client-Message-Id` bắt buộc. `200`: `data{items[{id, username, email, status, roles[], createdAt, lastLoginAt|null}], pagination{page,size,totalElements,totalPages,hasNext,hasPrevious}}`; `Cache-Control: no-store`.
- `page` ≥ 0 (mặc định 0); `size` 1..100 (mặc định 20); sai → `400 VALIDATION_ERROR`; vượt trang cuối → `200`, `items: []`. `keyword`: contains, không phân biệt hoa/thường, trim, thoát `%` `_` `\`, trên username và email. `status` ∈ {ACTIVE, LOCKED, DISABLED}, `role` ∈ {ADMIN, STAFF, CUSTOMER} đúng chữ hoa, sai → 400. Chỉ user chưa xóa mềm; `roles` chỉ gồm role đang hiệu lực và chưa xóa mềm.
- Sắp xếp cố định `createdAt DESC, id DESC`. Lỗi: 400, 401 (4 mã token), 403 `FORBIDDEN`, 500, 503. **Không có 429** (hoãn, 0036).

## Việc cần làm (TDD, từng lớp)
1. `SecurityConfig`: mở `GET /api/v1/users` cho người đã xác thực; kiểm `user:read` từ claim `perms`; 403 `FORBIDDEN` dạng bao; test hồi quy.
2. Kiểu `pagination` dùng chung ở `common/api` (+ test), query criteria/DTO, validate `page`, `size`, `status`, `role`.
3. Repository (module identity): lọc keyword/status/role, loại xóa mềm, phân trang, sắp xếp ổn định; `roles` lấy gộp một truy vấn (không N+1). Controller `extends BaseController`, `@ApiVersion(1)`, response DTO + mapper (MapStruct), header `no-store`.
4. **Test (viết trước):** theo `test-cases.md` (UL-01..34), HTTP thật (`RealHttp`), gồm dữ liệu nhiều trang, cùng `createdAt`, role xóa mềm, ký tự LIKE, log sạch, ArchUnit xanh.
5. **Tài liệu:** `use-case.md`, `api-design-java-api.md` (flowchart, sequence, bảng truy vết test), cập nhật `coding-conventions.md` nếu có quy ước mới (phân trang), `01-overview.md`, `backend/README.md` (`curl`), `docs/INDEX.md`; Javadoc tiếng Việt.

## Ngoài phạm vi
`429` (0036); `GET /users/{id}` và các API quản lý user khác; sắp xếp do client chọn; frontend; Redis; migration/chỉ mục (nếu cần chỉ mục để truy vấn nhanh, ghi vào Outcome rồi dừng hỏi, không tự thêm migration).

## Verification
`sh ./mvnw -B clean verify` BUILD SUCCESS (số test tăng so với 1075, 0 lỗi, `ModuleBoundaryTest` xanh); `git diff` V1–V4 rỗng; chạy ứng dụng profile dev trên Postgres 16 thật và `curl` với token ADMIN và token CUSTOMER; quét log không có token. `qa` chạy toàn bộ TC kèm thử phá bản sao và 3 lần `clean verify`; PM kiểm độc lập.
**Quy tắc agent:** không chạy lệnh git ghi; không sửa V1–V4; chỉ dữ liệu giả; build trên bản sao rsync ở scratchpad vì IDE (JDT) ghi đè `backend/target`; Docker Desktop không chạy, dùng socket `~/.kiri/run/docker.sock` (`DOCKER_HOST`) cho Testcontainers; dọn container và tiến trình của mình, không đụng `qa32-pg` và java ở cổng 18081 có sẵn. `X-Client-Message-Id` có dạng `<prefix>-yyyyMMddHHmmssSSS`, không phải UUID.

## Outcome
**Trạng thái:** Đóng 2026-12-28 (Owner đọc code, commit `a0230e3`). **Docs:** [use-case](../docs/backlog-0038-identity-list-users/use-case.md) · [api-design-java-api](../docs/backlog-0038-identity-list-users/api-design-java-api.md); cập nhật `backend/documents/coding-conventions.md` (mục 10B + mục mới 10D: phân trang dùng chung, lọc động, quyền theo claim), `backend/documents/architecture/01-overview.md`, `backend/README.md` (mục List users kèm `curl`), `docs/INDEX.md`.

**Đã làm (TDD từng lớp):**
1. Bảo mật: `AccessTokenVerifier.verifyClaims` trả `AccessTokenClaims(userId, perms)` (`verify` giữ nguyên chữ ký; `perms` sai kiểu → `401 INVALID_ACCESS_TOKEN`); `BearerAuthenticationFilter` đặt `perms` làm authority; `SecurityConfig` thêm `GET /api/v1/users` vào matcher và `hasAuthority("user:read")` (403 `FORBIDDEN` dạng bao, đến trước 400); `@PreAuthorize` cùng mã ở service (test canh khớp `PermissionCode.USER_READ`).
2. `common/api`: `Pagination` (+`of`), `PagedResponse<T>`, `StrictIntegerEditor` (page/size chỉ nhận số thập phân ASCII, không `0x1`/`+1`); `UserListQuery` (mặc định, `@Min/@Max`, trim keyword, cấm NUL).
3. Repository: `UserSearchRepository` (chỉ-đọc, `JpaSpecificationExecutor`) + `UserSpecifications` (keyword thoát `\ % _`, status theo cột, role bằng `exists` chỉ tính liên kết/vai trò còn sống); `RoleRepository.findEffectiveCodesByUserIds` (một truy vấn gộp, `UserRoleCode`). `UserListReader` (tx read-only, thứ tự cố định `createdAt DESC, id DESC`, `page*size` vượt int thì chỉ đếm) → `UserListService` (503) → `UserController` (`@ApiVersion(1)`, `extends BaseController`, `no-store`, MDC `userId` dọn trong `finally`) + `UserListMapper` (MapStruct).
4. Test: +127 (1075 → **1202**). Đủ UL-01..34 qua HTTP thật (`UserListApiIntegrationTest` 52 ca, gồm đăng nhập thật ADMIN 200 / CUSTOMER 403; `UserListMdcCleanupIntegrationTest`), repository `UserListRepositoryTest` 11, `UserListSecurityTest` 7, đơn vị cho reader/service/mapper/query/pagination/editor/verifier/filter; ArchUnit (`ModuleBoundaryTest`, `ControllerRulesTest`, `UserHardDeleteRuleTest`, `LoggingRulesTest`) xanh.

**Bằng chứng:**
- `sh ./mvnw -B clean verify` (bản sao rsync ở scratchpad, `DOCKER_HOST=unix://~/.kiri/run/docker.sock`): `Tests run: 1202, Failures: 0, Errors: 0, Skipped: 0` · `BUILD SUCCESS`; `ModuleBoundaryTest` Tests run: 3, 0 lỗi.
- `git diff` trên `backend/src/main/resources/db` rỗng (V1–V4 không đổi, không migration).
- App profile `dev` trên Postgres 16-alpine thật (cổng 18082, DB riêng cổng 55438), `curl` với token ADMIN (perms `user:read`) và token không quyền: ADMIN `200` + `Cache-Control: no-store` + 4 user (`roles` đủ, `lastLoginAt: null`, `customer02` hiện `LOCKED` dù `locked_until` đã qua); `role=STAFF&keyword=ST` 1 user; `status=LOCKED` 1 user; `page=99&size=2` `200 items: []`, `totalElements: 4`, `hasPrevious: true`; token không quyền `403 FORBIDDEN` (`no-store`); `size=101&status=foo` `400 VALIDATION_ERROR`; không token `401 MISSING_ACCESS_TOKEN`; thiếu `X-Client-Message-Id` `400 CLIENT_MESSAGE_ID_INVALID`. Quét log ứng dụng: không có token, header Authorization hay "Bearer ".
- Dọn: đã dừng ứng dụng (cổng 18082) và xóa container `l38-pg`; không đụng `qa32-pg` và java ở cổng 18081.

**Quyết định/giả định cần PM biết (không đổi hợp đồng):**
1. `status`/`role`/`keyword` rỗng hoặc chỉ khoảng trắng = không lọc, và `ACTIVE%20` được cắt khoảng trắng rồi nhận (hành vi bind enum của Spring); nếu Owner muốn rỗng cũng `400` thì đổi sang `String` + `@Pattern`.
2. Khi cả `size` và `status` đều sai, `details` chỉ báo `status` (bind lỗi chặn trước validation); vẫn `400 VALIDATION_ERROR`.
3. `keyword` chưa có trần độ dài (chỉ cấm NUL vì Postgres từ chối, trước đó là `500`).
4. `page * size` > `Integer.MAX_VALUE` (ví dụ `page=2147483647`) trước đây gây `500` (Hibernate); nay trả `200 items: []` bằng cách chỉ đếm tổng.
5. **Hiệu năng (không tự thêm migration, cần hỏi Owner):** `lower(col) like '%kw%'` không dùng được B-tree `ux_users_*_lower` và chưa có chỉ mục `(created_at desc, id desc)`; bảng nhỏ không sao, bảng lớn nên có ticket riêng thêm `pg_trgm` (GIN) và chỉ mục sắp xếp.
6. UL-32 kiểm bằng giả lập lỗi hạ tầng ở repository (503) và lỗi khác (500); chưa dừng container thật (qa có thể làm).
7. `429` hoãn 0036 theo ADR 0024; không đổi `STATUS.md` (PM cập nhật).


**Quyết định Owner (2026-12-28), bổ sung sau QA:**
1. `keyword` có trần 100 ký tự (đếm code point, sau khi trim); 101 trở lên → `400 VALIDATION_ERROR`, `details` nêu `keyword`. Chuỗi rất dài (ví dụ 100000 ký tự) bị Tomcat từ chối bằng HTML: giới hạn container, chỉ ghi tài liệu, không sửa. Mã: `@Pattern("[^\\u0000]{0,100}")` trên `UserListQuery.keyword`; test mới UL-35 (biên 100 OK / 101 400, kể cả quanh trim) ở `UserListQueryTest` và `UserListApiIntegrationTest`; test-cases UL-35..38.
2. Giữ nguyên: `status`/`role`/`keyword` rỗng hoặc chỉ khoảng trắng = không lọc (200).
3. QA-03 (500 thay vì 503 khi DB dừng giữa truy vấn) chấp nhận như 0033, không sửa.

**Tổng kết đóng (PM, 2026-12-28):**
- **Files changed:** xem commit `a0230e3` (57 file: bảo mật `common/security`, `common/api`, module `identity`, test, tài liệu).
- **Verified via:** `sh ./mvnw -B clean verify` xanh, **1204 test**, 0 lỗi (sau bổ sung trần `keyword`; 1202 trước đó); `qa` chạy 3 lần liên tiếp + 1 lần hồi quy; HTTP thật trên Postgres 16.
- **Evidence:** `docs/backlog-0038-identity-list-users/qa-evidence/`; V1–V4 không đổi.
- **Docs:** `docs/backlog-0038-identity-list-users/` (`use-case.md`, `api-design-java-api.md`, `test-cases.md`).
- **QA:** PASS 34/34 (UL-01..34) + hồi quy UL-35..38 4/4; mutation 11/17 và 3/3 bị bắt, 6 mutant còn lại tương đương (`@SQLRestriction`); `docs/backlog-0038-identity-list-users/qa-report.md`.
- **Việc làm sau** (đã ghi `decisions/CANDIDATES.md`, mục 0038): chỉ mục `pg_trgm` + sắp xếp, ánh xạ 503 (57P01), `Cache-Control` cho `CLIENT_MESSAGE_ID_INVALID`, 429 (0036), thử đăng nhập thật qua CAPTCHA bằng HTTP.

**Harness-delta:** none. (Gợi ý của qa — brief qa nên kèm cách tự ký token HS256 bằng khóa dev với claim `roles`/`perms`, và bỏ mutant tương đương do `@SQLRestriction` — chưa đủ để sửa playbook; ghi nhận, áp dụng khi viết brief qa kế tiếp.)
