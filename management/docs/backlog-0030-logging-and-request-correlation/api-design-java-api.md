# API design — Log4j2 và mã tương quan request (java-api)

**Ticket:** [backlog/0030-logging-and-request-correlation.md](../../backlog/0030-logging-and-request-correlation.md) · **Use cases:** [use-case.md](use-case.md) · **Test cases:** [test-cases.md](test-cases.md) · **Tier:** Full · **Date:** 2026-12-23
**Compatibility:** `BREAKING` cho client (Phase 3, Owner quyết 2026-12-23): `X-Client-Message-Id` **bắt buộc** với mọi request `/api/**` (trừ `OPTIONS`); thiếu hoặc sai → `400` `CLIENT_MESSAGE_ID_INVALID` (mã lỗi mới). Không có endpoint mới và không đổi body của phản hồi thành công; thay hẳn cơ chế `srv-<requestId>` của Phase 2. Quyết định: [ADR 0018](../../decisions/0018-logging-log4j2-and-request-correlation.md).

## Overview
Hợp đồng chung của mọi API về mã tương quan, do `CorrelationFilter` (`com.shopsphere.common.logging`) cung cấp, phục vụ UC-1..UC-13. **Phase 3:** `clientMessageId` **do client sinh và bắt buộc** với `/api/**`, định dạng `<username|anonymous>-<yyyyMMddHHmmssSSS UTC>`; server **không bao giờ sinh thay** (bỏ hẳn `srv-<requestId>`, `SERVER_ID_PREFIX`). Nhờ đó mọi dòng log trong một request mang mã client (hoặc mã tạm `invalid-<requestId>` ở request bị từ chối) và người vận hành tìm log theo người dùng/thời điểm trong ELK. Frontend phải sinh mã cho mỗi lần gọi khi nối backend thật.

## Operations: hai header chung

### Header vào `X-Client-Message-Id` (BẮT BUỘC với `/api/**`, trừ `OPTIONS`)
- **Định dạng:** đúng **một** header, `<tiền tố>-<yyyyMMddHHmmssSSS>`: regex `[A-Za-z0-9_.]{1,50}-[0-9]{17}` khớp toàn chuỗi **và** 17 chữ số là ngày giờ UTC hợp lệ theo lịch. `<tiền tố>` là `username` đang đăng nhập (chỉ `A-Za-z0-9_.`, không chứa `-` nên dấu `-` cuối cùng tách tiền tố khỏi thời gian không nhập nhằng) hoặc `anonymous` khi chưa đăng nhập (đăng ký, đăng nhập; **không** dùng chữ người dùng đang gõ trong ô username vì chưa được kiểm hợp lệ). Ví dụ: `customer01-20261223071904105`, `anonymous-20261223071904105`.
- **Kiểm ngày giờ:** `DateTimeFormatter.ofPattern("uuuuMMddHHmmssSSS")` với `ResolverStyle.STRICT` rồi `LocalDateTime.parse` trên 17 chữ số cuối. **Đã đo trên Java 21** (`java P.java`): mẫu phân tích đúng liền các trường (không lệch như lỗi JDK 8) và loại tháng 13, tháng 00, ngày 32, ngày 00, 30/2, 29/2 năm không nhuận, 31/4, giờ 24 và 25, phút 60, giây 60; nhận 29/2 năm nhuận. **Biên năm:** nhận `0000` đến `9999` (`uuuu` là năm tiên đề ISO nên `0000` hợp lệ, tương ứng 1 TCN); **không** kiểm độ lệch so với đồng hồ server (TC-41: tương lai xa/quá khứ xa vẫn hợp lệ nếu đúng lịch).
- **Thiếu / nhiều header / sai → `400` `CLIENT_MESSAGE_ID_INVALID`** (xem Error model), **không** chạy chuỗi lọc còn lại (không Spring Security, không MVC, không nghiệp vụ). Phản hồi có `X-Request-Id`, **không** có `X-Client-Message-Id`; giá trị sai không bao giờ vào body, header hay log. Kiểm này đứng **trước** 401/403 (bộ lọc `HIGHEST_PRECEDENCE`): request thiếu mã tới endpoint cần đăng nhập nhận `400`, không phải `401`. Áp dụng cho mọi đường dẫn dưới `/api` kể cả không tồn tại (`/api/v3/x`, `/api/v1/nope`) và mọi `Accept`.
- **Đường dẫn dùng để quyết định:** `servletPath + pathInfo` (container đã chuẩn hóa `..`, `./`, `;`), chỉ khi rỗng (request dựng tay) mới dùng `requestURI`; nhờ vậy `/actuator/../api/v1/x` hay `/./api/v1/x` không vượt được yêu cầu (đã thử `curl --path-as-is`: cả hai `400`).
- **Không bắt buộc:** `/actuator/**` và `OPTIONS` (preflight CORS). Nếu có đúng một mã hợp lệ thì dùng (MDC, header phản hồi); nếu không có hoặc sai thì **bỏ qua im lặng**: MDC không có `clientMessageId`, không echo, không cảnh báo (mẫu log hiện `system`, dòng log của request đó có `requestId` và `[system]`).
- Ghi nhận: dòng header malformed ở mức giao thức (dòng không có dấu `:`) bị **Tomcat** từ chối `400` bằng trang HTML của container (không có header tương quan) trước khi tới bộ lọc; header có xuống dòng gập (obs-fold) hoặc hai header tách bằng CRLF tới bộ lọc dưới dạng giá trị/đầu mục thường và bị từ chối theo luật trên.

### Header ra `X-Request-Id` (luôn có) và `X-Client-Message-Id` (khi mã hợp lệ)
- `X-Request-Id`: UUID do server sinh cho mỗi request, **kể cả phản hồi 400 do mã sai**. Header `X-Request-Id` do client gửi bị **bỏ qua**.
- `X-Client-Message-Id`: echo đúng giá trị client gửi khi hợp lệ. **Không có** ở phản hồi `400` do mã sai, và không có khi request không bắt buộc mà không gửi mã. `requestId` duy nhất cho **từng lần gọi**; cùng một `clientMessageId` có thể ứng với nhiều `requestId` (tự thử lại).
- Hai header được đặt **trước** khi chạy chuỗi lọc nên có ở mọi phản hồi của request hợp lệ: 2xx, 400, **401/403 của Spring Security**, 404, 405, 409, 415, 500, kể cả khi `Accept` lạ. Body không đổi và không chứa mã tương quan.

### Cách client sinh mã (ví dụ)
```javascript
// Trình duyệt / Node: `${username ?? 'anonymous'}-${yyyyMMddHHmmssSSS theo UTC}`
// toISOString() luôn là UTC: 2026-12-23T07:19:04.105Z -> bỏ ký tự không phải chữ số -> 20261223071904105
const clientMessageId = (username) =>
  `${username ?? 'anonymous'}-${new Date().toISOString().replace(/\D/g, '').slice(0, 17)}`;
fetch('/api/v1/auth/register', { method: 'POST',
  headers: { 'Content-Type': 'application/json', 'X-Client-Message-Id': clientMessageId() }, body });
```
```shell
# GNU date (Linux, Docker): %3N = mili giây
ID="anonymous-$(date -u +%Y%m%d%H%M%S%3N)"
# macOS date không có %N: lấy mili giây từ python3
ID="anonymous-$(python3 -c 'from datetime import datetime,timezone as z;d=datetime.now(z.utc);print(d.strftime("%Y%m%d%H%M%S")+"%03d"%(d.microsecond//1000))')"
curl -i -X POST http://127.0.0.1:8081/api/v1/auth/register -H 'Content-Type: application/json' \
  -H "X-Client-Message-Id: $ID" -d '{"username":"customer01", ...}'
```

### Cách đưa lỗi 400 từ bộ lọc (quyết định của java-api)
Bộ lọc chạy **trước** `DispatcherServlet` nên `@RestControllerAdvice` không với tới. Hai cách cân nhắc: (a) `HandlerExceptionResolver` để dùng chung `GlobalExceptionHandler`; (b) ghi trực tiếp bằng `ObjectMapper` + `ApiResponseFactory`. **Chọn (b)**, cùng cách `SecurityConfig` ghi 401/403: không phụ thuộc thương lượng nội dung nên `Accept: application/xml` hay `garbage` không bao giờ làm lỗi này thành 406; `GlobalExceptionHandler` sẽ ghi thêm một cảnh báo `Lỗi nghiệp vụ` làm request bị từ chối có hai cảnh báo (yêu cầu đúng một); bộ lọc vẫn kiểm soát đầy đủ header, `Content-Type` (`application/json;charset=UTF-8`), `timestamp` (lấy từ `Clock` qua `ApiResponseFactory`) và không echo giá trị. Đổi lại có một nơi thứ hai (cạnh `SecurityConfig`) ghi envelope bằng tay; dùng chung `ErrorCode` và `ApiResponseFactory` nên không lệch dạng bao. Hệ quả đã ghi nhận: phản hồi 400 này không có header bảo mật của Spring Security vì chuỗi lọc không chạy. Header CORS thì được bộ lọc tự thêm (Phase 4, mục CORS bên dưới).

### CORS (`SecurityConfig`, `/api/**`)
- `Access-Control-Allow-Headers` thêm `X-Client-Message-Id` (cùng `Authorization`, `Content-Type`); preflight không cần mã.
- `Access-Control-Expose-Headers: X-Request-Id, X-Client-Message-Id` để trình duyệt đọc được (trên phản hồi đi qua chuỗi bảo mật).
- Origin lạ vẫn bị từ chối (`403 Invalid CORS request`).
- **Phản hồi `400 CLIENT_MESSAGE_ID_INVALID` do bộ lọc ghi (Phase 4, TC-43/TC-44).** Bộ lọc chạy trước `CorsFilter` nên tự áp CORS cho nhánh từ chối, dùng **chính** bean `CorsConfigurationSource` của `SecurityConfig` (bộ lọc nhận bean qua constructor; không nhân đôi danh sách origin, không đổi cấu hình, không đổi preflight):

| `Origin` của request | Phản hồi 400 |
|---|---|
| Được phép (ví dụ `http://localhost:3000`) | thêm `Access-Control-Allow-Origin: <origin>`, `Vary: Origin`, `Access-Control-Expose-Headers: X-Request-Id, X-Client-Message-Id`; thêm `Access-Control-Allow-Credentials: true` chỉ khi cấu hình hiện có bật (hiện không bật) |
| Lạ (ví dụ `http://evil.example`) | 400 dạng bao như cũ, **không** có header CORS |
| Không có | 400 như cũ, không thêm gì (kể cả `Vary`) |

Lựa chọn kỹ thuật: dùng `CorsConfiguration.checkOrigin(origin)` rồi tự đặt header, **không** dùng `DefaultCorsProcessor.processRequest` vì với origin lạ nó ghi `403 Invalid CORS request` đè lên 400 (đã đo: `ok=false status=403`). Chỉ nhánh từ chối của bộ lọc đổi; phản hồi khác (kể cả 200/401/403 qua chuỗi bảo mật) không đổi. Với origin được phép, trình duyệt đọc được `error.code = CLIENT_MESSAGE_ID_INVALID` thay vì lỗi mạng mờ.

### Log (hợp đồng vận hành)
| Loại | Mức | Nội dung |
|---|---|---|
| Truy cập | `INFO` (`/actuator/health`: `DEBUG`) | `<METHOD> <đường dẫn không query, cắt 200 ký tự> -> <status> in <n> ms`; đúng một dòng mỗi request, kể cả 400 do mã sai, 401/403 |
| Đăng ký thành công | `INFO` | `Đăng ký tài khoản thành công: userId=<uuid>` |
| Lỗi nghiệp vụ | `WARN` | `Lỗi nghiệp vụ: <ErrorCode> (HTTP <status>)` |
| Lỗi validation | `WARN` | `Lỗi validation ở các trường: [tên trường...]` |
| `X-Client-Message-Id` thiếu/sai (request `/api/**`) | `WARN` | một dòng `Từ chối request: X-Client-Message-Id <thiếu \| có N header cùng tên \| sai định dạng (độ dài L) \| có ngày giờ không hợp lệ theo lịch (độ dài L)>; trả 400 CLIENT_MESSAGE_ID_INVALID`; không kèm giá trị; mang mã tạm `invalid-<requestId>` |
| Lỗi bất ngờ | `ERROR` | kèm stack trace; client nhận `500 INTERNAL_SERVER_ERROR` không lộ chi tiết |

**Mọi dòng log có mã:** trong phạm vi một request `/api/**`, mọi dòng (truy cập, `GlobalExceptionHandler`, `AuthRegistrationService`, `RegistrationWriter`, cảnh báo của bộ lọc, log của Spring/Hibernate ghi trên luồng xử lý request) mang cùng cặp `[requestId] [clientMessageId]` vì MDC đặt trên luồng request trước chuỗi lọc; với request bị từ chối cặp là `[requestId] [invalid-requestId]`. **Ngoài request** (khởi động, tắt, luồng nền hoặc luồng container không được truyền MDC) mẫu hiển thị `[-] [system]`; request `/actuator/**` và preflight không kèm mã hiển thị `[requestId] [system]` (mặc định, không bao giờ ô rỗng). MDC không tự truyền sang luồng khác: khi thêm `@Async`/executor phải truyền MDC (`coding-conventions.md`); hiện chưa có luồng nền. Cách chọn mặc định trong mẫu: `%equals{%X{khóa}}{}{mặc định}`.

Mẫu dòng (chạy thật, Phase 3):
```
2026-12-23T08:09:13.452Z INFO  [68795da6-8e44-48f0-8342-0a45b4f0a2e7] [anonymous-20261223080913265] c.s.common.logging.CorrelationFilter - POST /api/v1/auth/register -> 201 in 178 ms
2026-12-23T08:09:13.462Z WARN  [a68e5874-ffd2-498e-81e6-4ecfd62df903] [invalid-a68e5874-ffd2-498e-81e6-4ecfd62df903] c.s.common.logging.CorrelationFilter - Từ chối request: X-Client-Message-Id thiếu; trả 400 CLIENT_MESSAGE_ID_INVALID
2026-12-23T08:09:09.278Z INFO  [-] [system] com.shopsphere.ShopSphereApplication - Started ShopSphereApplication in 2.144 seconds
```
**Không bao giờ ghi:** mật khẩu, hash, token, email, SĐT, họ tên, query, body, giá trị `X-Client-Message-Id` sai; logger `org.hibernate.engine.jdbc.spi.SqlExceptionHelper` = OFF.

**Gợi ý trường ELK:** `requestId` và `clientMessageId` là hai trường keyword riêng; tách `clientMessageId` thành `clientPrefix` (trước dấu `-` cuối) và `clientTime` (17 chữ số, parse `yyyyMMddHHmmssSSS` UTC) để lọc theo người dùng hoặc thời điểm. Tiền tố chỉ là gợi ý (client giả được); lọc đáng tin cần `userId` từ token (lát xác thực). `username` nằm trong mọi dòng log và header phản hồi nên quyền truy cập và thời gian lưu log phải kiểm soát như dữ liệu cá nhân (việc của `ops`).

## Sequence diagram
```mermaid
sequenceDiagram
  actor C as Client
  participant F as CorrelationFilter
  participant S as Spring Security + MVC
  participant L as Log4j2 (console)
  C->>F: request (X-Client-Message-Id bắt buộc với /api/**)
  F->>F: sinh requestId; MDC requestId; response X-Request-Id
  alt /api/** (trừ OPTIONS) và mã thiếu / nhiều header / sai
    F->>F: MDC clientMessageId = invalid-requestId
    F->>L: WARN một dòng (lý do + độ dài, không kèm giá trị)
    F-->>C: 400 CLIENT_MESSAGE_ID_INVALID (dạng bao, không có X-Client-Message-Id)
    F->>L: INFO dòng truy cập (400)
  else mã hợp lệ, hoặc /actuator/** và OPTIONS
    F->>F: MDC clientMessageId (nếu hợp lệ); response X-Client-Message-Id
    F->>S: chạy chuỗi lọc (có thể 401/403/404/409/500)
    S-->>F: phản hồi (body không đổi)
    F->>L: INFO một dòng truy cập (method, path, status, ms)
  end
  F->>F: finally: dọn MDC
  F-->>C: phản hồi + header tương quan
```

## Data model
Không đổi schema. `identity.user_security_events.metadata` (jsonb) của `USER_REGISTERED` **luôn có** `clientMessageId` của request: `{"role":"CUSTOMER","clientMessageId":"anonymous-20261223080913265"}` (chạy thật, `psql`); không bao giờ có `requestId`. Request thiếu/sai mã bị từ chối trước nghiệp vụ nên **không** tạo user và **không** tạo sự kiện. Nếu `ClientContext` dựng ngoài request (test dựng tay, không có mã) thì ghi `system`. Cập nhật tài liệu của [0028](../backlog-0028-identity-register-api/api-design-java-api.md). Mã: `ClientContext(ipAddress, userAgent, clientMessageId)` (`clientMessageId` lấy từ thuộc tính request `CLIENT_MESSAGE_ID_ATTRIBUTE`, chỉ được bộ lọc đặt khi mã hợp lệ; constructor hai tham số dành cho test).

## Error model
Thêm một mã lỗi (ADR 0015): **`CLIENT_MESSAGE_ID_INVALID`**, HTTP `400`, thông điệp tiếng Việt cố định, không chứa giá trị đã gửi. `details` luôn rỗng; không có `clientMessageId` hay `requestId` trong body.

```json
{"success":false,"error":{"code":"CLIENT_MESSAGE_ID_INVALID","message":"Header X-Client-Message-Id là bắt buộc và phải có dạng <tiền tố>-<yyyyMMddHHmmssSSS theo UTC>, ví dụ anonymous-20261223071904105","details":{}},"timestamp":"2026-12-23T08:09:13.462Z"}
```

| Tình huống (request `/api/**`, không `OPTIONS`) | Kết quả | Ghi chú |
|---|---|---|
| Không có header | `400` `CLIENT_MESSAGE_ID_INVALID` | cảnh báo "thiếu" |
| Hai header cùng tên (kể cả cả hai hợp lệ) | `400` | cảnh báo "có 2 header cùng tên"; không chọn ngầm |
| Rỗng; thiếu tiền tố; 16 hoặc 18 chữ số; thêm dấu `-`; tiền tố 51 ký tự; khoảng trắng, Unicode, `<script>`, dấu phẩy, `\r\n`; `srv-abc`; chữ số toàn chiều rộng | `400` | cảnh báo "sai định dạng (độ dài L)" |
| Đúng định dạng nhưng tháng 13, ngày 32, 30/2, 29/2 không nhuận, giờ 24-25, phút/giây 60 | `400` | cảnh báo "ngày giờ không hợp lệ theo lịch (độ dài L)" |
| Hợp lệ + endpoint cần đăng nhập, chưa có token | `401` `UNAUTHORIZED` | có cả hai header |
| Thiếu/sai + endpoint cần đăng nhập | `400` (không phải `401`) | kiểm mã đứng trước bảo mật |
| Hợp lệ + validation / không tìm thấy / sai method / trùng / lỗi bất ngờ | `400` `VALIDATION_ERROR` / `404` / `405` / `409` / `500` | như cũ, có cả hai header |
| `/actuator/**`, `OPTIONS` không mã hoặc mã sai | như cũ (`200`, preflight `200`) | MDC không có mã, không cảnh báo |

## Cấu hình và phụ thuộc
- `pom.xml`: `spring-boot-starter-log4j2`; `spring-boot-starter-logging` bị loại (`<exclusions>`) khỏi các starter web, validation, data-jpa, security, actuator, test. `dependency:tree` không còn `logback`.
- `log4j2-spring.xml`: console; mẫu `[%equals{%X{requestId}}{}{-}] [%equals{%X{clientMessageId}}{}{system}]` (mặc định `-`/`system` khi MDC trống; **không** dùng `$${ctx:khóa:-mặc định}` vì tra cứu `ctx` đọc MDC của luồng hiện tại chứ không phải của sự kiện: đo thực tế cho thấy sự kiện dựng sẵn có MDC vẫn ra mặc định);  mức mặc định `com.shopsphere=INFO`, root `WARN`; `SqlExceptionHelper` OFF; ngưỡng console đọc `logging.console.threshold` (profile `test` = `WARN`).
- `application-test.yml`: `server.address=127.0.0.1` (test HTTP thật chỉ nghe loopback IPv4).
- `LOGGING_LEVEL_COM_SHOPSPHERE=WARN|INFO|DEBUG` đổi mức; ở `WARN` không còn dòng truy cập.

## Third-party integrations
N/A.

## Traceability — test case → test
| TC | Test | Kết quả |
|---|---|---|
| TC-01 | `LoggingRulesTest.logbackIsNotOnTheClasspathAndLog4j2IsTheBackend`; `dependency:tree` | pass |
| TC-02 | `CorrelationHeadersHttpTest.consolePatternRendersUtcTimeAndBothCorrelationIds`, `defaultLevelsAndTheSqlExceptionHelperIsOff`; chạy thật | pass |
| TC-03 | `LoggingRulesTest.productionCodeDoesNotUseSlf4j` (xanh), `ruleCatchesAClassThatUsesSlf4j` (đỏ với lớp mẫu); thử lớp tạm trong `main` | pass |
| TC-04..05, TC-07 | `CorrelationFilterTest.validRequestGetsServerRequestIdAndEchoesTheClientMessageId`, `boundaryValidValuesAreAccepted` (14 biên: tiền tố 1 và 50 ký tự, `_` `.`, hoa/thường, 29/2 năm nhuận, năm `0001`, `0000`, `9999`, tiền tố `srv`/`system`/`invalid`), `CorrelationHeadersHttpTest.validRequestEchoesTheClientMessageIdAndCarriesBothIdsInLogs`, `validIdToProtectedEndpointGets401WithBothHeaders` | pass |
| TC-06 | `CorrelationFilterTest.invalidValueIsRejectedWithoutEchoingIt` (30 giá trị sai: thiếu tiền tố, 16/18 chữ số, thêm `-`, 51 ký tự, khoảng trắng, Unicode, `<script>`, CR/LF, `srv-abc`, rỗng, chữ số toàn chiều rộng và Ả Rập, 11 kiểu sai lịch), `CorrelationHeadersHttpTest.wrongValueIsRejectedAndNeverEchoedOverRealHttp` (12 ca qua HTTP thật); `curl` thật 13 ca + `nc` CR/LF | pass |
| TC-08, TC-09 | `CorrelationFilterTest.twoHeadersAreRejected`, `CorrelationHeadersHttpTest.twoHeadersOverRealHttpAreRejected`, `clientSuppliedRequestIdIsIgnored` | pass |
| TC-10, TC-11 | `concurrentRequestsKeepTheirOwnIds`, `mdcIsClearedAfterTheRequest`, `mdcIsClearedWhenTheChainThrows`, `nextRequestOnTheSameThreadDoesNotInheritTheClientMessageId` | pass |
| TC-12, TC-14, TC-26 | `CorrelationHeadersHttpTest.everyResponseCarriesCorrelationHeadersAndExactlyOneAccessLine` (10 tình huống x 4 `Accept` = 40 ca, gồm 401/403 qua chuỗi bảo mật thật, mã hợp lệ cố định), `missingIdWithAnyAcceptStillGetsAJsonEnvelope` (4 `Accept`, không mã → 400 JSON), `AcceptHeaderRealHttpTest` (ma trận Accept, header tự thêm qua `RealHttp`) | pass |
| TC-13, TC-16, TC-19 | `writesExactlyOneAccessLineWithoutTheQueryString`, `registrationLogsAccessLineAndBusinessLineWithoutPersonalData` | pass |
| TC-15, TC-28 | `healthProbeIsLoggedAtDebugOnly`, `accessLineDisappearsWhenTheLevelIsWarn`; chạy thật với `LOGGING_LEVEL_COM_SHOPSPHERE=WARN` | pass |
| TC-17, TC-18 | `businessErrorsAreWarningsWithoutUserValues`, `unexpectedErrorLogsOneErrorWithStackAndCorrelationIds` | pass |
| TC-20 | `parallelRegistrationsOfTheSameUsernameLeakNothingInLogs` (đỏ khi gỡ dòng OFF, xanh khi có); chạy thật 10 `curl` song song: 1x201 + 9x409, log sạch | pass |
| TC-21 | quét log khởi động thật (không có mật khẩu/secret/`Using generated security password`) | pass |
| TC-22 | `preflightAllowsTheClientMessageIdHeaderOnlyForAllowedOrigins`, `actualResponsesExposeTheCorrelationHeaders`; `curl` thật | pass |
| TC-23, TC-24 | `RegistrationWriterTest` (gồm dự phòng `system`), `CorrelationHeadersHttpTest.registeredEventMetadataHasTheClientMessageId`, `wrongOrMissingIdCreatesNeitherUserNorEvent` (5 ca: không tạo user, không tạo sự kiện), `RegisterApiIntegrationTest.successPersistsUserRoleAndEvent`; `psql` thật | pass |
| TC-25 | toàn bộ test cũ giữ xanh; chỉ đổi cách gửi `/api/**` (thêm header hợp lệ qua `TestClientMessageId`/`RealHttp`) và các giá trị mã mẫu cũ không còn hợp lệ trong `CorrelationFilterTest`, `CorrelationHeadersHttpTest`; một kỳ vọng đổi: `RegisterApiIntegrationTest` metadata `clientMessageId` khớp `testuser-[0-9]{17}` (trước `srv-<uuid>`) | pass |
| TC-27 | `longUserAgentDoesNotBreakTheFilter`, `veryLongPathIsTruncatedInTheAccessLine` | pass |
| TC-29 | `coding-conventions.md` mục 8, `01-overview.md`, `backend/README.md` | pass |
| TC-30 | `sh ./mvnw -B clean verify` hai lần liên tiếp: **726 test**, 0 lỗi (Phase 2: 664) | pass |
| TC-31 | `CorrelationFilterTest.boundaryValidValuesAreAccepted` (`srv-`, `system-`, `invalid-` + 17 chữ số hợp lệ), `invalidValueIsRejectedWithoutEchoingIt` (`srv-abc` bị 400 vì sai định dạng), `CorrelationHeadersHttpTest.formerReservedPrefixesAreJustValidUsernames`; `curl` `srv-abc` → 400 | pass |
| TC-32 | `CorrelationHeadersHttpTest.everyLogLineOfEveryRequestCarriesTheCorrelationPair` (thành công, 400 validation, 400 mã sai và thiếu, 401, 404, 405, 409 x2, 500 x2, 8 request song song hợp lệ/thiếu; quét toàn bộ log: mỗi `requestId` đúng một `clientMessageId` = header echo hoặc `invalid-<requestId>`; request bị từ chối chỉ có log của bộ lọc); `CorrelationFilterTest.everyFilterLineCarriesTheCorrelationPair`, `assertRejected` (mọi dòng `invalid-<requestId>`) | pass |
| TC-33 | `CorrelationHeadersHttpTest.linesWithoutMdcShowDefaults`, `actuatorAndPreflightDoNotRequireTheHeader`; dòng khởi động thật `[-] [system]` | pass |
| TC-34 | `CorrelationHeadersHttpTest.searchByOneIdNeverReturnsTheLinesOfASimilarId`, `everyLogLineOfEveryRequestCarriesTheCorrelationPair` (phần `reg-...105`); `grep` log thật | pass |
| TC-35 | `CorrelationFilterTest.sameClientMessageIdOnTwoCallsKeepsTwoDistinctRequestIds`, `CorrelationHeadersHttpTest.retryWithTheSameClientMessageIdKeepsDistinctRequestIds` | pass |
| TC-36 | `coding-conventions.md` mục 8, `backend/README.md` (ví dụ `curl`, JavaScript, shell, `grep`, trường ELK), tài liệu này | pass |
| TC-37 | `CorrelationHeadersHttpTest.registerWithoutTheHeaderIsRejectedAndCreatesNothing`, `CorrelationFilterTest.missingHeaderOnApiIsRejected`; `curl` đăng ký không header → 400, `psql` không có user mới | pass |
| TC-38 | `CorrelationHeadersHttpTest.codeCheckComesBeforeAuthentication`, `missingHeaderIs400ForAnyApiPath` (4 đường dẫn), `CorrelationFilterTest.requirementUsesTheNormalizedServletPath`, `everyApiPathRequiresTheHeader`; `curl` `GET /api/v1/anything` không mã → 400, có mã → 401, `--path-as-is` `/actuator/../api/...` → 400 | pass |
| TC-39 | `CorrelationFilterTest.actuatorDoesNotRequireTheHeader`, `actuatorUsesAValidHeaderWhenPresent`, `actuatorIgnoresAnInvalidHeaderSilently`, `preflightDoesNotRequireTheHeader`, `CorrelationHeadersHttpTest.actuatorAndPreflightDoNotRequireTheHeader`; `curl` health 200, preflight 200 | pass |
| TC-40 | `CorrelationFilterTest.invalidValueIsRejectedWithoutEchoingIt` (body và log không chứa giá trị, không xuống dòng), `assertRejected` (`details` rỗng, không có `clientMessageId`/`requestId` trong body), `CorrelationHeadersHttpTest.wrongValueIsRejectedAndNeverEchoedOverRealHttp`; quét log `curl` thật không có giá trị sai | pass |
| TC-41 | `CorrelationFilterTest.boundaryValidValuesAreAccepted` (năm `0000`, `0001`, `9999`), `CorrelationHeadersHttpTest.extremeButCalendarValidTimesAreAccepted` (200, không 500) | pass |
| TC-43, TC-44 | `CorrelationFilterTest.rejectionForAnAllowedOriginCarriesCorsHeaders` (4 giá trị thiếu/sai), `rejectionForAForeignOriginHasNoCorsHeaders`, `rejectionWithoutOriginAddsNothing`, `rejectionHonoursAllowCredentialsOfTheExistingConfiguration`, `acceptedRequestGetsNoCorsHeadersFromTheFilter`; `CorrelationHeadersHttpTest.rejectionForAnAllowedOriginIsReadableByTheBrowser` (3 ca), `rejectionForAForeignOrMissingOriginHasNoCorsHeaders`; `curl` thật | pass |
| TC-42 | toàn bộ `clean verify` xanh sau khi mọi lời gọi `/api/**` gửi header qua `TestClientMessageId`/`RealHttp`; `ModuleBoundaryTest`, `LoggingRulesTest` xanh | pass |

## Compatibility & migration
**`BREAKING` cho mọi client gọi `/api/**`:** thiếu hoặc sai `X-Client-Message-Id` nhận `400` thay vì được xử lý (Owner quyết 2026-12-23; PM đã ghi `CANDIDATES.md`: frontend phải sinh mã khi nối backend thật). Mọi công cụ (`curl`, test, Postman) cũng phải gửi header. Request chưa đăng nhập dùng tiền tố `anonymous`. Phản hồi thành công không đổi; `X-Client-Message-Id` ở phản hồi chỉ còn khi mã hợp lệ. Rollback: gỡ phần kiểm bắt buộc trong `CorrelationFilter` (và mã lỗi) không ảnh hưởng body hay DB.

## Assumptions & open questions
- Hai header trùng tên bị từ chối (không đoán), quyết định của java-api (TC-08 chỉ yêu cầu hành vi xác định).
- Biên năm của bộ phân tích: `0000`-`9999` được nhận; không kiểm độ lệch đồng hồ (TC-41); nếu Owner muốn giới hạn (ví dụ trong ±24 giờ) là thay đổi hợp đồng riêng.
- **Phản hồi 400 do mã sai không có header bảo mật của Spring Security** (chuỗi lọc không chạy); header CORS đã được thêm cho origin được phép ở Phase 4 (xem mục CORS).
- Dòng header sai cú pháp giao thức (không có `:`) bị Tomcat từ chối `400` bằng HTML, không có `X-Request-Id`; ngoài tầm bộ lọc.
- Request `OPTIONS` có dòng log truy cập với `[system]` (không có mã), đúng yêu cầu "không bắt buộc".
- Log truy cập ghi path thô (`getRequestURI`, chưa giải mã); path chứa dữ liệu cá nhân (chưa có endpoint như vậy) cần xem lại khi thêm.
- Lỗi bất ngờ ghi stack trace và thông điệp exception (theo ADR 0018); cần lọc dữ liệu cá nhân trong exception ở các lát sau.
- `userId` vào MDC từ token chưa làm (lát xác thực); tiền tố `username` không đáng tin.

## Verification
- **Phase 3 (2026-12-23):** `sh ./mvnw -B clean verify`: **726 test, 0 lỗi, BUILD SUCCESS** (trước Phase 3: 664; +62: `CorrelationFilterTest` 46 → 80, `CorrelationHeadersHttpTest` 63 → 91, còn lại giữ nguyên số), chạy hai lần liên tiếp đều xanh. TDD: viết lại `CorrelationFilterTest` trước, chạy đỏ (80 chạy, 45 hỏng) rồi mới sửa bộ lọc.
- Ứng dụng profile `dev` + Postgres 16 thật (Docker), `curl` thật tới `127.0.0.1:8081`:
  - `POST /api/v1/auth/register` kèm `X-Client-Message-Id: anonymous-20261223080913265` → `201`, header `X-Request-Id: 68795da6-...`, `X-Client-Message-Id: anonymous-20261223080913265`; `grep '\[anonymous-20261223080913265\]'` ra đúng 2 dòng (nghiệp vụ + truy cập).
  - Không header → `400` `CLIENT_MESSAGE_ID_INVALID` dạng bao, `X-Request-Id` có, `X-Client-Message-Id` không có; log có cảnh báo `X-Client-Message-Id thiếu` và dòng truy cập `-> 400` đều `[invalid-<requestId>]`; không tạo user.
  - 13 giá trị sai (rỗng, thiếu tiền tố, 16/18 chữ số, thêm `-`, 51 ký tự, khoảng trắng, Unicode, `<script>`, `srv-abc`, tháng 13, giờ 25, 29/2 không nhuận) + hai header + CR/LF qua `nc` (`abc` rồi dòng `FAKE: line`) + `%0d%0a` → đều `400`; quét log: không giá trị sai nào, không mật khẩu/hash/email/SĐT/họ tên.
  - `GET /api/v1/anything` không mã → `400`; có `customer01-20261223080930123` → `401` `UNAUTHORIZED` có cả hai header; `--path-as-is` `/actuator/../api/v1/anything` và `/./api/v1/anything` → `400`.
  - `GET /actuator/health` không mã → `200 {"status":"UP"}`; preflight `OPTIONS` không mã với `x-client-message-id` → `200` (Allow-Headers có `x-client-message-id`, Expose-Headers có hai header); origin lạ → `403`.
  - `psql`: `{"role": "CUSTOMER", "clientMessageId": "anonymous-20261223080913265"}`; các request bị từ chối không tạo user/sự kiện (1 user, 1 sự kiện).
  - Dòng khởi động: `INFO  [-] [system] com.shopsphere.ShopSphereApplication - Started ...`.

### Lịch sử các phase trước (đã bị thay bởi Phase 3)
- **Phase 1** (645 test): `X-Client-Message-Id` tùy chọn, 1-100 ký tự `A-Za-z0-9._:-`, sai thì bỏ qua.
- **Phase 2** (664 test): mã hiệu lực luôn có (`srv-<requestId>` khi thiếu/sai), tiền tố `srv-` dành riêng, metadata luôn có `clientMessageId`. Phase 3 bỏ cơ chế `srv-...` hoàn toàn.
- **Phase 4 (2026-12-23):** `sh ./mvnw -B clean verify`: **738 test, 0 lỗi, BUILD SUCCESS** (trước Phase 4: 726; +12: `CorrelationFilterTest` +8, `CorrelationHeadersHttpTest` +4), chạy hai lần liên tiếp đều xanh. TDD: viết test trước, chạy đỏ (5 hỏng: các ca origin được phép), rồi sửa. Lần chạy đầu sau khi sửa hỏng 367 test vì có hai bean `CorsConfigurationSource` (`corsConfigurationSource` và `mvcHandlerMappingIntrospector`); sửa bằng `@Qualifier("corsConfigurationSource")`.
  - `curl` thật (dev, Postgres 16 Docker, `127.0.0.1:8081`) `POST /api/v1/auth/register` không `X-Client-Message-Id`: `Origin: http://localhost:3000` → `400` có `Access-Control-Allow-Origin: http://localhost:3000`, `Vary: Origin`, `Access-Control-Expose-Headers: X-Request-Id, X-Client-Message-Id`; `Origin: http://evil.example` → `400` dạng bao, không header CORS; không `Origin` → `400`, không header CORS; mã sai `bad` với origin được phép → như ca đầu; request hợp lệ với `Origin: http://localhost:3000` → `201` như cũ; preflight → `200` như cũ.
