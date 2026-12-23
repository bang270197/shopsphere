# Backlog 0028: Identity — API đăng ký tài khoản CUSTOMER (`POST /api/v1/auth/register`)

**Status:** Awaiting Owner  ·  **Priority:** High  ·  **Surfaces:** java-api  ·  **Doc tier:** Full  ·  **Doc lead:** java-api  ·  **Test cases:** [docs/backlog-0028-identity-register-api/test-cases.md](../docs/backlog-0028-identity-register-api/test-cases.md) (BA, 63 TC; qa PASS 52/52 + Phase 2 8/8; Phase 3 thêm TC-61..63)  ·  **Opened:** 2026-12-23
**Epic:** ShopSphere Identity & RBAC (lát cắt 2). **Phụ thuộc:** ticket 0027 phải xong trước (dạng bao, `ErrorCode`, `/api/v1`, BCrypt, MapStruct, V4).

## Context / problem
Cho phép người dùng tạo tài khoản **CUSTOMER** mới. Owner soạn hợp đồng ban đầu (file tạm `Register.md`), đã được đánh giá và bổ sung; **bản hợp đồng cuối cùng nằm trong ticket này và trong ADR 0015** (file tạm có thể xóa khi ticket xong). Làm **từng lớp theo thứ tự** để Owner đọc được: Request DTO và validation → Repository → Service → Controller và bảo mật → xử lý lỗi → test tích hợp.

**Read first (luật):** `backend/documents/coding-conventions.md` (toàn bộ, đặc biệt mục 3, 4, 5, 6, 10), ADR 0006, 0008, 0010, 0011, 0012, 0013, **0015**; `02-identity-data-model.md`; ticket 0027 (hạ tầng đã có). Ticket 0024–0027 là lịch sử (không sửa file ticket).

**Auto-persisted:** No — Owner viết hợp đồng và chọn `fullName`/`phone`, dạng bao qua hộp thoại 2026-12-23.

## Contract (hợp đồng cuối cùng, đã gộp bổ sung)

**Endpoint:** `POST /api/v1/auth/register` · không cần xác thực (public) · `Content-Type: application/json` · thành công `201 Created`. Controller khai báo `/auth/register` (prefix do `ApiPrefixConfig`). Chỉ tạo vai trò `CUSTOMER`; **không nhận vai trò từ client**; **không tự đăng nhập**, không trả token.

**Request**
```json
{
  "username": "customer01",
  "email": "customer01@example.com",
  "password": "StrongPass123",
  "confirmPassword": "StrongPass123",
  "fullName": "Nguyễn Văn A",
  "phone": "0912345678"
}
```
Trường lạ (ví dụ `"roles":["ADMIN"]`) → 400 `VALIDATION_ERROR` (không bao giờ cấp ADMIN).

| Trường | Bắt buộc | Quy tắc |
|---|---|---|
| `username` | Có | Cắt khoảng trắng đầu/cuối, **giữ nguyên hoa/thường**; 4–50 ký tự; chỉ ASCII `A-Z a-z 0-9 _ .`; không khoảng trắng giữa chuỗi; bắt đầu và kết thúc bằng chữ hoặc số; không thuộc danh sách giữ chỗ `admin`, `administrator`, `root`, `system`, `support`, `staff`, `shopsphere` (so sánh không phân biệt hoa/thường); duy nhất không phân biệt hoa/thường, **kể cả tài khoản đã xóa mềm** |
| `email` | Có | Cắt khoảng trắng, giữ nguyên hoa/thường; định dạng hợp lệ và tên miền có dấu chấm (`user@localhost` bị từ chối); tối đa 255 ký tự; duy nhất không phân biệt hoa/thường, kể cả đã xóa mềm |
| `password` | Có | Tối thiểu 8 **ký tự**; tối đa **72 byte UTF-8** (giới hạn BCrypt, không tự cắt); **không trim**; không có yêu cầu độ phức tạp thêm |
| `confirmPassword` | Có | Phải **trùng khớp chính xác** `password`; chỉ để so sánh, không lưu |
| `fullName` | Có | Cắt khoảng trắng; 1–150 ký tự |
| `phone` | Có | Cắt khoảng trắng; đúng 10 chữ số, bắt đầu bằng 0 (không unique) |

Ví dụ username: `Customer01` hợp lệ; `customer01` trùng `Customer01`; `customer_01`, `customer.01` hợp lệ; `customer 01`, `cus`, `..user`, `_user` không hợp lệ; `Admin` bị từ chối (giữ chỗ). Ví dụ email: `User@example.com` hợp lệ; `user@example.com` trùng; `user@`, `user@localhost` không hợp lệ.

**Response `201 Created`** (dạng bao ADR 0015; **không** trả password, hash, token, SĐT, thông tin quản trị nội bộ):
```json
{
  "success": true,
  "data": {
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "username": "customer01",
    "email": "customer01@example.com",
    "fullName": "Nguyễn Văn A",
    "status": "ACTIVE",
    "roles": ["CUSTOMER"],
    "createdAt": "2026-12-23T02:03:00Z"
  },
  "timestamp": "2026-12-23T02:03:00Z"
}
```

**Lỗi** (dạng bao lỗi ADR 0015: `{ "success": false, "error": { "code", "message", "details" }, "timestamp" }`):

| HTTP | `error.code` | Khi nào |
|---|---|---|
| 400 | `VALIDATION_ERROR` | Thiếu/sai định dạng bất kỳ trường nào, trường lạ, JSON sai; `details` = `trường → thông điệp tiếng Việt` (không chứa giá trị đã nhập). Gồm cả mật khẩu quá 72 byte (`details.password`) |
| 400 | `PASSWORD_MISMATCH` | Các trường hợp lệ nhưng `password` ≠ `confirmPassword` (chỉ xét sau khi validate cấu trúc qua) |
| 409 | `USERNAME_ALREADY_EXISTS` | Username đã được dùng (không phân biệt hoa/thường, kể cả đã xóa mềm) |
| 409 | `EMAIL_ALREADY_EXISTS` | Email đã được dùng (cùng quy tắc) |
| 500 | `INTERNAL_SERVER_ERROR` | Lỗi hệ thống, gồm role `CUSTOMER` thiếu/đã xóa mềm/không `is_assignable` (ghi log lỗi cấu hình, không lộ chi tiết) |

Thứ tự phát hiện: validate cấu trúc → `PASSWORD_MISMATCH` → username trùng → email trùng. Nếu cả hai trùng, trả `USERNAME_ALREADY_EXISTS`. Unique index của DB là lớp bảo vệ cuối khi có request đồng thời: lỗi vi phạm unique được dịch theo **tên chỉ mục** (`ux_users_username_lower` → `USERNAME_ALREADY_EXISTS`, `ux_users_email_lower` → `EMAIL_ALREADY_EXISTS`).

## Goal & non-goals
- **Goal:** API đăng ký đúng hợp đồng trên, tạo `User` (`ACTIVE`, `passwordChangedAt` = lúc tạo) + `user_roles` (`CUSTOMER`, `assigned_by` rỗng) + sự kiện `USER_REGISTERED` **trong một transaction**.
- **Non-goals:** đăng nhập/JWT, xác thực email, giới hạn tần suất, CAPTCHA, `PUT /me`, sổ địa chỉ, bootstrap ADMIN, frontend, `.env.example`, sửa V1–V4.

## Plan (java-api, TDD từng lớp: viết test, thấy FAIL, rồi code; báo cáo từng lớp)
1. **Request DTO và validation:** `RegisterRequest` (record, `toString()` **không in** `password`/`confirmPassword`), annotation `@ValidUsername`, `@ValidEmail`, `@ValidPhone` + validator (null hợp lệ, có unit test; thông điệp là tên `ErrorCode`/khóa thông điệp theo ADR 0010) và kiểm mật khẩu tối đa 72 byte UTF-8. Cắt khoảng trắng ở username/email/fullName/phone **sau** validate cấu trúc hoặc qua một bước chuẩn hóa tách bạch (ghi lựa chọn); không bao giờ cắt `password`.
2. **Repository:** `UserRepository`: truy vấn native `existsUsernameIncludingDeleted(String)` và `existsEmailIncludingDeleted(String)` (`lower()`, **cố ý bỏ qua xóa mềm**, comment lý do vì `@SQLRestriction`); `RoleRepository.findByCodeAndDeletedAtIsNull`; `UserRoleRepository`, `SecurityEventRepository` dùng sẵn.
3. **Service** `AuthRegistrationService` (class cụ thể, ADR 0010): `register(RegisterRequest, ClientContext)` — kiểm `PASSWORD_MISMATCH`, trùng username rồi email, tìm role `CUSTOMER` (thiếu/đã xóa/không `is_assignable` → 500, **trước khi tạo user**), băm BCrypt **ngoài** transaction, rồi `@Transactional`: tạo `User` (đặt `passwordChangedAt`), `saveAndFlush` (dịch `DataIntegrityViolationException` theo tên chỉ mục sang 409), tạo `UserRole(userId, roleId, null)`, ghi `SecurityEvent` `USER_REGISTERED` (`result = SUCCESS`, `actorUserId` rỗng, IP và user-agent từ request — user-agent cắt còn 500 ký tự, `metadata` chỉ `{"role":"CUSTOMER"}`, không email/username/SĐT). Trả `RegisterResponse` qua MapStruct (`mapper` package, ADR 0010). Không audit đăng ký thất bại.
4. **Controller và bảo mật:** `AuthController` (`/auth/register`, `@Valid @RequestBody`, trả `201` với `ApiResponse.success`); `SecurityConfig` mở **đúng** `POST /api/v1/auth/register` (`permitAll`), mọi thứ khác vẫn `denyAll`/yêu cầu xác thực; CSRF vẫn tắt (API không dùng cookie).
5. **Xử lý lỗi:** bổ sung `ErrorCode` và ánh xạ còn thiếu (thông điệp trường, tên chỉ mục → mã), dùng lại `GlobalExceptionHandler` của 0027.
6. **Test (viết trước, 52 TC trong test-cases.md):** validator unit, service unit (Mockito) và **integration thật** (`@SpringBootTest` + Testcontainers Postgres + `MockMvc`/HTTP): luồng thành công, mọi lỗi 400/409, xóa mềm, hai request đồng thời cùng username (nhiều luồng), rollback khi bước gán role/ghi sự kiện lỗi (ví dụ spy ném lỗi) không để lại `users`, mật khẩu lưu là BCrypt, response/log/sự kiện không lộ bí mật.
7. **Tài liệu:** `use-case.md` (luồng, flowchart Mermaid, ma trận lỗi), `api-design-java-api.md` (hợp đồng **cuối cùng** ở trên, sequence diagram Mermaid, ánh xạ use case → test; đủ để thay `Register.md`) trong `management/docs/backlog-0028-identity-register-api/`; `02-identity-data-model.md` nếu có đổi; `01-overview.md` nếu cần; hàng 0028 trong `management/docs/INDEX.md`. Không viết liên kết tới `Register.md` trong tài liệu hay code.

## Verification (evidence bar)
`sh ./mvnw -B clean verify` BUILD SUCCESS với số test (0 lỗi, `ModuleBoundaryTest` xanh, số test từ log Maven); chạy ứng dụng profile dev trên Postgres 16 thật và **`curl` thật** `POST /api/v1/auth/register`: 201 với body đúng, rồi từng lỗi (409 username, 409 email khác hoa/thường, 400 mật khẩu ngắn, 400 `PASSWORD_MISMATCH`, 400 trường lạ `roles`), kèm kết quả `psql` chứng minh `users.password_hash` là BCrypt (`$2…`, 60 ký tự), một dòng `user_roles` `CUSTOMER` với `assigned_by` rỗng, và một sự kiện `USER_REGISTERED`; Javadoc tiếng Việt trên mọi class/method viết tay mới; sau đó `qa` chạy 52 TC; PM kiểm độc lập. Máy macOS: Docker chạy, Java 21, dùng `sh ./mvnw`.

## Phase 2 — sửa phát hiện của qa, 2026-12-23
`qa` PASS 52/52 nhưng còn lỗi thật trên endpoint công khai và vài test thiếu (mutation không bị bắt). Sửa trước khi đóng ticket:
1. **QA-04 (P2) — `fullName` chứa NUL (`\u0000`) trả 500 kèm stack trace** (Postgres không nhận NUL trong `text`); phải là `400 VALIDATION_ERROR`, `details.fullName`. **QA-04b (P3)** — `@Size` đếm đơn vị UTF-16 nên 76 emoji bị từ chối; hợp đồng nói 1–150 **ký tự**. **Sửa:** thay `@Size` bằng `@ValidFullName` (validator tùy biến, null hợp lệ, có unit test): không rỗng sau khi cắt, **1–150 code point**, không chứa ký tự điều khiển (NUL, xuống dòng, tab, `\p{Cntrl}`), thêm mã `FULL_NAME_INVALID` (thông điệp trường). Kiểm tương tự có hệ thống cho **mọi trường chuỗi** của request (username, email, phone đã bị validator chặn; password và confirmPassword **không** được trim nhưng NUL/điều khiển trong password cũng phải ra 400 hoặc được xử lý an toàn — ghi hành vi thực tế và quyết định trong báo cáo).
2. **QA-11/QA-13 (P3) — Jackson chưa chặt:** số hoặc boolean JSON bị ép thành chuỗi (`"password": 12345678`), khóa JSON trùng và dữ liệu thừa sau JSON vẫn cho 201. **Sửa (cấu hình, áp mọi endpoint, ADR 0015 điểm 4):** `MapperFeature.ALLOW_COERCION_OF_SCALARS=false`, `DeserializationFeature.FAIL_ON_TRAILING_TOKENS=true`, `JsonParser.Feature.STRICT_DUPLICATE_DETECTION=true`; mỗi trường hợp ra `400 VALIDATION_ERROR` dạng bao.
3. **Log mật khẩu sinh sẵn của Spring:** loại `UserDetailsServiceAutoConfiguration` khỏi cấu hình tự động (ứng dụng dùng JWT, không có người dùng mặc định); test chứng minh ngữ cảnh khởi động bình thường, không còn dòng `Using generated security password`, và `denyAll`/401 không đổi.
4. **Test thiếu (mutation M09a, M14, M35):** `POST /api/v1/auth/login` và `POST /api/v1/auth/anything` vẫn `401` (chỉ `POST /api/v1/auth/register` được mở); `password=Password1` vs `confirmPassword=password1` → `PASSWORD_MISMATCH`; `X-Forwarded-For` bị bỏ qua: `ip_address` trong sự kiện là `getRemoteAddr()`.
5. **Tài liệu:** bỏ câu cũ trong `api-design-java-api.md` (mục Assumptions) "cần chỉnh TC nếu muốn 405"; thêm mã `FULL_NAME_INVALID` và các hành vi mới; cập nhật bảng UC → test; `02-identity-data-model.md`/`01-overview.md` nếu cần.
- **Ngoài phạm vi (ghi nhận, không sửa):** QA-07 (`User-Agent` 20000 ký tự do Tomcat trả HTML 400, như F5 của 0027); Hibernate ghi `ERROR ... Detail: Key (lower(username))=(...)` kèm giá trị khi hai request tranh nhau (vệ sinh log, đã ghi vào danh sách việc còn mở); M04/M04b chỉ `UserDuplicateCheckRepositoryTest` bắt được vì chỉ mục DB che ở tầng tích hợp (chấp nhận, đã có test repository).
- Vẫn TDD: viết test trước, thấy đỏ, rồi sửa; `clean verify` xanh; PM kiểm độc lập; qa chỉ kiểm lại TC-53..60 và các biến thể phá thử liên quan.

## Phase 3 — sửa phát hiện còn lại của qa Phase 2, 2026-12-23
`qa` Phase 2 PASS 8/8 và 17/17 mutation bị bắt; còn các phát hiện nhỏ nhưng có một điểm làm **biến đổi thầm lặng dữ liệu người dùng**:
1. **F2 (P3, ưu tiên):** surrogate **lẻ** (ví dụ JSON `"\ud800"`) được nhận 201: `fullName` bị lưu thành `A?B`, và **mật khẩu bị mã hóa thành `?` rồi mới băm** — mật khẩu bị đổi mà không ai biết. **Sửa:** `@ValidFullName` và `@ValidPassword` từ chối chuỗi chứa surrogate lẻ (cặp surrogate hợp lệ tức emoji vẫn nhận): `details.fullName` (`FULL_NAME_INVALID`) và `details.password` (`PASSWORD_INVALID`), 400 `VALIDATION_ERROR`; `confirmPassword` được xử lý nhất quán (ghi hành vi). Nếu Jackson thay surrogate lẻ trước khi tới validator và không thể phát hiện ở đó, tìm cách phát hiện ở tầng phù hợp (ví dụ cấu hình parser chặt) và giải thích.
2. **F1 (P3):** `fullName` chỉ gồm U+00A0 (NBSP, `strip()`/`isBlank()` của Java không coi là khoảng trắng) vẫn nhận 201. **Sửa:** coi mọi ký tự thuộc `Character.isWhitespace`, `Character.isSpaceChar` (gồm U+00A0, U+2007, U+202F, U+3000...) là khoảng trắng khi kiểm "không rỗng" (và cắt đầu/cuối cho nhất quán, giữ chữ hợp lệ).
3. **F3 (thông tin → làm luôn vì cùng chỗ):** U+2028, U+2029 (và các ký tự định dạng tàng hình như U+200B, U+FEFF, U+202E ghi đè chiều) trong `fullName` bị từ chối.
4. **F7:** thêm Javadoc tiếng Việt còn thiếu ở test: `ApplicationIntegrationTest` (class và hai test), `RegisterApiIntegrationTest` (hàm hỗ trợ, nhà cung cấp tham số), `RegisterRequestTest.valid`.
- **Ngoài phạm vi (ghi nhận):** F4 (lỗi JSON cấp cấu trúc trả `details: {}`), tác động toàn cục của `StrictJsonConfig` lên các endpoint JSON công khai sau này (sẽ kiểm khi có endpoint), CORS thật và profile `prod`.
- Vẫn TDD (test đỏ trước), `clean verify` xanh, PM kiểm độc lập; chạy `curl` thật cho TC-61..63.

## Outcome
- Files changed (`backend/`): `identity/controller/AuthController`; `identity/service/{AuthRegistrationService,RegistrationWriter}`; `identity/mapper/RegisterMapper`; `identity/dto/{RegisterRequest,RegisterResponse,ClientContext}`; `identity/dto/validation/` (`@ValidUsername`, `@ValidEmail`, `@ValidPhone`, `@ValidPassword`, `@ValidFullName` + validator, `UnicodeText`); `identity/repository/UserRepository` (hai truy vấn native kiểm trùng bỏ qua xóa mềm); `common/error/ErrorCode` (mã thông điệp theo trường); `common/security/SecurityConfig` (mở đúng `POST /api/v1/auth/register`); `common/config/StrictJsonConfig` + `application.yml` (JSON chặt, loại `UserDetailsServiceAutoConfiguration`); 183 test ở Phase 1, 51 ở Phase 2, 76 ở Phase 3; tài liệu `use-case.md`, `api-design-java-api.md`, `02-identity-data-model.md`, `01-overview.md`.
- Verified via (agent): Phase 1 `clean verify` 409 test; Phase 2 460; Phase 3 **536 test**, Failures 0, Errors 0, Skipped 0; TDD thấy đỏ trước ở cả ba phase; `curl` thật trên Postgres 16: 201 đúng body, 409 username/email (khác hoa/thường), 400 mật khẩu ngắn, `PASSWORD_MISMATCH`, trường lạ `roles`, JSON sai; psql: hash `$2a$` dài 60, một `user_roles` `CUSTOMER` với `assigned_by` rỗng, một `USER_REGISTERED` `SUCCESS`, không audit đăng ký thất bại; đồng thời qua HTTP thật: 10 request cùng username → 1×201 + 9×409, cùng email khác hoa/thường → 1×201 + 9×409, 20 request khác nhau → 20×201.
- Verified via (PM, independent): `sh ./mvnw -B clean verify` exit 0 ở mỗi phase (409, 460, 536 test, 0 lỗi); `git diff` V1–V4 rỗng; đọc `AuthRegistrationService`, `RegistrationWriter`, `AuthController`, `RegisterRequest`, `SecurityConfig`, `UnicodeText`, `PasswordValidator`, `FullNameValidator`; cổng 8081 trống, không còn container. **Phase 3 chưa được `qa` chạy lại**: chỉ có test của agent (kể cả test qua HTTP thật) và kiểm của PM; cần `qa` xác nhận nếu Owner muốn.
- Evidence: qa Phase 1 PASS 52/52 (`curl` + `psql` thật, ~86 tài khoản, song song 3 vòng, 47 biến thể phá bản sao: 41 bị bắt đúng test, các biến thể còn lại đã bổ sung test) và Phase 2 PASS 8/8 (TC-53..60, 17/17 biến thể phá bị bắt, đánh giá quyết định từ chối NUL trong mật khẩu là hợp lý).
- Docs: `docs/backlog-0028-identity-register-api/` (use-case, api-design-java-api là hợp đồng cuối cùng thay thế file tạm của Owner, test-cases 63 TC, qa-report) + `backend/documents/architecture/02-identity-data-model.md`; hàng trong `docs/INDEX.md`.
- QA: **PASS** — Phase 1 52/52, Phase 2 8/8; Phase 3 (TC-61..63) 3/3 PASS (lượt `qa` của ticket 0030, mutation MC1..MC7 đều bị bắt); [qa-report](../docs/backlog-0028-identity-register-api/qa-report.md).
- Rulings (PM, Owner có thể đổi): (1) `GET`/mọi method khác `POST` tới `/api/v1/auth/register` trả **401** chứ không 405 vì chỉ mở đúng `POST` và `denyAll` chạy trước — cost nếu sai: mở đường dẫn cho mọi method rồi tự trả 405; (2) username chỉ ASCII `A-Za-z0-9_.`, bắt đầu và kết thúc bằng chữ hoặc số, có danh sách tên giữ chỗ (`admin`, `administrator`, `root`, `system`, `support`, `staff`, `shopsphere`); (3) email phải có tên miền chứa dấu chấm; (4) mật khẩu chứa NUL hoặc surrogate lẻ bị từ chối (`PASSWORD_INVALID`), mật khẩu không bao giờ bị cắt hay biến đổi; (5) `fullName` đếm theo code point (1–150), từ chối ký tự điều khiển, tách dòng, ký tự định dạng tàng hình (chỉ nhận ZWJ/ZWNJ khi nối hai ký tự nhìn thấy, để emoji ghép và tên Ba Tư hợp lệ), cắt khoảng trắng Unicode ở hai đầu; (6) IP sự kiện là `getRemoteAddr()`, chưa tin `X-Forwarded-For` — cost nếu sai: sau reverse proxy IP ghi là của proxy cho tới khi cấu hình `forward-headers-strategy`; (7) vẫn chạy `qa` dù Owner đã nói không cần reviewer.
- **Chưa làm / việc còn mở:** giới hạn tần suất, xác thực email, CAPTCHA; việc báo "đã dùng" cho phép dò tài khoản tồn tại; Hibernate ghi `ERROR ... Detail: Key (...)` kèm giá trị username/email khi hai request tranh nhau; `User-Agent` quá dài do Tomcat trả HTML 400 (QA-07); lỗi JSON cấp cấu trúc trả `details: {}` (F4); ký tự trông trống không phải khoảng trắng như U+3164 và U+2800 vẫn lọt; phản hồi JSON escape emoji thành `\uD83D\uDE00` (hợp lệ); `StrictJsonConfig` mới kiểm bằng test, sẽ kiểm bằng `curl` khi có endpoint JSON công khai thứ hai; surrogate lẻ ở trường chuỗi của endpoint sau này phải tự kiểm hoặc dùng bộ giải mã toàn cục.
- Harness delta: (1) quy tắc ArchUnit viết rộng nằm im vì chưa có mã gọi vào, ticket đầu tiên có mã chạm vào đối tượng đó mới lộ (UserHardDeleteRuleTest) — ticket hạ tầng phải kèm test dương tính giả; (2) `qa` thử phá bản sao phát hiện nhiều lỗ test mà test xanh không thấy (kiểm trùng bỏ qua xóa mềm, tin `X-Forwarded-For`); nên bắt buộc mutation cho ticket có ràng buộc bảo mật; (3) tên biến `path` trong script zsh đè lên `PATH`; (4) lỗi API/mạng làm agent bị ngắt giữa chừng hai lần: sau khi bị ngắt phải kiểm cây nguồn, tiến trình và container sót lại trước khi giao lại; (5) `qa` cần chỉ dẫn rõ trong quy ước về Javadoc cho mã test.

