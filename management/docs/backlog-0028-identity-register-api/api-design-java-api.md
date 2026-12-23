# API design — POST /api/v1/auth/register (java-api)

**Ticket:** [backlog/0028-identity-register-api.md](../../backlog/0028-identity-register-api.md) · **Use cases:** [use-case.md](use-case.md) · **Test cases:** [test-cases.md](test-cases.md) · **Tier:** Full · **Date:** 2026-12-23
**Compatibility:** endpoint mới, không phá consumer nào. Hạ tầng (dạng bao, `ErrorCode`, `/api/v1`) xem [ticket 0027](../backlog-0027-api-foundation-envelope-errorcode/api-design-java-api.md); quyết định: ADR 0015. Tài liệu này là **hợp đồng cuối cùng** của endpoint.
**Ghi chú ticket 0030 (Phase 3, `BREAKING` cho client của endpoint này):** request đăng ký **phải** có header `X-Client-Message-Id` đúng `<tiền tố>-<yyyyMMddHHmmssSSS UTC>`; người chưa đăng nhập dùng tiền tố **`anonymous`** (ví dụ `anonymous-20261223071904105`, không dùng chữ đang gõ trong ô username). Thiếu hoặc sai → `400` mã lỗi mới `CLIENT_MESSAGE_ID_INVALID` (không tạo user, không tạo sự kiện, đứng trước mọi kiểm tra khác kể cả validation). `metadata` của `USER_REGISTERED` luôn có `clientMessageId` của request (`{"role":"CUSTOMER","clientMessageId":"anonymous-20261223071904105"}`); body request/response thành công không đổi. Xem [api-design của 0030](../backlog-0030-logging-and-request-correlation/api-design-java-api.md).
**Ghi chú ticket 0029 (refactor, KHÔNG đổi hợp đồng):** `AuthController` nay `extends BaseController` (ADR 0016) và `ApiPrefixConfig` chọn tiền tố theo `@ApiVersion` (ADR 0017; không annotation = v1). Đường dẫn, request, response, status và mã lỗi của endpoint này giữ nguyên; chi tiết: [backlog-0029-base-controller](../backlog-0029-base-controller/api-design-java-api.md).

## Overview
Tạo tài khoản **CUSTOMER**. Công khai (không xác thực). **Không nhận vai trò từ client**, **không tự đăng nhập**, không trả token/cookie. Cùng một transaction: `User` (`ACTIVE`, `passwordChangedAt` = lúc tạo) + `user_roles` (`CUSTOMER`, `assigned_by` rỗng) + `user_security_events` (`USER_REGISTERED`).

## Endpoints
`POST /api/v1/auth/register` · `Content-Type: application/json` · thành công `201 Created`. Controller khai báo `/auth/register`; tiền tố do `ApiPrefixConfig`. `Accept` bị bỏ qua (luôn JSON). Chỉ **đúng** `POST` này được `permitAll`; method khác tới cùng đường dẫn nhận `401` (chuỗi bảo mật `denyAll`).

### Header bắt buộc
`X-Client-Message-Id: anonymous-20261223071904105` (do client sinh; định dạng, cách sinh và ma trận lỗi ở [api-design của 0030](../backlog-0030-logging-and-request-correlation/api-design-java-api.md)).

### Request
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
Trường lạ (ví dụ `"roles":["ADMIN"]`, `role`, `status`, `id`, `deletedAt`) → `400 VALIDATION_ERROR`; không bao giờ cấp ADMIN.

| Trường | Bắt buộc | Quy tắc | Mã thông điệp (`details`) |
|---|---|---|---|
| `username` | Có | Cắt khoảng trắng đầu/cuối, **giữ hoa/thường**; 4–50 ký tự; chỉ ASCII `A-Z a-z 0-9 _ .`; bắt đầu và kết thúc bằng chữ hoặc số; không thuộc `admin`, `administrator`, `root`, `system`, `support`, `staff`, `shopsphere` (không phân biệt hoa/thường); duy nhất không phân biệt hoa/thường **kể cả tài khoản đã xóa mềm** | `FIELD_REQUIRED`, `USERNAME_INVALID`, `USERNAME_RESERVED` |
| `email` | Có | Cắt khoảng trắng, giữ hoa/thường; định dạng hợp lệ, tên miền có dấu chấm (`user@localhost` bị từ chối), ≤ 255 ký tự; duy nhất không phân biệt hoa/thường, kể cả đã xóa mềm | `FIELD_REQUIRED`, `EMAIL_INVALID` |
| `password` | Có | Tối thiểu 8 **ký tự** (code point); tối đa **72 byte UTF-8** (giới hạn BCrypt, không tự cắt); **không trim**; **không chứa NUL** (`\u0000`) và **không chứa surrogate lẻ** (Phase 3: `\ud800`..`\udfff` không thành cặp; cặp hợp lệ tức emoji vẫn nhận); không yêu cầu độ phức tạp | `FIELD_REQUIRED`, `PASSWORD_TOO_SHORT`, `PASSWORD_TOO_LONG`, `PASSWORD_INVALID` |
| `confirmPassword` | Có | Trùng khớp **chính xác** `password`; chỉ so sánh, không lưu | `FIELD_REQUIRED`; lệch → `PASSWORD_MISMATCH` |
| `fullName` | Có | Cắt khoảng trắng **Unicode** hai đầu (`Character.isWhitespace` hoặc `isSpaceChar`: gồm NBSP U+00A0, U+2007, U+202F, U+3000; chỉ trường này, username/email/phone vẫn cắt bằng `String.strip()`); không rỗng sau khi cắt (chỉ toàn khoảng trắng Unicode báo `FIELD_REQUIRED`); 1–150 **code point** (150 emoji hợp lệ, 151 không); không chứa ký tự điều khiển ISO (NUL, xuống dòng, tab, DEL, nhóm C1), **surrogate lẻ**, dấu tách dòng/đoạn **U+2028/U+2029** hay ký tự định dạng tàng hình (`Character.FORMAT`: U+200B, U+FEFF, U+202E, U+00AD, U+2060, thẻ emoji...). **Ngoại lệ có chủ đích:** ZWJ (U+200D, emoji ghép/chữ Ấn) và ZWNJ (U+200C, tên Ba Tư) chỉ hợp lệ khi nối hai ký tự nhìn thấy (không ở đầu/cuối, không liền nhau, không cạnh khoảng trắng). Chữ có dấu, ký tự ghép, CJK, emoji hợp lệ | `FIELD_REQUIRED`, `FULL_NAME_INVALID` |
| `phone` | Có | Cắt khoảng trắng; đúng 10 chữ số ASCII, bắt đầu bằng 0; không unique | `FIELD_REQUIRED`, `PHONE_INVALID` |

Ví dụ username: `Customer01` hợp lệ; `customer01` trùng `Customer01`; `customer_01`, `customer.01` hợp lệ; `customer 01`, `cus`, `..user`, `_user` không hợp lệ; `Admin` bị từ chối (giữ chỗ). Email: `User@example.com` hợp lệ; `user@example.com` trùng; `user@`, `user@localhost` không hợp lệ.

### Response `201 Created`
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
    "createdAt": "2026-12-23T02:03:00.000Z"
  },
  "timestamp": "2026-12-23T02:03:00.012Z"
}
```
**Không** trả password, confirmPassword, hash, token, SĐT, thông tin quản trị nội bộ; không `Set-Cookie`/`Authorization`. Thời gian ISO-8601 UTC có `Z`, tối đa mili-giây.

### Lỗi (dạng bao lỗi ADR 0015)
`{ "success": false, "error": { "code", "message", "details" }, "timestamp" }`

| HTTP | `error.code` | Khi nào |
|---|---|---|
| 400 | `VALIDATION_ERROR` | Thiếu/sai định dạng bất kỳ trường nào, trường lạ, JSON sai, body rỗng; `details` = `trường → thông điệp tiếng Việt`, không chứa giá trị đã nhập (gồm mật khẩu quá 72 byte ở `details.password`). Trường lạ/JSON sai: `details` rỗng |
| 400 | `CLIENT_MESSAGE_ID_INVALID` | Header `X-Client-Message-Id` thiếu, nhiều header hoặc sai định dạng/ngày giờ (kiểm trước tất cả, `details` rỗng, không chạy nghiệp vụ; Phase 3 của ticket 0030) |
| 400 | `PASSWORD_MISMATCH` | Các trường hợp lệ nhưng `password` ≠ `confirmPassword` (chỉ xét sau validate cấu trúc) |
| 401 | `UNAUTHORIZED` | Method khác `POST` tới đường dẫn này (khi header `X-Client-Message-Id` hợp lệ; thiếu/sai thì `400` trước) |
| 409 | `USERNAME_ALREADY_EXISTS` | Username đã dùng (không phân biệt hoa/thường, kể cả đã xóa mềm) |
| 409 | `EMAIL_ALREADY_EXISTS` | Email đã dùng (cùng quy tắc) |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type` không phải JSON |
| 500 | `INTERNAL_SERVER_ERROR` | Lỗi hệ thống, gồm role `CUSTOMER` thiếu/đã xóa mềm/không `is_assignable` (log lỗi cấu hình, không lộ chi tiết) |

**JSON chặt (mọi endpoint, ADR 0015 điểm 4, Phase 2):** mỗi trường hợp sau trả `400 VALIDATION_ERROR` dạng bao, không tạo user: trường lạ; số/boolean/mảng/đối tượng ở trường chuỗi (không ép kiểu); khóa JSON trùng; dữ liệu thừa sau JSON (khoảng trắng sau JSON vẫn hợp lệ). `fullName` chứa NUL trước đây gây 500, nay là `400` với `details.fullName`. **Phase 3 (dữ liệu không đổi thầm lặng):** JSON thô chứa surrogate lẻ (`"\ud800"`) được Jackson 2.21 giải mã nguyên vẹn thành `0xD800` (đã đo; byte UTF-8 thô `ED A0 80` bị parser từ chối sẵn), còn `?` chỉ xuất hiện khi mã hóa UTF-8 để ghi DB/băm; vì vậy chặn ở validator: `fullName` → `details.fullName`, `password` → `details.password` (`PASSWORD_INVALID`), 400 `VALIDATION_ERROR`, không tạo user, không băm. `confirmPassword` không có ràng buộc riêng: nếu `password` hợp lệ mà `confirmPassword` chứa surrogate lẻ thì `PASSWORD_MISMATCH` (so sánh nguyên văn); nếu cả hai giống nhau và có surrogate lẻ thì lỗi nằm ở `password` (lỗi cấu trúc đi trước). Chỉ thay đổi **văn bản** thông điệp của `PASSWORD_INVALID` và `FULL_NAME_INVALID` (mã và HTTP status giữ nguyên, không BREAKING). **Bảo mật đường dẫn:** chỉ đúng `POST /api/v1/auth/register` được mở; `POST /api/v1/auth/login`, `/auth/anything`, `/auth/register2`, `/auth/register/x` và `/auth/register/` (có dấu `/` cuối) đều `401`. Không còn người dùng mặc định sinh sẵn của Spring (loại `UserDetailsServiceAutoConfiguration`).

Thứ tự phát hiện: validate cấu trúc → `PASSWORD_MISMATCH` → username trùng → email trùng. Cả hai trùng → `USERNAME_ALREADY_EXISTS`. Unique index DB là lớp bảo vệ cuối khi có request đồng thời: `DataIntegrityViolationException` được dịch theo **tên chỉ mục** (`ux_users_username_lower` → `USERNAME_ALREADY_EXISTS`, `ux_users_email_lower` → `EMAIL_ALREADY_EXISTS`); tên khác → 500.

Các mã `FIELD_REQUIRED`, `USERNAME_INVALID`, `USERNAME_RESERVED`, `EMAIL_INVALID`, `PASSWORD_TOO_SHORT`, `PASSWORD_TOO_LONG`, `FULL_NAME_INVALID`, `PASSWORD_INVALID`, `PHONE_INVALID` là **mã thông điệp theo trường** (giá trị trong `error.details`), không bao giờ là `error.code`.

## Sequence
```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant S as SecurityConfig (permitAll POST)
    participant K as AuthController
    participant V as Bean Validation
    participant A as AuthRegistrationService
    participant DB as PostgreSQL
    participant W as RegistrationWriter (@Transactional)
    C->>S: POST /api/v1/auth/register
    S->>K: cho qua (không xác thực)
    K->>V: @Valid RegisterRequest (đã cắt khoảng trắng)
    V-->>C: 400 VALIDATION_ERROR (nếu sai)
    K->>A: register(request, ClientContext)
    A-->>C: 400 PASSWORD_MISMATCH (nếu lệch)
    A->>DB: existsUsernameIncludingDeleted / existsEmailIncludingDeleted (native, lower())
    A-->>C: 409 USERNAME/EMAIL_ALREADY_EXISTS (nếu trùng)
    A->>DB: tìm role CUSTOMER (chưa xóa, is_assignable)
    A-->>C: 500 INTERNAL_SERVER_ERROR + log.error (nếu thiếu)
    A->>A: BCrypt.encode(password) NGOÀI transaction
    A->>W: register(request, hash, role, client)
    rect rgb(235,245,255)
    W->>DB: saveAndFlush(User ACTIVE, passwordChangedAt)
    W-->>A: ApiException 409 theo tên chỉ mục (nếu vi phạm unique)
    W->>DB: save(UserRole CUSTOMER, assigned_by null)
    W->>DB: save(SecurityEvent USER_REGISTERED SUCCESS, metadata {"role":"CUSTOMER","clientMessageId":"…" (luôn có)})
    end
    W-->>A: User
    A-->>K: RegisterResponse (MapStruct)
    K-->>C: 201 ApiResponse
```

## Data model
Không đổi schema (dùng `V2`–`V4`). Ghi ba bản ghi trong một transaction:
- `identity.users`: `status=ACTIVE`, `failed_login_attempts=0`, `locked_until` rỗng, `password_changed_at` = lúc tạo (Clock), `password_hash` BCrypt (`$2…`, 60 ký tự, strength cấu hình `app.security.bcrypt-strength`), giữ hoa/thường username/email.
- `identity.user_roles`: `(user_id, role CUSTOMER, assigned_by NULL)`.
- `identity.user_security_events`: `event_type=USER_REGISTERED`, `result=SUCCESS`, `user_id`=id mới, `actor_user_id` rỗng, `ip_address` = `request.getRemoteAddr()` (chưa tin `X-Forwarded-For`), `user_agent` cắt ≤ 500, `metadata={"role":"CUSTOMER","clientMessageId":"<mã hiệu lực>"}`: `clientMessageId` luôn có (ticket 0030 Phase 2): giá trị client nếu hợp lệ, ngược lại `srv-<requestId>` do server sinh (không bao giờ có `requestId` riêng; giá trị sai không được ghi) (không email/username/SĐT/mật khẩu). Đăng ký thất bại **không** audit.

## Third-party integration
Không có.

## Use case → operation → test
| UC | Operation | Test chính |
|---|---|---|
| UC-1 | 201 + 3 bản ghi | `RegisterApiIntegrationTest` (`successReturnsEnvelopeWithoutSecrets`, `successPersistsUserRoleAndEvent`, `longUserAgentIsTruncatedTo500`, `trimsButKeepsCase`, `boundaryValuesAreAccepted`, `unicodePasswordMatchesAfterRegistration`, `phoneIsNotUnique`), `RegistrationWriterTest` |
| UC-2 | username 400/409 | `UsernameValidatorTest`, `invalidFieldIsRejected`, `duplicatesAreRejectedCaseInsensitively`, `softDeletedAccountsStillBlock`, `UserDuplicateCheckRepositoryTest` |
| UC-3 | email 400/409 | `EmailValidatorTest`, `invalidFieldIsRejected`, `duplicatesAreRejectedCaseInsensitively`, `softDeletedAccountsStillBlock` |
| UC-4 | mật khẩu | `PasswordValidatorTest` (gồm `rejectsNul`), `passwordWithNulIsRejected`, `PasswordValidatorTest.rejectsLoneSurrogates`, `loneSurrogateInPasswordIsRejected`/`loneSurrogateInConfirmPasswordIsAMismatch`/`loneSurrogateIsRejectedOverRealHttp`/`validSurrogatePairsAreStoredExactly` (TC-61), `passwordMatchIsCaseSensitive` (TC-58), `PasswordEncoderTest.javaBcryptDoesNotTruncateAtNul`, `passwordRulesAreEnforced`, `mismatchedPasswordIsReportedAfterStructureIsValid`, `structuralErrorBeatsMismatch`, `AuthRegistrationServiceTest` |
| UC-5 | fullName/phone | `PhoneValidatorTest`, `FullNameValidatorTest`, `RegisterRequestTest`, `invalidFieldIsRejected`, `fullNameWithControlCharactersIsRejected` (TC-53), `fullNameIsCountedInCodePoints` (TC-54), `FullNameValidatorTest` (Unicode blank, tách dòng, tàng hình, ZWJ/ZWNJ, surrogate lẻ), `RegisterRequestTest.trimsUnicodeSpacesOnlyForFullName`/`unicodeBlankFullNameIsRequired`, `loneSurrogateInFullNameIsRejected` (TC-61), `unicodeBlankFullNameIsRejected`/`unicodeSpacesAroundNameAreTrimmed` (TC-62), `invisibleFormatCharactersInFullNameAreRejected`/`joinersAndLettersInFullNameAreAccepted` (TC-63) |
| UC-6 | hợp đồng body | `scalarCoercionIsDisabled` (TC-55), `duplicateKeysAndTrailingTokensAreRejected` (TC-56), `unknownFieldsAreRejected`, `malformedRequestsUseEnvelope`, `anyAcceptHeaderStillYieldsJsonEnvelope` |
| UC-7 | trùng cả hai | `AuthRegistrationServiceTest.bothDuplicatedReportsUsernameFirst`, `duplicatesAreRejectedCaseInsensitively` |
| UC-8 | bảo mật | `onlyRegisterUnderAuthIsOpen` (TC-57), `forwardedHeadersAreIgnoredForTheEventIp` (TC-59), `ApplicationIntegrationTest.noDefaultUserDetailsServiceExists`/`basicAuthIsNotAccepted` (TC-60), `malformedRequestsUseEnvelope` (GET → 401), `onlyCustomerRoleIsEverAssigned`, `SecurityEnvelopeTest`, `ApplicationIntegrationTest` |
| UC-9 | transaction/đồng thời/role | `misconfiguredCustomerRoleIsA500WithoutUser`, `roleAssignmentFailureRollsEverythingBack`, `eventFailureRollsEverythingBack`, `parallelSameUsernameCreatesExactlyOne`, `parallelSameEmailDifferentCaseCreatesExactlyOne`, `twentyDistinctParallelRegistrationsAllSucceed`, `RegistrationWriterTest` |
| UC-10 | không phá cũ | `sh ./mvnw -B clean verify`, `ModuleBoundaryTest`, `UserHardDeleteRuleTest` |

## Assumptions & open questions
- **TC-41 (GET → 405):** vì chỉ mở đúng `POST`, `GET /api/v1/auth/register` nhận `401 UNAUTHORIZED` (không phải 405), đúng theo ticket "mở đúng POST".
- Cắt khoảng trắng thực hiện ở constructor `RegisterRequest` (trước validate) — validator luôn thấy giá trị đã cắt; mật khẩu không bao giờ bị cắt.
- Validator coi `null`/rỗng là hợp lệ (để `@NotBlank` báo `FIELD_REQUIRED` duy nhất một thông điệp); riêng mật khẩu chỉ `null` hợp lệ.
- **Phase 3, quyết định:** (1) Surrogate lẻ chỉ chặn ở `@ValidFullName`/`@ValidPassword` (Jackson không thay thế nên phát hiện được; không đổi cấu hình parser). Trường username/email/phone vốn chỉ nhận ASCII/chữ số nên đã từ chối surrogate. Endpoint JSON mới có trường chuỗi tự do sau này phải tự kiểm (đề nghị một bộ giải mã `String` toàn cục khi có endpoint thứ hai; chưa làm vì ngoài phạm vi). (2) Cắt Unicode chỉ áp cho `fullName`; U+2028/U+2029 là `isSpaceChar` nên bị cắt khi ở hai đầu (`"A\u2028"` thành `"A"`, 201) và bị từ chối khi ở giữa. (3) ZWJ/ZWNJ nhận khi nối hai ký tự nhìn thấy (đánh đổi có chủ đích: cho emoji ghép và tên Ba Tư; chuỗi `"A\u200dB"` vẫn nhận dù ZWJ không hiển thị). Thẻ emoji (U+E0020..E007F, cờ vùng như Anh/Scotland) là `FORMAT` nên bị chặn. (4) Chưa chặn các ký tự trông trống nhưng không phải khoảng trắng/định dạng (U+3164 Hangul filler, U+2800 Braille trống, U+115F/1160).
- Mật khẩu chứa NUL bị từ chối (`PASSWORD_INVALID`): BCrypt của Spring không cắt tại NUL (đã đo) nhưng triển khai C/PHP có; ký tự điều khiển khác trong mật khẩu vẫn được phép. `FULL_NAME_TOO_LONG` đã bỏ, gộp vào `FULL_NAME_INVALID`.
- IP là `getRemoteAddr()` (`X-Forwarded-For`, `X-Real-IP`, `Forwarded` bị bỏ qua); sau reverse proxy sẽ là IP của proxy cho tới khi có cấu hình proxy tin cậy.
- Chưa có giới hạn tần suất, xác thực email, CAPTCHA; thông báo "đã dùng" cho phép dò tài khoản tồn tại (ADR 0015 điểm 19).
- Email: local part không giới hạn 64 ký tự (chỉ tổng ≤ 255); không nhận email Unicode (IDN).
