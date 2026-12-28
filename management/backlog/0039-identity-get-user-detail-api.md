# Backlog 0039: Identity — API chi tiết user `GET /api/v1/users/{id}`

**Status:** Closed  ·  **Priority:** High  ·  **Surfaces:** java-api  ·  **Doc tier:** Full  ·  **Doc lead:** java-api  ·  **Test cases:** [docs/backlog-0039-identity-get-user-detail/test-cases.md](../docs/backlog-0039-identity-get-user-detail/test-cases.md)  ·  **Opened:** 2026-12-28
**Epic:** ShopSphere Identity & RBAC (nhóm quản lý user, API thứ hai sau 0038). **Phụ thuộc:** 0038 (đã đóng; dùng lại quyền `user:read` theo claim `perms`, `UserController`, `RoleRepository`).

## Context / problem
ADMIN cần xem chi tiết một tài khoản. Hợp đồng gốc do Owner viết ở [decisions/design-get-detail-user.md](../decisions/design-get-detail-user.md) (Approved); điểm chốt thêm ở [ADR 0025](../decisions/0025-get-user-detail-api-contract.md), mâu thuẫn thì ADR 0025 thắng. **Read first:** `backend/documents/coding-conventions.md` (mục 10, 10B, 10C, 10D), ADR 0006, 0015, 0018, 0020, 0024, 0025, design chi tiết user, ticket 0038 (mẫu mới nhất, cùng controller) và 0033 (mẫu `GET` một đối tượng). V1–V4 đã commit: **không sửa**; không thêm migration (cần thì dừng và hỏi).

**Auto-persisted:** No — Owner giao triển khai theo design đã duyệt (2026-12-28); các điểm lệch với code hiện có (mã lỗi mới, 429, audience) PM chốt mặc định trong ADR 0025 và báo Owner khi bàn giao.

## Contract
Theo design + ADR 0025. Tóm tắt:
- `GET /api/v1/users/{id}`, Bearer, quyền `user:read` (claim `perms`), `X-Client-Message-Id` bắt buộc, không body. `200`: `data{id, username, email, status, roles[], createdAt, updatedAt, lastLoginAt|null, passwordChangedAt|null}`; `Cache-Control: no-store` (cả với lỗi).
- `id` là UUID; sai định dạng → `400 INVALID_UUID` (mã lỗi mới). Không có/đã xóa mềm → `404 USER_NOT_FOUND` (mã mới). `LOCKED`/`DISABLED` vẫn `200`. `roles` chỉ gồm role đang hiệu lực và chưa xóa mềm, không có thì `[]`.
- Không trả `password_hash`, `failed_login_attempts`, `locked_until`, `deleted_at`, `version`, token, phiên, audit.
- Thứ tự: 401 (token) → 403 (`user:read`) → 400 (UUID) → 404. Lỗi: 400, 401 (4 mã token), 403 `FORBIDDEN`, 404, 500, 503. **Không có 429** (hoãn 0036).

## Việc cần làm (TDD, từng lớp)
1. `ErrorCode`: thêm `INVALID_UUID` (400) và `USER_NOT_FOUND` (404) + test; `SecurityConfig`: mở `GET /api/v1/users/{id}` cho người có `user:read` (403 `FORBIDDEN` dạng bao đến trước 400/404); test hồi quy 0038 vẫn xanh.
2. Bắt `id` sai UUID (`MethodArgumentTypeMismatch`/tương đương) ra `400 INVALID_UUID` dạng bao, không echo giá trị; không rò thông tin nội bộ.
3. Repository/service (module identity): đọc user theo id loại xóa mềm, roles hiệu lực bằng truy vấn sẵn có của 0038; reader + service ánh xạ 503 như 0038; `UserController.getById` (`extends BaseController`, `@ApiVersion(1)`, `no-store`), `UserDetailResponse` + MapStruct mapper, dọn MDC trong `finally`.
4. **Test (viết trước):** theo `test-cases.md` (UD-01..), HTTP thật (`RealHttp`), gồm xóa mềm, role xóa mềm, liên kết bị thu hồi, null, log sạch, ArchUnit xanh.
5. **Tài liệu:** `use-case.md`, `api-design-java-api.md` (flowchart, sequence, bảng truy vết test), cập nhật `coding-conventions.md` nếu có quy ước mới, `01-overview.md`, `backend/README.md` (`curl`), `docs/INDEX.md`; Javadoc tiếng Việt.

## Ngoài phạm vi
`429` (0036); các API quản lý user khác (tạo/sửa/khóa/đổi role); frontend; Redis; migration.

## Verification
`sh ./mvnw -B clean verify` BUILD SUCCESS (số test tăng so với 1204, 0 lỗi, `ModuleBoundaryTest` xanh); `git diff` V1–V4 rỗng; chạy ứng dụng profile dev trên Postgres 16 thật và `curl` với token ADMIN và token CUSTOMER; quét log không có token. `qa` chạy toàn bộ TC kèm thử phá bản sao và 3 lần `clean verify`; PM kiểm độc lập.
**Quy tắc agent:** không chạy lệnh git ghi; không sửa V1–V4; chỉ dữ liệu giả; build trên bản sao rsync ở scratchpad vì IDE (JDT) ghi đè `backend/target`; Docker Desktop không chạy, dùng socket `~/.kiri/run/docker.sock` (`DOCKER_HOST`) cho Testcontainers; dọn container và tiến trình của mình, không đụng java ở cổng 18081 có sẵn. `X-Client-Message-Id` có dạng `<prefix>-yyyyMMddHHmmssSSS`, không phải UUID. Token QA tự ký HS256 bằng khóa dev với claim `roles`/`perms`.

## Outcome
**Trạng thái:** java-api xong, chờ `qa` và PM kiểm độc lập (chưa đóng). **Docs:** [use-case](../docs/backlog-0039-identity-get-user-detail/use-case.md) · [api-design-java-api](../docs/backlog-0039-identity-get-user-detail/api-design-java-api.md) · [test-cases](../docs/backlog-0039-identity-get-user-detail/test-cases.md); cập nhật `backend/documents/coding-conventions.md` (mục mới 10E), `backend/documents/architecture/01-overview.md`, `backend/README.md` (mục User detail kèm `curl`), `docs/INDEX.md`.

**Đã làm (TDD từng lớp, test đỏ chạy trước khi viết mã):**
- `ErrorCode`: `USER_NOT_FOUND` (404, sau `NOT_FOUND`) và `INVALID_UUID` (400, sau `VALIDATION_ERROR`) để lỗi 404/400 của framework vẫn quy về mã cũ.
- `common/api/StrictUuid`: đọc `id` chặt (8-4-4-4-12 hex ASCII). Không dùng `@PathVariable UUID` vì `UUID.fromString` chấp nhận `1-1-1-1-1` và Spring cắt khoảng trắng, còn lỗi chuyển kiểu mặc định ra `VALIDATION_ERROR`.
- `SecurityConfig`: `GET /api/v1/users/*` vào matcher Bearer và `hasAuthority("user:read")` (403 trước 400/404). Method khác và đường dẫn sâu hơn vẫn `denyAll`.
- `UserRepository.findByIdAndDeletedAtIsNull`; `UserDetailResponse` (9 trường, record), `UserDetailMapper` (MapStruct), `UserDetailReader` (tx chỉ đọc; vai trò bằng `findEffectiveCodesByUserId` có sẵn của 0038), `UserDetailService` (`@PreAuthorize`, 503 như 0038), `UserController.getById` (`@GetMapping("/{id}")`, `no-store`, MDC `userId` dọn trong `finally`).
- Không migration; V1–V4 không đổi (`git diff -- backend/src/main/resources/db` rỗng).

**Test:** 86 test mới (ErrorCode 3, StrictUuid 17+1, mapper 3, reader 5, service 5, repository 4, bảo mật MockMvc 17, API tích hợp 30, MDC 1); sửa 2 test cũ (`@MockitoBean UserDetailService` ở `SecurityEnvelopeTest`, `UserListSecurityTest`; một khẳng định của `UserListSecurityTest.otherMethodsAreStillDenied` đổi sang đường dẫn sâu hơn). `sh ./mvnw -B clean verify` (bản sao rsync ở scratchpad, `DOCKER_HOST=unix://~/.kiri/run/docker.sock`): `Tests run: 1290, Failures: 0, Errors: 0, Skipped: 0` · `BUILD SUCCESS` (trước đó 1204); `ModuleBoundaryTest` 3, `ControllerRulesTest` 4, 0 lỗi.

**Chạy thật:** app profile `dev` (cổng 18083) trên Postgres 16-alpine thật (cổng 55439), dữ liệu giả, token tự ký HS256 bằng khóa dev. ADMIN (`user:read`): `200` + `Cache-Control: no-store` với user ACTIVE (`roles` `["CUSTOMER","STAFF"]`, đủ chín trường), `200` user `LOCKED` (`roles: []`, `lastLoginAt: null`, `passwordChangedAt: null`), `404 USER_NOT_FOUND` cho user xóa mềm và cho id không có (cùng phản hồi), `400 INVALID_UUID` cho `abc`. Token không quyền: `403 FORBIDDEN` cả với id có thật lẫn id `abc`. Không token `401 MISSING_ACCESS_TOKEN`; thiếu `X-Client-Message-Id` `400 CLIENT_MESSAGE_ID_INVALID` (không `no-store`); `POST /users/{id}` `401 UNAUTHORIZED`. Quét log: không có token, `Authorization`, `Bearer`, email. Đã dừng app và xóa container.

**Điểm lệch / quyết định (đã chọn mặc định an toàn theo ADR 0025, không đổi hợp đồng):**
1. **Audience:** `AccessTokenVerifier` đã kiểm `aud` (ADR 0020), nên không có gì để thêm và không cần ghi `CANDIDATES.md` (ADR 0025 điểm 4 không phát sinh).
2. **Method sai:** `POST/PUT/PATCH/DELETE /users/{id}` ra `401 UNAUTHORIZED` (`denyAll`), không phải `405`; đường dẫn sâu hơn cũng `401`/`403`. Giữ cấu hình hiện có.
3. **`id` thô lạ:** `%00` và vài dạng mã hóa bị Tomcat trả trang HTML `400` (không bao, không `X-Request-Id`), không bao giờ `200`/`5xx`. Giới hạn container, không sửa.
4. **Log truy cập:** `CorrelationFilter` ghi đường dẫn thô của mọi request nên `id` sai hiện ở dòng `GET /api/v1/users/<id> -> 400`. Thông điệp lỗi trả client và mọi logger khác không chứa nó. Hành vi chung, ngoài phạm vi; có thể thành ticket nhỏ nếu Owner muốn che đường dẫn.
5. **MDC ở log lỗi:** dòng `GlobalExceptionHandler` cho 400/404 ghi sau khi controller dọn MDC nên không mang `userId` (cùng mẫu 0038).
6. **UD-17:** `400 CLIENT_MESSAGE_ID_INVALID` không có `no-store` (đúng ADR 0025 điểm 7, đã ở `CANDIDATES.md` từ 0038).
7. **UD-26:** 503 kiểm bằng giả lập lỗi ở repository (spy), chưa dừng container thật.

**Bổ sung sau QA (Owner chốt 2026-12-28, ADR 0025 điểm 10; ADR không sửa):**
- **Quyết định 1 (405):** method sai trên `/api/v1/users` và `/api/v1/users/{id}` trả `405 METHOD_NOT_ALLOWED` dạng bao kèm `Allow: GET`, `Cache-Control: no-store`, thay cho `401` do `denyAll`. Thứ tự 401 (không token) → 403 (thiếu `user:read`) → 405 (đủ quyền). Làm: `SecurityConfig` mở mọi method cho hai matcher bằng `hasAuthority("user:read")` và bộ lọc Bearer áp cho mọi method; Spring MVC ném `HttpRequestMethodNotSupportedException`, `GlobalExceptionHandler` có sẵn đổi sang 405 dạng bao (`ErrorCode.METHOD_NOT_ALLOWED` đã tồn tại, không thêm mã, `ErrorCodeTest` không đổi). Đường dẫn sâu hơn vẫn 401/403, không 405. Test mới UD-30..UD-36 (test-cases.md); sửa `UserDetailSecurityTest`, `UserListSecurityTest`, hai test tích hợp; doc, README, coding-conventions đã cập nhật. Điểm lệch 2 ở trên được thay bởi quyết định này.
- **Quyết định 2 (500 vs 503):** `500` thay vì `503` khi DB dừng thật (QA F-1) được chấp nhận như 0033/0034/0038, không sửa.
- Kiểm chứng: `sh ./mvnw -B clean verify` (bản sao rsync): `Tests run: 1294, Failures: 0, Errors: 0, Skipped: 0` · `BUILD SUCCESS` (trước đó 1290). Chạy thật (profile dev, Postgres thật): ADMIN `POST /users/{id}` và `DELETE /users` → `405` + `Allow: GET`; CUSTOMER `POST` → `403`; không token `POST` → `401 MISSING_ACCESS_TOKEN`; ADMIN `POST /users/{id}/roles` → `401`.
- Ghi nhận phụ: `HEAD`/`OPTIONS` (không preflight) trên hai đường dẫn này nay đi qua 401/403 rồi tới MVC như `GET`; không ghi dữ liệu.

**Harness delta:** None.

**Tổng kết đóng (PM, 2026-12-28):**
- **Files changed:** xem commit của 0039 (mã `common/security`, `common/api/StrictUuid`, `common/error`, module `identity`, test, tài liệu) và commit bổ sung 405.
- **Verified via:** `sh ./mvnw -B clean verify` xanh, **1294 test**, 0 lỗi (1290 trước bổ sung 405); `qa` chạy 3 lần (1290) + 1 lần hồi quy (1294); HTTP thật trên Postgres 16.
- **Evidence:** `docs/backlog-0039-identity-get-user-detail/qa-evidence/`; V1–V4 không đổi.
- **Docs:** `docs/backlog-0039-identity-get-user-detail/` (`use-case.md`, `api-design-java-api.md`, `test-cases.md` UD-01..36).
- **QA:** PASS 29/29 (UD-01..29) + hồi quy 405 (UD-23 cập nhật, UD-30..36) PASS; mutation 18 + 8 mutant, chỉ M10 (thứ tự `roles`) và W3a (header `Allow` thứ hai, P3) sống ngoài nhóm tương đương; `qa-report.md`.
- **Owner chốt 2026-12-28 (ADR 0025 điểm 10):** method sai → 405 (đã làm); 500 thay vì 503 khi DB dừng thật chấp nhận (F-1). Tác dụng phụ ghi nhận: `HEAD`/`OPTIONS` có `user:read` đi như GET, QA đánh giá rủi ro thấp.
- **Việc làm sau:** `CANDIDATES.md` mục 0039; thêm: test `getHeaders("Allow")` kiểm mọi giá trị (QA F-9, P3).
- **Harness-delta:** none (gợi ý cho brief `qa`: mô tả refresh token là chuỗi opaque 43 ký tự, không phải JWT `typ`; thêm bước dừng DB thật vào case lỗi hạ tầng; dùng `docker exec -i` khi pipe SQL; seed lại dùng đúng mốc thời gian của script) — áp dụng khi viết brief `qa` kế tiếp.
