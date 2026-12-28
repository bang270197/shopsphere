# API design — Identity: sinh CAPTCHA `POST /api/v1/auth/captcha` và Login v2.0 (java-api)

**Ticket:** [backlog/0035-identity-captcha-api.md](../../backlog/0035-identity-captcha-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-27
**Compatibility:** endpoint CAPTCHA là **mới**. Login v2.0 là **BREAKING** cho hợp đồng login ADR 0019: body bắt buộc thêm `captchaId` và `captchaAnswer`; client/test cũ không gửi hai trường này nhận `400 CAPTCHA_REQUIRED`. Owner đã chốt ở [ADR 0023](../../decisions/0023-captcha-api-contract.md) điểm 2. Cấu hình mới: `CAPTCHA_HMAC_SECRET` (bắt buộc ngoài dev/test), `CAPTCHA_MAX_CHALLENGES`. Không có migration (V1–V4 không đổi).

## Overview
Hai thay đổi: (1) `POST /api/v1/auth/captcha` tạo challenge ảnh dùng một lần, 5 phút; (2) `POST /api/v1/auth/login` kiểm và tiêu thụ CAPTCHA trước khi tra user. Phục vụ UC-1..UC-7. Hợp đồng gốc do Owner viết; mâu thuẫn thì ADR 0023 thắng. Điểm lệch có chủ ý so với design: hoãn rate limiting 429; thông điệp tiếng Việt; không có mã `INVALID_REQUEST` (body bị bỏ qua); bao `{success,data|error,timestamp}` và `X-Client-Message-Id` bắt buộc; thêm Login v2.0 với hai mã `CAPTCHA_REQUIRED`/`CAPTCHA_INVALID`.

## Endpoints

### `POST /api/v1/auth/captcha`
- **Auth:** công khai (`SecurityConfig` mở đúng phương thức POST và đường dẫn này; GET/PUT/DELETE vẫn `denyAll` → 401 do chưa xác thực, giống mọi endpoint auth khác).
- **Header bắt buộc:** `X-Client-Message-Id: <tiền tố>-<yyyyMMddHHmmssSSS UTC>` (thiếu/sai → `400 CLIENT_MESSAGE_ID_INVALID`, không tạo challenge). Không cần `Content-Type`.
- **Request body:** không có. Body gửi kèm (kể cả JSON hỏng) bị bỏ qua, không tác động.
- **Response `200`:**
```json
{ "success": true,
  "data": { "captchaId": "f8c2d4a1-7b23-4e56-9a12-123456789abc",
            "image": "data:image/png;base64,iVBORw0KGgo...",
            "expiresIn": 300 },
  "timestamp": "2026-12-27T04:30:00.000Z" }
```
  Header: `Cache-Control: no-store, no-cache, must-revalidate`, `Pragma: no-cache`, `Expires: 0`, `Content-Type: application/json`, cùng `X-Request-Id`/`X-Client-Message-Id`. `data` chỉ có ba khóa; **không** có đáp án.
- **Ảnh:** PNG 180x64, nền sáng, mỗi ký tự xoay nhẹ/lệch vị trí, đường và chấm nhiễu ngẫu nhiên; chỉ chống bot đơn giản (độ khó chống OCR ngoài phạm vi). Dựng bằng Java AWT, `java.awt.headless=true`, font logic `SansSerif`.
- **Đáp án:** 6 ký tự từ bộ **`ABCDEFGHJKMNPQRSTUVWXYZ23456789`** (31 ký tự: chữ hoa + chữ số, đã bỏ ký tự dễ nhầm `0 O 1 I L`), sinh bằng `SecureRandom`. **Không phân biệt hoa/thường**: khi so, bỏ khoảng trắng hai đầu và đổi chữ hoa.
- **Lưu trữ:** `CaptchaStore` (interface) + `InMemoryCaptchaStore`: lưu `{id, HMAC-SHA256(secret, id + ":" + đáp án chuẩn hóa), expiresAt}`; TTL 300 giây theo `Clock`; dọn challenge hết hạn định kỳ (>= 60 giây một lần khi `save`) và khi đầy; trần `app.captcha.max-challenges` (mặc định 10000). Không lưu plaintext; HMAC gắn với `captchaId` nên cùng đáp án khác challenge cho HMAC khác. Chỉ trả `200` sau khi `save` thành công.
- **Lỗi** (bao ADR 0015, thông điệp tiếng Việt):

| HTTP | `error.code` | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai header tương quan |
| 429 | `TOO_MANY_REQUESTS` | khai báo sẵn, **chưa dùng** (rate limiting hoãn, ADR 0023 điểm 1) |
| 500 | `INTERNAL_SERVER_ERROR` | lỗi bất ngờ khi sinh/vẽ ảnh, không lộ chi tiết |
| 503 | `SERVICE_UNAVAILABLE` | không lưu được challenge: store đầy (sau khi dọn hết hạn) hoặc lỗi |

- **Side effects:** thêm một challenge vào bộ nhớ; không đụng DB. Không idempotent (mỗi lần một challenge mới).

### `POST /api/v1/auth/login` — v2.0 (thay đổi so với [0031](../backlog-0031-identity-login-api/api-design-java-api.md))
- **Body thêm hai trường bắt buộc** (JSON vẫn chặt, trường lạ bị từ chối):

| Trường | Kiểu | Ràng buộc |
|---|---|---|
| `captchaId` | string | UUID lấy từ `/auth/captcha`; thiếu/rỗng/không phải UUID → `CAPTCHA_REQUIRED` |
| `captchaAnswer` | string | thiếu/rỗng → `CAPTCHA_REQUIRED`; không phân biệt hoa/thường |

  Hai trường **không** dùng Bean Validation để mã lỗi là `CAPTCHA_REQUIRED` (không phải `VALIDATION_ERROR`); kiểu JSON sai (số thay chuỗi) vẫn là `400 VALIDATION_ERROR` của JSON chặt.
- **Thứ tự xử lý (ADR 0023 điểm 8):** mã tương quan → validate body (`identifier`, `password`) → **verify-and-consume CAPTCHA** → tra user, BCrypt, khóa dòng, khóa tài khoản như 0031.
- **Lỗi mới:**

| HTTP | `error.code` | Khi nào |
|---|---|---|
| 400 | `CAPTCHA_REQUIRED` | thiếu/rỗng `captchaId` hoặc `captchaAnswer`, hoặc `captchaId` không phải UUID; không tiêu thụ challenge nào |
| 400 | `CAPTCHA_INVALID` | sai đáp án, hết hạn, đã dùng, hoặc không tồn tại. Gộp một mã, một thông điệp ("CAPTCHA không đúng hoặc đã hết hạn") để không lộ lý do |
| 503 | `SERVICE_UNAVAILABLE` | store lỗi khi verify |

- **Hiệu ứng của CAPTCHA sai:** không tăng `failed_login_attempts`, không khóa, không ghi `user_security_events`, không cấp refresh token, không đụng DB user. CAPTCHA luôn bị tiêu thụ, kể cả khi sau đó mật khẩu sai (`401`, đếm sai +1 như 0031) hoặc tài khoản đang khóa (`423`).

## Sequence diagram

```mermaid
sequenceDiagram
  actor U as Người dùng
  participant FE as Frontend
  participant API as CaptchaController / AuthController
  participant CS as CaptchaService
  participant ST as CaptchaStore (in-memory)
  participant AS as AuthLoginService
  participant DB as Postgres
  FE->>API: POST /auth/captcha
  API->>CS: generate()
  CS->>CS: đáp án SecureRandom, UUID, PNG, HMAC
  CS->>ST: save(challenge, hạn 300s)
  alt đầy hoặc lỗi
    ST-->>CS: CaptchaStoreException
    CS-->>FE: 503 SERVICE_UNAVAILABLE (không trả ảnh)
  else đã lưu
    CS-->>FE: 200 {captchaId, image, expiresIn} + no-store
  end
  U->>FE: đọc ảnh, nhập đáp án
  FE->>API: POST /auth/login {identifier, password, captchaId, captchaAnswer}
  API->>AS: login(request)
  AS->>CS: verifyAndConsume(captchaId, answer)
  CS->>ST: take(id) (lấy và xóa nguyên tử)
  alt thiếu / sai định dạng
    CS-->>FE: 400 CAPTCHA_REQUIRED
  else không có, hết hạn hoặc HMAC sai
    CS-->>FE: 400 CAPTCHA_INVALID (không đụng DB user)
  else đúng
    CS-->>AS: ok
    AS->>DB: tra user, khóa dòng, cập nhật (như 0031)
    AS-->>FE: 200 + token + cookie, hoặc 401 / 423
  end
```

## Data model
Không có bảng hay migration mới. Trạng thái CAPTCHA chỉ ở bộ nhớ ứng dụng (`ConcurrentHashMap<UUID, CaptchaChallenge>`): mất khi khởi động lại, không chia sẻ giữa các instance. Đổi sang Redis chỉ cần cài đặt khác của `CaptchaStore` (`save`, `take` nguyên tử, TTL), service không đổi.

## Error model
Dạng bao chung của ADR 0015: `{ "success": false, "error": { "code", "message", "details" }, "timestamp" }`. Mã mới: `CAPTCHA_REQUIRED` (400, "Vui lòng nhập mã CAPTCHA"), `CAPTCHA_INVALID` (400, "CAPTCHA không đúng hoặc đã hết hạn"). Không echo `captchaId`/đáp án. Frontend: khi gặp `CAPTCHA_INVALID` hoặc `CAPTCHA_REQUIRED` thì tải CAPTCHA mới.

## Cấu hình và an toàn
| Khóa | Biến môi trường | Mặc định | Ghi chú |
|---|---|---|---|
| `app.captcha.hmac-secret` | `CAPTCHA_HMAC_SECRET` | trống | trống chỉ được ở profile `dev`/`test` (khóa ngẫu nhiên mỗi lần khởi động); profile khác thiếu hoặc < 32 byte → `CaptchaSecretGuard` từ chối khởi động, thông báo không in giá trị |
| `app.captcha.ttl-seconds` | — | 300 | thời hạn challenge, cũng là `expiresIn` |
| `app.captcha.max-challenges` | `CAPTCHA_MAX_CHALLENGES` | 10000 | trần số challenge in-memory |

Không log đáp án, HMAC, secret (chỉ mã lý do `NOT_FOUND|EXPIRED|MISMATCH`). So HMAC bằng `MessageDigest.isEqual` (thời gian hằng). Đáp án dài hơn 64 ký tự bị từ chối sớm (không băm dữ liệu tùy ý).

## Third-party integrations
N/A (không dùng dịch vụ ngoài; ảnh dựng bằng Java AWT trong tiến trình).

## Traceability — use case → operation → test
Đường dẫn test tính từ `backend/src/test/java/com/shopsphere/`.

| TC | Use case | Operation | Test (`file:line`) | Result |
|---|---|---|---|---|
| CAP-01..04 | UC-1 | `POST /auth/captcha` | `identity/CaptchaApiIntegrationTest.java:85` | pass |
| CAP-05 | UC-1 | header chống cache, không lộ đáp án | `identity/CaptchaApiIntegrationTest.java:109` | pass |
| CAP-06 | UC-1 | 20 challenge riêng | `identity/CaptchaApiIntegrationTest.java:124` | pass |
| CAP-07 | UC-1 | store chỉ giữ HMAC | `identity/CaptchaApiIntegrationTest.java:135`, `common/captcha/CaptchaComponentsTest.java:75` | pass |
| CAP-08 | UC-1 | thiếu `X-Client-Message-Id` | `identity/CaptchaApiIntegrationTest.java:157` | pass |
| CAP-09 | UC-1 | body bị bỏ qua, GET bị từ chối | `identity/CaptchaApiIntegrationTest.java:167` | pass (GET trả 401, xem Assumptions) |
| CAP-10 | UC-2 | login v2.0 thành công | `identity/LoginCaptchaApiIntegrationTest.java:160` | pass |
| CAP-11 | UC-2 | không phân biệt hoa/thường | `identity/LoginCaptchaApiIntegrationTest.java:173`, `identity/service/CaptchaServiceTest.java:67` | pass |
| CAP-12 | UC-3 | `CAPTCHA_REQUIRED` | `identity/LoginCaptchaApiIntegrationTest.java:183`, `identity/service/CaptchaServiceTest.java:119` | pass |
| CAP-13 | UC-4 | đáp án sai, không để lại dấu vết | `identity/LoginCaptchaApiIntegrationTest.java:206` | pass |
| CAP-14 | UC-4 | id không tồn tại cùng thông điệp | `identity/LoginCaptchaApiIntegrationTest.java:227` | pass |
| CAP-15 | UC-4 | dùng lại challenge | `identity/LoginCaptchaApiIntegrationTest.java:242` | pass |
| CAP-16 | UC-5 | CAPTCHA đúng, mật khẩu sai | `identity/LoginCaptchaApiIntegrationTest.java:255` | pass |
| CAP-17 | UC-4 | sai rồi đúng vẫn INVALID | `identity/LoginCaptchaApiIntegrationTest.java:271` | pass |
| CAP-18 | UC-4 | hết hạn 300 giây | `identity/LoginCaptchaApiIntegrationTest.java:282`, `identity/service/CaptchaServiceTest.java:96,107` | pass |
| CAP-19 | UC-6 | 12 request đồng thời | `identity/LoginCaptchaApiIntegrationTest.java:298`, `common/captcha/CaptchaComponentsTest.java:163` | pass |
| CAP-20 | UC-5 | tài khoản LOCKED | `identity/LoginCaptchaApiIntegrationTest.java:330` | pass |
| CAP-21 | UC-4 | 20 CAPTCHA sai không đổi tài khoản | `identity/LoginCaptchaApiIntegrationTest.java:345` | pass |
| CAP-22 | UC-7 | store lỗi khi sinh → 503 | `identity/CaptchaApiIntegrationTest.java:183`, `identity/service/CaptchaServiceTest.java:139` | pass |
| CAP-23 | UC-7 | store lỗi khi verify → 503 | `identity/LoginCaptchaApiIntegrationTest.java:363`, `identity/service/CaptchaServiceTest.java:150` | pass |
| CAP-24 | UC-7 | store đầy → 503, hết hạn → 200 | `identity/CaptchaStoreFullIntegrationTest.java:67`, `common/captcha/CaptchaComponentsTest.java:134` | pass |
| CAP-25 | UC-1, UC-2 | log sạch | `identity/CaptchaApiIntegrationTest.java:197`, `identity/LoginCaptchaApiIntegrationTest.java:377`, `identity/service/CaptchaServiceTest.java:162` | pass |
| CAP-26 | — | test cũ của login/logout/`/me`/đổi mật khẩu vẫn xanh | `LoginApiIntegrationTest`, `LogoutApiIntegrationTest`, `AuthMeApiIntegrationTest`, `ChangePasswordApiIntegrationTest`, `Login*IntegrationTest` (đã đưa CAPTCHA vào qua `CaptchaTestSupport`) | pass |
| CAP-27 | — | thiếu secret ngoài dev/test → không khởi động | `common/captcha/CaptchaSecretGuardTest.java:26` | pass |

## Compatibility & migration
**BREAKING (Login):** mọi client gọi `POST /auth/login` phải lấy CAPTCHA trước và gửi `captchaId` + `captchaAnswer`; thiếu → `400 CAPTCHA_REQUIRED`. Thứ tự rollout: backend và frontend phát hành cùng nhau (frontend chưa làm trong ticket này, cần ticket riêng, nên hiện frontend đăng nhập sẽ hỏng cho tới khi cập nhật). Triển khai thật ngoài dev/test cần đặt `CAPTCHA_HMAC_SECRET` (>= 32 byte) vào môi trường và `.env.example` ở gốc repo (ngoài phạm vi `backend/`, PM chuyển cho `ops`). Rollback: hoàn nguyên commit; không có dữ liệu hay migration cần dọn.

## Assumptions & open questions
- Store in-memory: restart làm mọi CAPTCHA đang chờ mất (người dùng chỉ cần tải lại); không dùng được khi chạy nhiều instance (cần Redis, ticket sau).
- Chưa có rate limiting: kẻ gọi `/auth/captcha` hàng loạt chỉ bị chặn bởi trần `max-challenges` (đầy → 503 cho cả người dùng thật cho tới khi hết hạn). Rủi ro đã được Owner chấp nhận (ADR 0023 điểm 1).
- CAP-09 ghi "GET → 405", nhưng chuỗi bảo mật hiện tại trả `401` cho mọi phương thức không được mở trên đường dẫn `/auth/*` chưa xác thực (cùng hành vi với `GET /auth/login`, đã có test ở 0028/0031); test khẳng định 4xx, không 5xx. Đề nghị PM xác nhận hành vi 401 là đủ.
- Font `SansSerif` là font logic của JVM; trên image Docker tối giản cần có thư viện font (ví dụ `fontconfig`, `fonts-dejavu-core`), nếu không `Font` không dựng được và sinh CAPTCHA trả 500. Cần nhớ khi `ops` dựng image.
- Độ khó chống OCR của ảnh chưa được đánh giá (ngoài phạm vi).

## Verification
Xem mục Outcome của ticket: số test của `sh ./mvnw -B clean verify` và quan sát `curl` thật trên Postgres 16.
