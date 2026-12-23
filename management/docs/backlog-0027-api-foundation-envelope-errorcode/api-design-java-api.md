# API design — API foundation: dạng bao, ErrorCode, `/api/v1` (java-api)

**Ticket:** [backlog/0027-api-foundation-envelope-errorcode.md](../../backlog/0027-api-foundation-envelope-errorcode.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-23
**Compatibility:** **BREAKING so với skeleton** (đã được ADR 0015 chấp thuận): body lỗi phẳng `{code,message,details}` thành dạng bao; tiền tố `/api` thành `/api/v1`; `VALIDATION_FAILED` thành `VALIDATION_ERROR`, `INTERNAL_ERROR` thành `INTERNAL_SERVER_ERROR`. Chưa có endpoint nghiệp vụ nào ngoài skeleton nên không consumer nào bị ảnh hưởng (frontend vẫn dùng mock).

## Overview
**Không có endpoint nghiệp vụ trong ticket này.** Tài liệu này là hợp đồng của hạ tầng mà mọi endpoint về sau bắt buộc dùng: tiền tố `/api/v1`, dạng bao `ApiResponse`, danh mục `ErrorCode`, quy tắc JSON/thời gian, và mã trả về của lớp bảo mật. Phục vụ UC-1..UC-10 trong [use-case.md](use-case.md). Hợp đồng đăng ký (`POST /api/v1/auth/register`) thuộc ticket 0028 và dùng đúng hạ tầng này.

## Endpoints / operations
Không có. Đường dẫn quan sát được trong ticket này:

| Đường dẫn | Hành vi |
|---|---|
| `GET /actuator/health` | Mở, `200 {"status":"UP"}`, **không bao** (dạng của Actuator). |
| Mọi đường dẫn khác (kể cả `/api/v1/...` và `/api/...`) | Chưa có endpoint; `SecurityConfig` vẫn `denyAll`: chưa đăng nhập `401 UNAUTHORIZED`, đã đăng nhập `403 FORBIDDEN`, đúng dạng bao. |

### Quy ước áp dụng cho mọi endpoint về sau
- **Tiền tố:** `ApiPrefixConfig.API_PREFIX = "/api/v1"`, thêm cho mọi `@RestController`; controller khai báo đường dẫn không tiền tố. CORS áp cho `/api/**`.
- **Controller** trả `ResponseEntity<ApiResponse<T>>`, dựng bằng bean `ApiResponseFactory.success(data)` (timestamp lấy từ `Clock`). Lỗi nghiệp vụ: `throw new ApiException(ErrorCode.X[, details])`.
- **JSON chặt:** `spring.jackson.deserialization.fail-on-unknown-properties=true`; trường lạ bị từ chối 400 `VALIDATION_ERROR` và handler không chạy. `write-dates-as-timestamps=false`.
- **Thời gian:** mọi `Instant` (trong `data` lẫn `timestamp`) do một serializer Jackson chung (`common/api/InstantMillisSerializer`) ghi ra ISO-8601 UTC có `Z`, cắt về mili-giây, tối đa 3 chữ số thập phân (`2026-12-23T03:04:05.678Z`; giá trị tròn giây không có phần thập phân). Không cắt trong từng entity/DTO (Phase 2, F2).
- **Content negotiation:** API chỉ trả JSON. `common/config/ContentNegotiationConfig` đặt `ignoreAcceptHeader(true)` và `defaultContentType(application/json)`; header `Accept` của client (`application/xml`, `text/plain`, `text/html`, `*/*`, `garbage`, vắng mặt) không đổi status hay dạng bao, mọi phản hồi (kể cả 401/403 từ Spring Security và lỗi framework) có `Content-Type: application/json`, không có 406 (Phase 2, F1).

### Dạng bao thành công
```json
{ "success": true, "data": { "...": "..." }, "timestamp": "2026-12-23T03:04:05.678Z" }
```
Chỉ có ba khóa `success`, `data`, `timestamp` (`@JsonInclude(NON_NULL)`: không có khóa `error`).

### Dạng bao lỗi
```json
{
  "success": false,
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Dữ liệu không hợp lệ",
    "details": { "password": "Dữ liệu không hợp lệ" }
  },
  "timestamp": "2026-12-23T03:04:05.678Z"
}
```
Chỉ có `success`, `error`, `timestamp` (không có `data`). `details` luôn là object, rỗng mặc định; với lỗi validation là `tên trường → thông điệp tiếng Việt`. Thông điệp **không chứa giá trị người dùng đã nhập**. Content-Type `application/json` (UTF-8).

## Sequence diagram

```mermaid
sequenceDiagram
  actor C as Client
  participant SEC as Spring Security
  participant MVC as Controller (không tiền tố, /api/v1 do ApiPrefixConfig)
  participant SVC as Service
  participant H as GlobalExceptionHandler
  participant F as ApiResponseFactory(Clock)
  C->>SEC: GET/POST /api/v1/...
  alt chưa đăng nhập (denyAll)
    SEC->>F: failure(UNAUTHORIZED)
    SEC-->>C: 401 {success:false, error{UNAUTHORIZED}, timestamp}
  else đã đăng nhập nhưng bị từ chối
    SEC-->>C: 403 {success:false, error{FORBIDDEN}, timestamp}
  else được qua
    SEC->>MVC: request
    MVC->>SVC: gọi nghiệp vụ
    alt thành công
      SVC-->>MVC: dữ liệu
      MVC->>F: success(data)
      MVC-->>C: 200/201 {success:true, data, timestamp}
    else ApiException(ErrorCode)
      SVC-->>H: ApiException
      H->>F: failure(code, details)
      H-->>C: status theo ErrorCode, body lỗi
    else lỗi validation / JSON sai / trường lạ / sai method / sai media type / 404
      MVC-->>H: exception của Spring
      H-->>C: 400 VALIDATION_ERROR / 405 / 415 / 404
    else ngoại lệ bất ngờ
      SVC-->>H: RuntimeException
      H->>H: log.error kèm exception
      H-->>C: 500 INTERNAL_SERVER_ERROR (không lộ nội bộ)
    end
  end
```

## Data model
Migration `V4__identity_user_unique_never_reused.sql` (không sửa `V1`-`V3`):

```mermaid
erDiagram
  users {
    uuid id PK
    varchar50 username "đổi từ varchar(100)"
    varchar255 email
    timestamptz deleted_at "xóa mềm; vẫn giữ username/email"
  }
```
- `ux_users_username_lower` = `UNIQUE (lower(username))` và `ux_users_email_lower` = `UNIQUE (lower(email))`, **không điều kiện** (trước đó `WHERE deleted_at IS NULL`); drop và tạo lại cùng tên.
- `username` `varchar(50)`. Bảng rỗng nên an toàn; có dữ liệu thì chạy các câu SELECT kiểm trùng trong comment của file migration.
- Không đổi: các unique có điều kiện của `roles.code`, `permissions.code`, `user_roles`, `role_permissions`.
- `SecurityEventType.REGISTERED` thành `USER_REGISTERED` (22 giá trị; DB không check `event_type`).
- Chi tiết: [`02-identity-data-model.md`](../../../backend/documents/architecture/02-identity-data-model.md).

## Error model

### Danh mục `ErrorCode` (hợp đồng, mã chuỗi không đổi)
| Mã (`error.code`) | HTTP | Thông điệp tiếng Việt (`error.message`) | Nguồn |
|---|---|---|---|
| `VALIDATION_ERROR` | 400 | Dữ liệu không hợp lệ | Bean Validation; JSON sai cú pháp; trường lạ; 4xx khác của framework chưa có mã riêng (giữ nguyên status) |
| `PASSWORD_MISMATCH` | 400 | Mật khẩu xác nhận không khớp | Service (lát đăng ký) |
| `USERNAME_ALREADY_EXISTS` | 409 | Tên đăng nhập đã được sử dụng | Service (lát đăng ký) |
| `EMAIL_ALREADY_EXISTS` | 409 | Email đã được sử dụng | Service (lát đăng ký) |
| `INTERNAL_SERVER_ERROR` | 500 | Đã xảy ra lỗi hệ thống, vui lòng thử lại sau | Ngoại lệ bất ngờ (ghi log); 5xx của framework |
| `UNAUTHORIZED` | 401 | Bạn cần đăng nhập để thực hiện thao tác này | Filter chain; `AccessDeniedException` khi chưa đăng nhập |
| `FORBIDDEN` | 403 | Bạn không có quyền thực hiện thao tác này | Filter chain; `@PreAuthorize` khi đã đăng nhập |
| `NOT_FOUND` | 404 | Không tìm thấy tài nguyên yêu cầu | Không có handler/tài nguyên |
| `METHOD_NOT_ALLOWED` | 405 | Phương thức HTTP không được hỗ trợ cho đường dẫn này | Sai method (kèm header `Allow`) |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Định dạng nội dung không được hỗ trợ | Sai `Content-Type` |
| `CLIENT_MESSAGE_ID_INVALID` | 400 | Header X-Client-Message-Id là bắt buộc và phải có dạng <tiền tố>-<yyyyMMddHHmmssSSS theo UTC>, ví dụ anonymous-20261223071904105 | `CorrelationFilter` khi header thiếu/nhiều/sai với `/api/**` (thêm bởi ticket 0030 Phase 3; ghi thẳng trước chuỗi bảo mật, không qua `GlobalExceptionHandler`) |

Đổi tên so với skeleton: `VALIDATION_FAILED` thành `VALIDATION_ERROR`, `INTERNAL_ERROR` thành `INTERNAL_SERVER_ERROR`. Thêm mã mới = thêm giá trị vào enum `ErrorCode` (`common/error`).

### Quy tắc `details` của validation
`message` của constraint là tên một `ErrorCode` (ví dụ `@Size(min = 8, message = "VALIDATION_ERROR")`); handler đổi sang thông điệp thật; không map được thì dùng thông điệp chung của `VALIDATION_ERROR`. Lỗi mức đối tượng (class-level) khóa theo tên đối tượng.

## Third-party integrations
N/A.

## Traceability — use case → operation → test
Số test sau `clean verify`: **153** (119 trước ticket + 34 mới/đổi), 0 lỗi.

| TC / Use case | Operation / hành vi | Test (`file:line`, dưới `backend/src/test/java/com/shopsphere/`) |
|---|---|---|
| TC-01 / UC-1 | Flyway áp V1-V4; checksum V1-V3 không đổi | `identity/IdentitySchemaTest.java:107`, `:299` |
| TC-02 / UC-1 | Hai index users không `WHERE`; partial khác giữ nguyên | `identity/IdentitySchemaTest.java:265` |
| TC-03 / UC-1 | Không tái dùng username/email sau xóa mềm | `identity/IdentitySchemaTest.java:252`, `identity/repository/IdentityRepositoryTest.java` (`findsOnlyActiveUsersIgnoringCase`) |
| TC-04 / UC-1 | `username varchar(50)`, `email varchar(255)` | `identity/IdentitySchemaTest.java:284` |
| TC-05 / UC-2 | 10 mã, status, mã = tên, tiếng Việt, tên cũ biến mất | `common/error/ErrorCodeTest.java:24`, `:44`, `:53`, `:60`, `:68` |
| TC-06, TC-15 / UC-3, UC-6 | Bao thành công, ISO UTC `Z` | `common/api/ApiEnvelopeTest.java:124` |
| TC-07 / UC-3 | `ApiException` thành bao lỗi, `details` | `common/api/ApiEnvelopeTest.java:137`, `:153`; `common/error/GlobalExceptionHandlerTest.java` |
| TC-08 / UC-3 | Validation 400, không phản chiếu giá trị | `common/api/ApiEnvelopeTest.java:162` |
| TC-09 / UC-3 | JSON sai; trường lạ bị từ chối | `common/api/ApiEnvelopeTest.java:177`, `:189`, `:201` |
| TC-10 / UC-3 | 405, 415, 404 | `common/api/ApiEnvelopeTest.java:210`, `:219`, `:227` |
| TC-11 / UC-3 | 500 không lộ nội bộ, log error | `common/api/ApiEnvelopeTest.java:244` |
| TC-12 / UC-4 | 401 dạng bao | `common/security/SecurityEnvelopeTest.java:48`, `:64`; `ApplicationIntegrationTest.java:52`; curl thật (mục Verification) |
| TC-13 / UC-4 | 403 dạng bao | `common/security/SecurityEnvelopeTest.java:75`; `common/api/ApiEnvelopeTest.java:258`, `:267` |
| TC-14 / UC-5 | `/api/v1` có endpoint, `/api/...` 404; health không bao | `common/api/ApiEnvelopeTest.java:236`; `ApplicationIntegrationTest.java:45`, `:65` |
| TC-16, TC-17 / UC-7 | BCrypt | `common/security/PasswordEncoderTest.java:34`, `:47`, `:57`, `:66` |
| TC-18 / UC-8 | MapStruct sinh bean Spring | `common/mapping/MapStructSetupTest.java:32` |
| TC-23 / UC-12 | Mọi `Accept` x 200/400/401/403/404/405/409/415/500 qua Tomcat nhúng thật | `common/api/AcceptHeaderRealHttpTest.java` (`acceptHeaderNeverChangesStatusOrEnvelope`, 70 ca) |
| TC-24 / UC-12 | `Instant` nano giây cắt về mili giây ở `data` và `timestamp` | `common/api/InstantSerializationTest.java`; `AcceptHeaderRealHttpTest.instantsAreTruncatedToMillisInDataAndTimestamp` |
| TC-19 / UC-8 | `mapper` là nội bộ module | `ModuleBoundaryTest.java` (thêm `mapper`); chứng minh đỏ/xanh bằng lớp tạm, xem báo cáo |
| TC-20 / UC-9 | `USER_REGISTERED`, 22 giá trị | `identity/IdentityEnumTest.java:148`, `:159` |
| TC-21 / UC-10 | ArchUnit cấm hard-delete user | `architecture/UserHardDeleteRuleTest.java:47` (mã thật xanh), `:54` (lớp mẫu vi phạm đỏ) |
| TC-22 | Build xanh, tài liệu khớp V1-V4 | `sh ./mvnw -B clean verify`; tài liệu `02-identity-data-model.md`, `01-overview.md` |

## Compatibility & migration
- Frontend khi nối backend thật phải đọc dạng bao và tiền tố `/api/v1` (mock hiện tại chưa đổi).
- Lát sau không được tự định nghĩa body lỗi riêng; mọi lỗi qua `ApiException(ErrorCode)`.
- DB dev chạy `V1`-`V3` chỉ cần chạy tiếp `V4`. Rollback: `V4` không tự đảo ngược; muốn quay lại phải viết migration `V5` đưa index về có điều kiện và `username` về `varchar(100)`.

## Assumptions & open questions
- Assumption: `ErrorCode` chỉ có 10 mã tối thiểu khi ticket này đóng (nay còn thêm `CLIENT_MESSAGE_ID_INVALID` của ticket 0030 và các mã của 0028); mã mới (ví dụ validator mật khẩu) thêm theo từng lát.
- Assumption: `ApiResponse.success`/`failure` tĩnh nhận `Instant`; controller dùng bean `ApiResponseFactory` (inject `Clock`) thay vì gọi tĩnh không đối số, để đồng hồ thay được trong test.
- Open: request `POST` JSON sai tới đường dẫn dưới `/api/v1` hiện trả **401** (bảo mật chạy trước khi đọc body vì `denyAll`), không phải 400; 400 chỉ quan sát được khi đường dẫn đã được mở (ticket 0028).
- Open: ArchUnit không bắt `@Modifying @Query("delete ...")` tự viết hay gọi qua kiểu cha (`CrudRepository<User,...>`).

## Verification
- `sh ./mvnw -B clean verify`: `Tests run: 153, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`.
- Ứng dụng profile dev trên Postgres 16 thật: Flyway áp 4 migration (v4), Hibernate `validate` qua, `GET /actuator/health` `{"status":"UP"}`; `GET /api/v1/anything` `401 {"success":false,"error":{"code":"UNAUTHORIZED","message":"Bạn cần đăng nhập để thực hiện thao tác này","details":{}},"timestamp":"2026-12-23T02:54:17.808Z"}`, `Content-Type: application/json;charset=UTF-8`.
- `psql`: hai index `ux_users_*_lower` không `WHERE`, `username` `character varying(50)`; chèn trùng sau xóa mềm bị từ chối bằng đúng tên index.
