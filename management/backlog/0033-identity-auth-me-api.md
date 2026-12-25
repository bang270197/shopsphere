# Backlog 0033: Identity — API lấy thông tin user hiện tại (`GET /api/v1/auth/me`)

**Status:** Awaiting Owner  ·  **Priority:** High  ·  **Surfaces:** java-api  ·  **Doc tier:** Full  ·  **Doc lead:** java-api  ·  **Test cases:** [docs/backlog-0033-identity-auth-me/test-cases.md](../docs/backlog-0033-identity-auth-me/test-cases.md)  ·  **Opened:** 2026-12-25
**Epic:** ShopSphere Identity & RBAC (một phần lát 4/5). **Phụ thuộc:** 0032 (đã commit; cung cấp `AccessTokenVerifier`, `BearerAuthenticationFilter`).

## Context / problem
Frontend cần lấy hồ sơ, trạng thái và vai trò hiện tại của người đăng nhập. Hợp đồng do Owner viết ở [decisions/design-auth-me.md](../decisions/design-auth-me.md); **bản cuối kèm các điểm lệch có chủ ý nằm ở [ADR 0021](../decisions/0021-auth-me-api-contract.md)**, mâu thuẫn thì ADR 0021 thắng. **Read first:** `backend/documents/coding-conventions.md` (mục 10B), ADR 0006, 0013, 0015–0021, `design-auth-me.md`, `02-identity-data-model.md`, ticket 0032 (mẫu bộ xác thực Bearer, `ErrorCode`, `SecurityConfig`). V1–V4 đã commit: **không sửa**; không thêm migration (cần thì dừng và hỏi).

**Auto-persisted:** No — Owner giao thiết kế và chốt 4 điểm lệch qua hội thoại 2026-12-25 (đã ghi ADR 0021).

## Contract
Theo ADR 0021 và design. Tóm tắt:
- `GET /api/v1/auth/me`, `Authorization: Bearer <access>`, không body, `X-Client-Message-Id` bắt buộc (ADR 0018). `200` bao `ApiResponse`: `data{id, username, email, status, roles[], createdAt, lastLoginAt|null}`; `Cache-Control: no-store`.
- Id lấy từ `sub`; không nhận userId từ query/body/header; vai trò lấy từ DB (`user_roles` và `roles` chưa xóa mềm, sắp xếp theo `code`), không dùng claim `roles`.
- Không có bản ghi user → `401 INVALID_ACCESS_TOKEN`. Có bản ghi nhưng `deleted_at` khác null hoặc `status` ≠ `ACTIVE` → `403 ACCOUNT_NOT_ACTIVE` (mã mới, thông điệp tiếng Việt). Khóa tạm (`locked_until`, status vẫn ACTIVE) → vẫn 200.
- Lỗi 401 token: `MISSING_ACCESS_TOKEN` | `INVALID_ACCESS_TOKEN` | `ACCESS_TOKEN_EXPIRED` | `UNSUPPORTED_TOKEN_TYPE` (đã có từ 0032). DB tạm thời → 503, lỗi khác → 500.
- Không trả `password_hash`, `failed_login_attempts`, `locked_until`, `deleted_at`, `version`, `permissions`, token. Không ghi sự kiện bảo mật.
- Mở rộng `SecurityConfig` và `BearerAuthenticationFilter` cho `GET /api/v1/auth/me` (`.authenticated()`); phần còn lại giữ `denyAll`. Bộ lọc không tra trạng thái user: việc đó ở service. `userId` vào MDC, dọn trong `finally`.

## Việc cần làm (TDD, từng lớp)
1. `ErrorCode.ACCOUNT_NOT_ACTIVE` (403) + thông điệp tiếng Việt; mở `GET /auth/me` trong `SecurityConfig` và bộ lọc Bearer; test hồi quy cho logout/login/register.
2. Repository: truy vấn user theo id **không lọc `deleted_at`**; truy vấn mã vai trò hiện hành sắp xếp theo `code` (một câu JOIN, không N+1).
3. Service chỉ đọc (`@Transactional(readOnly = true)` hoặc tách như `LogoutWriter` nếu cần để lỗi mở transaction ra 503, theo mẫu 0032); DTO `CurrentUserResponse` (record, MapStruct nếu hợp quy ước); `AuthController.me` (extends `BaseController`), header `no-store`.
4. **Test (viết trước):** theo `test-cases.md` (ME-01..26), gồm HTTP thật (`RealHttp`), JWT sai chữ ký/iss/aud/hết hạn (đồng hồ cố định, kiểm hạn bằng cùng đồng hồ)/sai loại, đổi vai trò giữa hai lần gọi, quét response không có trường nhạy cảm, ArchUnit xanh.
5. **Tài liệu:** `use-case.md`, `api-design-java-api.md` (flowchart, sequence, bảng truy vết test), cập nhật `coding-conventions.md` (mục 10B), `01-overview.md`, `backend/README.md` (`curl /me`), `docs/INDEX.md`; Javadoc tiếng Việt (ADR 0006).

## Ngoài phạm vi
Rate limiting (429); thu hồi access token ngay; `@PreAuthorize` và tra trạng thái cho API khác; `PUT /me`; frontend (API client, hiển thị, xử lý 401/403); chiến lược nhất quán vai trò trong JWT.

## Verification
`sh ./mvnw -B clean verify` BUILD SUCCESS (số test tăng so với 926, 0 lỗi, `ModuleBoundaryTest` xanh); `git diff` V1–V4 rỗng; chạy ứng dụng profile dev trên Postgres 16 thật và `curl`: đăng ký, đăng nhập, `/me` 200; đổi vai trò bằng `psql` rồi `/me` thấy vai trò mới; khóa tay, vô hiệu hóa, xóa mềm → 403; quét log không có token. `qa` chạy toàn bộ TC kèm thử phá bản sao và 3 lần `clean verify`; PM kiểm độc lập.
**Quy tắc agent:** không chạy lệnh git ghi; không sửa V1–V4; chỉ dữ liệu giả; build trên bản sao rsync ở scratchpad vì IDE (JDT) ghi đè `backend/target`; dọn container và tiến trình sau khi chạy (không đụng container/tiến trình có sẵn của người khác).

## Outcome
**Status:** dev xong, qa PASS. Không có migration; `git diff` V1–V4 rỗng.

**Files changed (backend/src/main):** `common/error/ErrorCode.java` (+`ACCOUNT_NOT_ACTIVE` 403, sau `FORBIDDEN`), `common/security/SecurityConfig.java` (`GET /auth/me` `.authenticated()`, matcher `OrRequestMatcher`), `common/security/BearerAuthenticationFilter.java` (Javadoc), `identity/controller/AuthController.java` (`me`), `identity/repository/UserRepository.java` (`findByIdIncludingDeleted`, native), mới: `identity/dto/CurrentUserResponse`, `identity/mapper/CurrentUserMapper`, `identity/service/CurrentUserReader` (`@Transactional(readOnly = true)`), `identity/service/AuthCurrentUserService` (503 cho lỗi hạ tầng tạm thời).
**Tests mới/sửa:** `AuthMeApiIntegrationTest` (19, ME-01..25), `MeMdcCleanupIntegrationTest` (ME-26), `CurrentUserRepositoryTest` (5), `CurrentUserReaderTest` (7), `AuthCurrentUserServiceTest` (4), `CurrentUserMapperTest` (3), `AccountNotActiveErrorCodeTest` (2); sửa `SecurityEnvelopeTest` (thêm `@MockitoBean AuthCurrentUserService`).
**Verified via:** `sh ./mvnw -B clean verify` trên bản rsync ở scratchpad: `Tests run: 967, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS` (926 -> 967); `ModuleBoundaryTest` 3/3 xanh, ArchUnit xanh.
**Evidence (chạy thật):** jar chạy cổng 18083 trên Postgres 16-alpine (container `me33-pg`, cổng 15439, dữ liệu giả `demo_user01`). `curl`: register 201, login 200, `/me` 200 `{"roles":["CUSTOMER"],...,"lastLoginAt":"2026-12-25T07:31:20.273Z"}` + `Cache-Control: no-store`; `psql` gán thêm STAFF -> `/me` cùng token trả `["CUSTOMER","STAFF"]`; status LOCKED và DISABLED -> 403 `ACCOUNT_NOT_ACTIVE`; `locked_until` tương lai (ACTIVE) -> 200; `deleted_at` -> 403; không Authorization -> 401 `MISSING_ACCESS_TOKEN`; không `X-Client-Message-Id` -> 400; token rác -> 401 `INVALID_ACCESS_TOKEN`; POST `/me` -> 401. Quét log ứng dụng: 0 lần có token, 0 lần có email/"Bearer "; dòng log của `/me` mang `userId=`. Đã dừng tiến trình và xóa container `me33-pg` (không đụng `qa32-pg` hay tiến trình cổng 18081).
**Docs:** `management/docs/backlog-0033-identity-auth-me/use-case.md`, `api-design-java-api.md` (flowchart, sequence, bảng truy vết), cập nhật `backend/documents/coding-conventions.md` (10B), `architecture/01-overview.md`, `backend/README.md`, `docs/INDEX.md` (dòng 0033).
**Notes for PM:**
- `findByIdIncludingDeleted` phải là native vì `@SQLRestriction` trên `User` ẩn bản ghi đã xóa khỏi JPQL.
- Vai trò dùng lại `RoleRepository.findEffectiveCodesByUserId` (đã một câu join, sắp theo `code`, không N+1) thay vì thêm truy vấn mới.
- Tách `CurrentUserReader` khỏi service (mẫu `LogoutWriter`) để lỗi mở/commit transaction cũng thành 503; lệch nhẹ so với "service `@Transactional(readOnly)`" trong ticket.
- Mọi `@WebMvcTest` chứa `AuthController` phải mock thêm service mới (đã sửa `SecurityEnvelopeTest`).
- JSON giữ độ chính xác mili giây (quy ước chung), nên test so với DB cắt về mili giây.
- POST/PUT/... tới `/me` ra 401 (denyAll, không có xác thực) chứ không 405; đúng ME-24 ("không phải 200").
- Chưa chạy 3 lần `clean verify` liên tiếp (việc của `qa`); mới chạy được một lần xanh sau khi sửa lỗi test.
- Không cần quyết định nào từ Owner.
**Harness delta:** none.
**QA:** **PASS** 26/26 (ME-01..26), `clean verify` 967/967 x3 trên bản sao; xem [qa-report.md](../docs/backlog-0033-identity-auth-me/qa-report.md). Đã thử ép lỗi DB: DB dừng → 503 `SERVICE_UNAVAILABLE` (sau 30 giây Hikari timeout), lỗi SQL → 500, không lộ chi tiết. Phát hiện QA-01 (thấp, không chặn, lỗi kế thừa từ 0031/0032): ngay sau khi DB khởi động lại, request đầu có thể ra 500 thay vì 503 vì danh sách exception được ánh xạ sang 503 còn thiếu (`JpaSystemException` / SQLState 57P01, 08xxx); đã ghi vào `decisions/CANDIDATES.md`.
**PM kiểm độc lập (2026-12-25):** `clean verify` trên bản sao rsync, 967 test, 0 lỗi; V1–V4 không đổi.
**Harness delta (QA):** brief QA phải nêu `X-Client-Message-Id` có dạng `<prefix>-yyyyMMddHHmmssSSS` chứ không phải UUID; checklist QA cho endpoint dùng DB nên có mục "kết nối pool cũ sau khi DB khởi động lại". Đã ghi vào ticket; chưa đủ để sửa playbook.
