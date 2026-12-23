# Backlog 0029: Refactor — `BaseController` (ADR 0016) và phiên bản API theo controller `@ApiVersion` (ADR 0017)

**Status:** Awaiting Owner  ·  **Priority:** Medium  ·  **Surfaces:** java-api  ·  **Doc tier:** Light  ·  **Test cases:** xem mục Verification  ·  **Opened:** 2026-12-23
**Epic:** ShopSphere Identity & RBAC (lát cắt 2 — dọn trước khi thêm controller thứ hai)

## Context / problem
`AuthController` tự khai báo `ApiResponseFactory responses` để dựng response. Owner đề xuất lớp cơ sở để mọi controller dùng chung method trả response. Quyết định ở **ADR 0016** (`BaseController`) và **ADR 0017** (`@ApiVersion`). Cả hai là refactor thuần, **không đổi hợp đồng HTTP**: mọi endpoint hiện có vẫn ở `/api/v1`.

**Read first:** ADR 0010, 0015, **0016**, **0017**; `backend/documents/coding-conventions.md`; mã `common/api/*`, `identity/controller/AuthController.java`.

**Auto-persisted:** No — Owner đề xuất hướng này ngày 2026-12-23.

## Goal & non-goals
- **Goal:** `BaseController` + `AuthController extends BaseController`; ArchUnit giữ quy tắc.
- **Goal (thêm):** cơ chế `@ApiVersion` để một controller có thể lên v2 mà không ảnh hưởng controller khác.
- **Non-goals:** mọi thay đổi hành vi, endpoint mới, đổi `ApiResponse`/`ApiResponseFactory`, tạo controller v2 thật, header `Deprecation`/`Sunset` (khi có v2 đầu tiên).

## Plan (java-api, TDD)
1. `common/api/BaseController` (abstract): setter `@Autowired` cho `ApiResponseFactory` (ngoại lệ có chủ đích, Javadoc nêu lý do); method `protected <T> ResponseEntity<ApiResponse<T>> success(T data)` (200), `created(T data)` (201), `ResponseEntity<ApiResponse<Void>> successNoData()` (200, không có `data`). Javadoc tiếng Việt.
2. `AuthController extends BaseController`; bỏ trường `ApiResponseFactory responses`; dùng `created(...)`; constructor vẫn do `@RequiredArgsConstructor` (chỉ dependency của chính nó).
3. ArchUnit (mã production, bỏ test): mọi lớp `@RestController` phải kế thừa `BaseController`; chứng minh bằng lớp thử vi phạm (đỏ) rồi gỡ (xanh).
4. Test: unit cho 3 method (status, dạng bao, `successNoData` không có khóa `data`, thời gian lấy từ `Clock`); toàn bộ test hiện có (kể cả `RegisterApiIntegrationTest`) giữ xanh, không sửa kỳ vọng.
5. **`@ApiVersion`** (ADR 0017): annotation `@ApiVersion(int value)` ở `common/api` (`@Target(TYPE)`, `@Retention(RUNTIME)`, Javadoc tiếng Việt); hằng số duy nhất danh sách phiên bản hỗ trợ (hiện `{1}`); `ApiPrefixConfig` đăng ký một tiền tố `/api/v{n}` cho mỗi phiên bản, chọn controller theo annotation (không có annotation = phiên bản 1); `/actuator/**` không đổi; `SecurityConfig` giữ nguyên (chỉ `/api/v1/auth/register`) và có chú thích cách thêm phiên bản mới.
6. **Test `@ApiVersion` (viết trước):** một controller thử **chỉ có trong `src/test`** với `@ApiVersion(2)` (và phiên bản hỗ trợ được mở rộng trong cấu hình test) cùng một controller thử v1: cả hai chạy cạnh nhau (`/api/v1/<x>` và `/api/v2/<x>`), controller v1 không bị ảnh hưởng, đường dẫn không tồn tại ở phiên bản kia trả `404` hoặc `401` đúng dạng bao; ArchUnit: `@ApiVersion` có giá trị ngoài danh sách phiên bản hỗ trợ làm build đỏ (chứng minh bằng lớp thử rồi gỡ); toàn bộ hồi quy `RegisterApiIntegrationTest` giữ xanh.
7. Tài liệu: `coding-conventions.md` (mục controller: `extends BaseController`, ngoại lệ setter injection), `01-overview.md` nếu cần, `api-design-java-api.md` của 0028 (không đổi hợp đồng), hàng trong `management/docs/INDEX.md`.

## Verification
`sh ./mvnw -B clean verify` BUILD SUCCESS, số test tăng, 0 lỗi, `ModuleBoundaryTest` xanh; `curl` thật `POST /api/v1/auth/register` cho kết quả như trước; PM kiểm độc lập; `qa` chạy lại hồi quy `RegisterApiIntegrationTest` và quy tắc ArchUnit.

## Outcome
- Files changed (`backend/`): `common/api/BaseController` (setter `@Autowired` cho `ApiResponseFactory`, `success`/`created`/`successNoData`), `common/api/ApiVersion` (`SUPPORTED_VERSIONS = {1}`, `DEFAULT_VERSION = 1`), `common/config/SupportedApiVersions` (bean tùy chọn chỉ cho test), `common/config/ApiPrefixConfig` (một tiền tố `/api/v{n}` cho mỗi phiên bản), `common/security/SecurityConfig` (chỉ thêm chú thích cách mở phiên bản mới), `identity/controller/AuthController` (`extends BaseController`); test mới `BaseControllerTest` (4), `ApiVersionRoutingTest` (6), `ControllerRulesTest` (4) + fixture ArchUnit; tài liệu `coding-conventions.md`, `01-overview.md`, `docs/backlog-0029-base-controller/`, ghi chú "không đổi hợp đồng" ở `api-design-java-api.md` của 0028.
- Verified via (agent): `sh ./mvnw -B clean verify` BUILD SUCCESS, **550 test** (trước 536), 0 lỗi; không sửa kỳ vọng của test cũ nào; TDD đỏ trước (không biên dịch); ArchUnit đỏ khi tạm thêm `@RestController` không extends `BaseController` và khi tạm thêm `@ApiVersion(7)`, xanh sau khi gỡ; `curl` thật: 201, 409, 400 như trước; `/api/v2/auth/register` và `/auth/register` không tiền tố trả 401.
- Verified via (PM, independent): **lần chạy đầu `clean verify` THẤT BẠI** (`Tests run: 550, Failures: 70, Errors: 1`, tất cả trong `AcceptHeaderRealHttpTest`, thân phản hồi bắt đầu bằng chữ "Proxy" và status 403 thay vì 200, chạy 1,1 giây nên hỏng ở bước khởi tạo); chạy riêng `AcceptHeaderRealHttpTest` xanh 71/71; chạy lại `clean verify` đầy đủ **xanh 550/550**. Không có proxy ở môi trường shell hay hệ thống macOS. **Lỗi chập chờn chưa tìm ra nguyên nhân gốc.** Giả thuyết: client `HttpClient` gọi `localhost` (có thể ra `::1`) trúng một tiến trình khác của máy đang nghe trên cùng cổng ngẫu nhiên; agent cũng từng gặp một lần `NoClassDefFoundError: SampleMapper` ở `MapStructSetupTest` rồi tự hết. Việc làm cứng test (gọi địa chỉ `127.0.0.1` tường minh, in cổng và địa chỉ khi lỗi) đưa vào ticket 0030 (mục 9). Đọc `BaseController`, `ApiPrefixConfig`, `AuthController`: đúng thiết kế; `git diff` V1–V4 rỗng; cổng 8081 trống, không còn container.
- Evidence: không có `qa` riêng cho 0029; hồi quy `RegisterApiIntegrationTest` (79 ca qua HTTP thật) và ArchUnit thay cho nó; `qa` sẽ chạy hồi quy chung khi kiểm ticket 0030.
- Docs: `docs/backlog-0029-base-controller/` (use-case, api-design-java-api "không có endpoint mới"); `coding-conventions.md` (`extends BaseController`, ngoại lệ setter injection, `@ApiVersion`); `01-overview.md`; hàng trong `docs/INDEX.md`.
- QA: **PASS** (hồi quy B-01..B-12, 12/0/0, gộp trong lượt `qa` của ticket 0030; mutation `extends BaseController` và `@ApiVersion(7)` đều bị bắt) — [qa-report 0030](../docs/backlog-0030-logging-and-request-correlation/qa-report.md). Lỗi chập chờn: không tái hiện trong ~45 lần chạy sau khi làm cứng, nguyên nhân gốc vẫn chưa chứng minh.
- Rulings (PM, Owner có thể đổi): (1) `SupportedApiVersions` là bean tùy chọn chỉ test khai báo, production dùng hằng số trong `@ApiVersion` — cost nếu sai: thêm property cấu hình; (2) `setResponseFactory` là `protected @Autowired` để test cố định đồng hồ — cost nếu sai: đổi sang constructor và mỗi controller tự viết constructor; (3) đường dẫn ở phiên bản chưa hỗ trợ trả `401` (chuỗi bảo mật `denyAll` chạy trước MVC), đường dẫn chỉ có ở phiên bản kia (khi có v1+v2) trả `404` đúng dạng bao; (4) ArchUnit quy tắc phiên bản dùng `allowEmptyShould(true)` vì chưa controller production nào có `@ApiVersion`, có fixture chứng minh.
- Lưu ý: `SecurityConfig` vẫn chỉ mở `POST /api/v1/auth/register`; mỗi phiên bản mới của một endpoint công khai phải mở tường minh; header `Deprecation`/`Sunset` để dành cho v2 đầu tiên.
- Harness delta: (1) test dùng cổng ngẫu nhiên và `localhost` có thể chập chờn trên máy nhiều dịch vụ cục bộ — dùng `127.0.0.1` tường minh và in địa chỉ khi lỗi; (2) component scan của `@SpringBootTest` quét cả `src/test`: fixture `@RestController` vi phạm phải `abstract`, controller thử nên là lớp lồng; (3) khi kết quả agent và kết quả PM khác nhau thì chạy lại và chạy riêng để phân biệt lỗi chập chờn với lỗi thật, và ghi lại thay vì bỏ qua.

