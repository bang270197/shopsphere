# Backlog 0035: Identity — API sinh CAPTCHA `POST /api/v1/auth/captcha` và tích hợp Login v2.0

**Status:** Awaiting Owner  ·  **Priority:** High  ·  **Surfaces:** java-api  ·  **Doc tier:** Full  ·  **Doc lead:** java-api  ·  **Test cases:** [docs/backlog-0035-identity-captcha/test-cases.md](../docs/backlog-0035-identity-captcha/test-cases.md)  ·  **Opened:** 2026-12-27
**Epic:** ShopSphere Identity & RBAC (CAPTCHA cho login). **Phụ thuộc:** 0031 (login), 0034 (đã commit).

## Context / problem
Thêm lớp bảo vệ cho login: client lấy CAPTCHA ảnh (PNG Base64), gửi `captchaId` + `captchaAnswer` cùng login; challenge dùng một lần, 5 phút. Hợp đồng gốc do Owner viết ở [decisions/ShopSphere_Generate_CAPTCHA_API_Design_v1.0.md](../decisions/ShopSphere_Generate_CAPTCHA_API_Design_v1.0.md); **bản cuối kèm các điểm lệch có chủ ý (gồm Login v2.0) nằm ở [ADR 0023](../decisions/0023-captcha-api-contract.md)**, mâu thuẫn thì ADR 0023 thắng. **Read first:** `backend/documents/coding-conventions.md` (mục 10B), ADR 0006, 0015, 0018, 0019, 0023, design CAPTCHA, ticket 0031 (login) và 0034 (mẫu mới nhất). V1–V4 đã commit: **không sửa**; không thêm migration (cần thì dừng và hỏi).

**Auto-persisted:** No — Owner giao thiết kế và chốt bốn điểm (hoãn rate limiting, gồm Login v2.0, theo quy ước dự án, chỉ in-memory), cùng hai điểm Login (2 mã lỗi, CAPTCHA kiểm trước và không tính đếm sai) qua hội thoại 2026-12-27.

## Contract
Theo ADR 0023 và design. Tóm tắt:
- `POST /api/v1/auth/captcha`, public, không body, `X-Client-Message-Id` bắt buộc. `200`: `data{captchaId (UUID), image ("data:image/png;base64,..."), expiresIn: 300}`; headers `Cache-Control: no-store, no-cache, must-revalidate`, `Pragma: no-cache`, `Expires: 0`. Không trả/ghi/log đáp án. Lỗi: 400 `CLIENT_MESSAGE_ID_INVALID`, 500, 503 (lưu thất bại hoặc store đầy). Không có 429 (hoãn).
- Đáp án 6 ký tự chữ+số (`SecureRandom`), không phân biệt hoa/thường; lưu HMAC-SHA256 với secret server; TTL 300s; dùng một lần; verify-and-consume nguyên tử.
- Login v2.0: body thêm `captchaId`, `captchaAnswer` bắt buộc. Thiếu/sai định dạng → 400 `CAPTCHA_REQUIRED`; sai/hết hạn/đã dùng/không tồn tại → 400 `CAPTCHA_INVALID` (một mã). Kiểm CAPTCHA trước khi tra user; CAPTCHA sai không tăng đếm sai, không khóa, không ghi sự kiện; CAPTCHA luôn bị tiêu thụ.

## Việc cần làm (TDD, từng lớp)
1. `ErrorCode.CAPTCHA_REQUIRED`, `CAPTCHA_INVALID` (400) + thông điệp tiếng Việt; mở `POST /auth/captcha` trong `SecurityConfig` (public); test hồi quy.
2. Miền/hạ tầng `common` hoặc `identity` (theo ArchUnit/`ModuleBoundaryTest`): bộ sinh đáp án, bộ vẽ ảnh PNG (Java AWT headless, có nhiễu nhẹ, kiểm `java.awt.headless`), `CaptchaStore` interface + in-memory (đồng bộ, dọn hết hạn, trần kích thước), băm HMAC, cấu hình `app.captcha.*` (secret, ttl, trần) với quy tắc dev/prod ở ADR 0023 điểm 6.
3. `CaptchaService` (generate, verifyAndConsume), `CaptchaController` (extends `BaseController`, `@ApiVersion`), DTO response, header no-cache.
4. Login v2.0: thêm hai trường vào request login, gọi `verifyAndConsume` đúng thứ tự ADR 0023 điểm 8, lỗi store → 503. **Cập nhật mọi test login hiện có** (0031, và các test 0032/0033/0034 dùng login) qua một helper lấy CAPTCHA trong test (không lộ đáp án qua API; dùng cách test hợp lý như truy cập store/inject bộ sinh cố định).
5. **Test (viết trước):** theo `test-cases.md` (CAP-01..), gồm HTTP thật (`RealHttp`), hết hạn (đồng hồ giả), dùng lại, hai request verify đồng thời, store đầy/lỗi → 503, log sạch, ArchUnit xanh.
6. **Tài liệu:** `use-case.md`, `api-design-java-api.md` (flowchart, sequence, bảng truy vết test, nêu bộ ký tự), cập nhật `coding-conventions.md` (10B), `01-overview.md`, `backend/README.md` (`curl` lấy CAPTCHA + login), hợp đồng login ở docs 0031 nơi cần, `docs/INDEX.md`; Javadoc tiếng Việt.

## Ngoài phạm vi
Rate limiting 429; Redis; CAPTCHA cho Register; giới hạn theo browser/session; frontend; ghi sự kiện bảo mật cho CAPTCHA sai; sửa lỗi 500→503 chung.

## Verification
`sh ./mvnw -B clean verify` BUILD SUCCESS (số test tăng so với 1019, 0 lỗi, `ModuleBoundaryTest` xanh); `git diff` V1–V4 rỗng; chạy ứng dụng profile dev trên Postgres 16 thật và `curl`: lấy CAPTCHA (kiểm PNG giải mã được, UUID, headers), login thiếu/sai/dùng lại CAPTCHA, kiểm `failed_login_attempts` không đổi khi CAPTCHA sai; quét log không có đáp án/secret. `qa` chạy toàn bộ TC kèm thử phá bản sao và 3 lần `clean verify`; PM kiểm độc lập.
**Quy tắc agent:** không chạy lệnh git ghi; không sửa V1–V4; chỉ dữ liệu giả; build trên bản sao rsync ở scratchpad vì IDE (JDT) ghi đè `backend/target`; dọn container và tiến trình của mình, không đụng container `qa32-pg` và java ở cổng 18081 có sẵn. `X-Client-Message-Id` có dạng `<prefix>-yyyyMMddHHmmssSSS`, không phải UUID.

## Outcome
**Status: xong. qa PASS 27/27 (`qa-report.md`), PM kiểm độc lập 1075 test xanh.**

**Files changed (backend):**
- Main mới: `common/captcha/{CaptchaAlphabet, CaptchaAnswerGenerator, SecureRandomCaptchaAnswerGenerator, CaptchaImageRenderer, CaptchaHasher, CaptchaChallenge, CaptchaStore, InMemoryCaptchaStore, CaptchaStoreException}`, `common/config/CaptchaSecretGuard`, `identity/service/CaptchaService`, `identity/controller/CaptchaController`, `identity/dto/CaptchaResponse`.
- Main sửa: `ErrorCode` (+`CAPTCHA_REQUIRED`, `CAPTCHA_INVALID`), `SecurityConfig` (mở `POST /api/v1/auth/captcha`), `AppProperties` (+`Captcha(hmacSecret, ttlSeconds, maxChallenges)`, constructor 4 tham số), `LoginRequest` (+`captchaId`, `captchaAnswer`, không Bean Validation), `AuthLoginService` (verify-and-consume trước khi tra user), `application.yml` (`app.captcha.*`), `META-INF/spring.factories` (+`CaptchaSecretGuard`). Không migration; V1-V4 không đổi (`git diff` rỗng).
- Test mới: `CaptchaComponentsTest`, `CaptchaSecretGuardTest`, `CaptchaErrorCodeTest`, `CaptchaServiceTest`, `CaptchaApiIntegrationTest`, `LoginCaptchaApiIntegrationTest`, `CaptchaStoreFullIntegrationTest`, hook `support/RecordingCaptchaAnswerGenerator` + `support/CaptchaTestSupport`. Test cũ cập nhật: `LoginApiIntegrationTest`, `LoginCookieSecureIntegrationTest`, `LoginMdcCleanupIntegrationTest`, `LogoutApiIntegrationTest`, `AuthMeApiIntegrationTest`, `ChangePasswordApiIntegrationTest` (đưa CAPTCHA vào body login), `LoginRequestTest`, `AuthLoginServiceTest`, `SecurityEnvelopeTest` (+`@MockitoBean CaptchaService`), và 5 test dựng `AppProperties` (thêm tham số thứ tư).
- Tài liệu: `backend/documents/coding-conventions.md` (mục 10A, 10B, **10C mới**), `architecture/01-overview.md`, `backend/README.md` (mục CAPTCHA + Login v2.0, biến môi trường, profile); `management/docs/backlog-0035-identity-captcha/{use-case.md, api-design-java-api.md}`, ghi chú BREAKING ở `docs/backlog-0031-identity-login-api/{api-design-java-api.md, use-case.md}`, `docs/INDEX.md`.

**Test count:** `sh ./mvnw -B clean verify` (bản rsync ở scratchpad): `Tests run: 1075, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS` (trước đó 1019, +56). `ModuleBoundaryTest` 3/3 xanh, `ControllerRulesTest`, `LoggingRulesTest` xanh. CAP-01..27 đều có test (bảng truy vết trong api-design).

**Bằng chứng chạy thật** (profile dev, Postgres 16-alpine thật, cổng app 18083, đã dọn): `POST /auth/captcha` → `200`, PNG giải mã được (magic bytes, ~6.8 KB, đọc được bằng mắt), UUID hợp lệ, `expiresIn 300`, headers `Cache-Control: no-store, no-cache, must-revalidate`, `Pragma: no-cache`, `Expires: 0`; thiếu `X-Client-Message-Id` → 400 `CLIENT_MESSAGE_ID_INVALID`; GET → 401. Login: thiếu CAPTCHA và `captchaId="abc"` → 400 `CAPTCHA_REQUIRED`; đáp án sai → 400 `CAPTCHA_INVALID`; dùng lại challenge → 400 `CAPTCHA_INVALID`; CAPTCHA đúng (viết thường) + mật khẩu đúng → 200 + cookie `refresh_token`; CAPTCHA đúng + mật khẩu sai → 401 `INVALID_CREDENTIALS` rồi `failed_login_attempts` 0 → 1 (psql), dùng lại challenge đó → `CAPTCHA_INVALID` và đếm vẫn 1. Sau 4 lần CAPTCHA sai/thiếu: `failed_login_attempts = 0`, `status = ACTIVE`, 0 sự kiện `LOGIN_FAILED`. Quét log ứng dụng: không có đáp án, HMAC hay secret.

**Notes for PM:**
1. **Khác test case CAP-09:** GET `/auth/captcha` trả `401` (không `405`) vì `SecurityConfig` `denyAll` mọi phương thức chưa mở, cùng hành vi `GET /auth/login`. Test khẳng định 4xx. Cần PM xác nhận hoặc sửa test case.
2. `.env.example` ở gốc repo cần thêm `CAPTCHA_HMAC_SECRET` (>= 32 byte, bắt buộc ngoài dev/test) và `CAPTCHA_MAX_CHALLENGES`; nằm ngoài `backend/` nên chưa sửa (chuyển `ops`). Docker image tối giản cần thư viện font cho Java AWT (`fontconfig`, `fonts-dejavu-core`), nếu không sinh CAPTCHA trả 500.
3. **Frontend đăng nhập sẽ hỏng** tới khi cập nhật gửi `captchaId`/`captchaAnswer` (BREAKING đã được Owner chốt ở ADR 0023 điểm 2; cần ticket frontend).
4. Quyết định thiết kế nhỏ (không đổi hợp đồng): `captchaAnswer` quá 64 ký tự coi là không khớp (vẫn tiêu thụ challenge); HMAC gắn `captchaId` (message `id:ĐÁPÁN`); dọn hết hạn khi `save` mỗi >= 60 giây và khi đầy; `CAPTCHA_REQUIRED` không tiêu thụ challenge; `CaptchaService` đặt ở `identity/service`, hạ tầng ở `common/captcha`.
5. Chưa chạy 3 lần `clean verify` liên tiếp và thử phá bản sao (việc của `qa`); mới chạy đầy đủ 2 lần (lần 1 đỏ vì `SecurityEnvelopeTest` thiếu mock `CaptchaService`, đã sửa; lần 2 xanh).
6. Môi trường: Docker Desktop không chạy; dùng socket `~/.kiri/run/docker.sock` (`DOCKER_HOST`) để chạy Testcontainers. Đã xóa container tạm `cap35-pg` và container ryuk của mình; không đụng `qa32-pg` hay java cổng 18081.

**Harness delta:** thêm quy ước CAPTCHA (mục 10C) vào `backend/documents/coding-conventions.md`; thêm hook test `RecordingCaptchaAnswerGenerator`/`CaptchaTestSupport` (mọi test login mới phải dùng); `AppProperties` có thêm tham số `captcha` (test dựng `AppProperties` phải truyền 4 tham số); `@WebMvcTest` có `AuthController` ngoài ra còn quét `CaptchaController` nên phải `@MockitoBean CaptchaService`. Không đổi `agents/`, `skills/`, `AGENTS.md`.
