# Test cases — Log4j2 và mã tương quan request (ticket 0030)

**Ticket:** [backlog/0030-logging-and-request-correlation.md](../../backlog/0030-logging-and-request-correlation.md) · **Source:** BA · **Date:** 2026-12-23
**Phase 3 (2026-12-23):** `clientMessageId` bắt buộc và do client sinh theo `<username|anonymous>-<yyyyMMddHHmmssSSS UTC>`; các TC bên dưới đã cập nhật, thay mọi nội dung `srv-...` của Phase 2.
**Căn cứ:** [ADR 0018](../../decisions/0018-logging-log4j2-and-request-correlation.md), ADR 0015.

## Scope
Cơ chế log (Log4j2), `CorrelationFilter`, header `X-Client-Message-Id` / `X-Request-Id`, log truy cập, log nghiệp vụ, CORS cho hai header, metadata `clientMessageId` của sự kiện đăng ký. Kiểm bằng ứng dụng thật (`curl`, đọc log), test tự động (có bắt log bằng appender Log4j2) và `psql`.

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 Thư viện | — | `dependency:tree`; kiểm classpath | Có `log4j-core`/`spring-boot-starter-log4j2`; **không** còn `logback-classic`/`logback-core`; `ch.qos.logback.classic.Logger` không tải được |
| TC-02 | P0 | UC-1 | — | Khởi động ứng dụng, đọc log | Log do Log4j2 in ra, định dạng có thời gian UTC (hậu tố `Z`), mức, `requestId`, `clientMessageId`, tên logger, thông điệp |
| TC-03 | P0 | UC-1 | — | ArchUnit: lớp trong `com.shopsphere..` phụ thuộc `org.slf4j..` | Đỏ với lớp thử có `org.slf4j.Logger` (rồi gỡ → xanh); code thật dùng `@Log4j2` và không vi phạm |
| TC-04 | P0 | UC-2 Mã tương quan | — | `POST /api/v1/auth/register` hợp lệ kèm `X-Client-Message-Id: anonymous-20261223071904105` | Xử lý bình thường; phản hồi có `X-Request-Id` (UUID) và `X-Client-Message-Id` đúng giá trị gửi; mọi dòng log của request có đúng hai mã đó |
| TC-05 | P0 | UC-2 | — | Gửi `X-Client-Message-Id: customer01-20261223071904105` tới endpoint cần đăng nhập (chưa có token) | `401` dạng bao (mã hợp lệ nên qua kiểm mã), phản hồi vẫn có cả hai header; mọi dòng log có mã |
| TC-06 | P0 | UC-2 | — | Gửi giá trị sai: 17 chữ số nhưng thiếu tiền tố (`-20261223071904105`); thiếu chữ số (16) và thừa (18); có thêm dấu `-` (`user-name-20261223071904105`); tiền tố 51 ký tự; tiền tố có khoảng trắng/Unicode/`<script>`; `abc\r\nFAKE`; giá trị có `srv-`; rỗng; thời gian sai lịch (`20261340071904105`, `20261223256104105`) | Mỗi cái: `400` `CLIENT_MESSAGE_ID_INVALID` dạng bao, **không** xử lý nghiệp vụ (không tạo user), phản hồi có `X-Request-Id` và **không** có `X-Client-Message-Id`; log chỉ có một cảnh báo nêu lý do và độ dài, **không** có giá trị sai, không có dòng log giả |
| TC-07 | P0 | UC-2 | — | Biên hợp lệ: tiền tố 1 ký tự (`a-20261223071904105`), tiền tố 50 ký tự, `anonymous-...`, tiền tố có `_` và `.` (`a_b.c-...`), chữ hoa/thường lẫn lộn; thời gian `00010101000000000`? và `20261223235959999` | Hợp lệ được nhận và echo đúng (ghi rõ biên năm mà bộ phân tích chấp nhận) |
| TC-08 | P1 | UC-2 | — | Gửi hai header `X-Client-Message-Id` (cả hai hợp lệ) trong cùng request | `400` `CLIENT_MESSAGE_ID_INVALID` (không chọn ngầm một giá trị); log chỉ một cảnh báo nêu "nhiều header" |
| TC-09 | P1 | UC-2 | — | Gửi header `X-Request-Id` từ client | Server **bỏ qua** và vẫn sinh `requestId` của riêng nó (client không đặt được `requestId`) |
| TC-10 | P0 | UC-2 | — | Hai request song song với hai `clientMessageId` khác nhau (nhiều luồng) | Mỗi dòng log đúng mã của request của nó; không lẫn mã giữa các request/luồng |
| TC-11 | P0 | UC-2 | — | Sau một request có mã, gửi request kế tiếp không mã trên cùng luồng | Request sau không còn `clientMessageId` của request trước (MDC được dọn trong `finally`, kể cả khi request ném lỗi) |
| TC-12 | P0 | UC-3 Phản hồi lỗi | — | `curl` kèm mã hợp lệ: `POST /api/v1/auth/login` (401), đường dẫn không có (404; hoặc 401 nếu bị chặn trước), JSON sai (400), method sai, `Accept` lạ | Mỗi phản hồi, kể cả lỗi của Spring Security, có `X-Request-Id` và `X-Client-Message-Id` đúng giá trị gửi; body đúng dạng bao ADR 0015, không đổi |
| TC-13 | P0 | UC-4 Log truy cập | — | `POST /api/v1/auth/register?x=secret` hợp lệ | Có đúng **một** dòng `INFO` cuối request: method, đường dẫn **không có query** (`secret` không xuất hiện), status 201, thời gian ms, hai mã tương quan |
| TC-14 | P0 | UC-4 | — | Request bị 401, 404, 400, 409 | Mỗi request có một dòng log truy cập đúng status (bộ lọc chạy trước Spring Security) |
| TC-15 | P1 | UC-4 | — | `GET /actuator/health` lặp lại | Không có dòng `INFO` cho mỗi lần; chỉ có ở `DEBUG` khi bật |
| TC-16 | P0 | UC-5 Log nghiệp vụ | — | Đăng ký thành công | Một dòng `INFO` chỉ chứa `userId` (không username, email, họ tên, SĐT); không `ERROR` |
| TC-17 | P0 | UC-5 | — | Đăng ký lỗi 400/409 | `WARN` chỉ gồm mã lỗi/HTTP status (và tên trường với validation); **không** giá trị người dùng đã nhập |
| TC-18 | P0 | UC-5 | — | Ép lỗi bất ngờ (ví dụ role `CUSTOMER` bị xóa mềm) | Một dòng `ERROR` kèm stack trace phía server; client nhận 500 dạng bao không lộ chi tiết; hai mã tương quan có trên dòng `ERROR` |
| TC-19 | P0 | UC-6 Không lộ | — | Chuỗi request đăng ký thành công, lỗi và đồng thời; quét toàn bộ log | Không có mật khẩu, `confirmPassword`, hash BCrypt, token, email, số điện thoại, họ tên, giá trị query, body |
| TC-20 | P0 | UC-6 | — | 10 request song song cùng username (đua DB) | Log **không** chứa `Detail: Key (...)=(<giá trị>)`, username hay email; `SqlExceptionHelper` không ghi; kết quả 1×201 và 9×409 như cũ |
| TC-21 | P1 | UC-6 | — | Log khởi động | Không có dòng `Using generated security password` (đã loại ở ticket 0028) và không có mật khẩu/secret cấu hình (`JWT_SECRET`, mật khẩu DB) |
| TC-22 | P0 | UC-7 CORS | Origin `http://localhost:3000` được phép | `OPTIONS` preflight với `Access-Control-Request-Headers: x-client-message-id` | `200`/`204` cho phép header đó; phản hồi thật có `Access-Control-Expose-Headers` chứa `X-Request-Id` và `X-Client-Message-Id`; origin lạ vẫn bị từ chối |
| TC-23 | P0 | UC-8 Audit | — | Đăng ký kèm `X-Client-Message-Id: anonymous-20261223071904105` | `psql`: `user_security_events.metadata` của `USER_REGISTERED` là `{"role":"CUSTOMER","clientMessageId":"anonymous-20261223071904105"}`; **không** có `requestId` trong metadata |
| TC-24 | P1 | UC-8 | — | Đăng ký với mã sai (CR/LF, thiếu) | `400` `CLIENT_MESSAGE_ID_INVALID`; **không** có user và **không** có sự kiện nào được tạo |
| TC-25 | P0 | UC-9 Không phá cũ | — | Toàn bộ test hiện có (kể cả `RegisterApiIntegrationTest`, `AcceptHeaderRealHttpTest`, `ApiEnvelopeTest`) | Giữ xanh; chỉ các test bắt log Logback được chuyển sang appender Log4j2, ghi rõ test nào |
| TC-26 | P0 | UC-9 | — | `Accept: application/xml`, `text/plain`, `garbage` kèm mã hợp lệ; và KHÔNG kèm mã | Có mã: đúng dạng bao JSON và có header tương quan; không mã: `400` `CLIENT_MESSAGE_ID_INVALID` dạng bao JSON |
| TC-27 | P1 | UC-9 | — | Request rất nhiều header/`User-Agent` dài | Không làm hỏng bộ lọc; ghi nhận hành vi của container (QA-07) |
| TC-28 | P1 | UC-10 Cấu hình | — | Đổi `logging.level.com.shopsphere=DEBUG`/`WARN` bằng biến môi trường hoặc profile | Mức log đổi đúng; ở `WARN` không còn dòng truy cập `INFO` |
| TC-29 | P1 | UC-10 | — | Đọc `coding-conventions.md`, `backend/README.md` | Có quy ước `@Log4j2`, cấm ghi gì, cách đọc log và dùng header; khớp hành vi thật |
| TC-30 | P0 | UC-9 | — | `sh ./mvnw -B clean verify`; `ModuleBoundaryTest`; Javadoc tiếng Việt trên class/method viết tay mới | `BUILD SUCCESS`, số test tăng, 0 lỗi; Javadoc đủ |
| TC-31 | P0 | UC-11 Mọi dòng log có mã | — | Gửi giá trị bắt đầu bằng `srv-`, `invalid-`, `system` (không đúng định dạng `<tiền tố>-<17 chữ số>` hoặc đúng nhưng chỉ là tên thường) | Giá trị không đúng định dạng bị từ chối 400; giá trị đúng định dạng với tiền tố `srv` hay `system` (ví dụ `system-20261223071904105`) vẫn hợp lệ vì tiền tố là username hợp lệ; ghi nhận hành vi |
| TC-32 | P0 | UC-11 | — | Chạy chuỗi: đăng ký thành công, 400 (validation), 400 (mã sai), 401, 404, 405, 409, 500 (role bị xóa mềm), request song song; quét **toàn bộ** log | Không có dòng nào thuộc một request mà `clientMessageId` rỗng; mỗi dòng của cùng request có cùng cặp (`requestId`, `clientMessageId`); request bị từ chối vì mã sai có `invalid-<requestId>`; log của `GlobalExceptionHandler`, `AuthRegistrationService`, `RegistrationWriter` và cảnh báo của bộ lọc đều có mã |
| TC-33 | P0 | UC-11 | — | Quét log khởi động, tắt, và dòng của `/actuator/health` không kèm mã | Hiển thị `requestId` `-` (ngoài request) và `clientMessageId` `system` (mặc định của mẫu log), không có ô rỗng |
| TC-34 | P0 | UC-11 | — | Gửi `customer01-20261223071904105` và `customer01-20261223071904106` rồi `grep '\[customer01-20261223071904105\]'` toàn log | Ra đủ mọi dòng của đúng request thứ nhất (truy cập, nghiệp vụ, cảnh báo), không lẫn request thứ hai |
| TC-35 | P1 | UC-11 | — | Gửi hai request liên tiếp cùng `clientMessageId` (mô phỏng tự thử lại) | `clientMessageId` giống nhau, `requestId` khác nhau; `grep` theo `clientMessageId` ra cả hai lần gọi, phân biệt được bằng `requestId` |
| TC-36 | P1 | UC-11 | — | Đọc `coding-conventions.md`, `backend/README.md`, `api-design-java-api.md` | Có quy tắc truyền MDC khi thêm `@Async`/executor; có hướng dẫn client sinh mã (JavaScript, shell), ví dụ `curl` có header, cách `grep` và gợi ý trường ELK; khớp hành vi thật |
| TC-37 | P0 | UC-12 Bắt buộc | — | `POST /api/v1/auth/register` hợp lệ **không** có header | `400` `CLIENT_MESSAGE_ID_INVALID` dạng bao, **không** tạo user; phản hồi có `X-Request-Id`, không có `X-Client-Message-Id`; mọi dòng log của request mang `invalid-<requestId>` |
| TC-38 | P0 | UC-12 | — | `GET /api/v1/anything` không header; rồi có mã hợp lệ nhưng chưa đăng nhập | Không header: `400` `CLIENT_MESSAGE_ID_INVALID` (đứng trước 401, ghi nhận); có mã hợp lệ: `401` `UNAUTHORIZED` |
| TC-39 | P0 | UC-12 | — | `GET /actuator/health` không header; `OPTIONS` preflight CORS không header | Không bị bắt buộc: health `200`, preflight đúng như TC-22 |
| TC-40 | P0 | UC-12 | — | Toàn bộ phản hồi 400 vì mã sai; quét response và log | Không bao giờ chứa lại giá trị sai; `details` rỗng hoặc chỉ nêu lý do chung; không có `clientMessageId` trong body lỗi |
| TC-41 | P1 | UC-12 | — | Cùng một username hợp lệ nhưng thời gian ở tương lai xa/quá khứ xa (`99991231235959999`, `00010101000000000`) | Hành vi xác định và ghi rõ (nhận nếu hợp lệ theo lịch, không kiểm độ lệch đồng hồ); không gây lỗi 500 |
| TC-42 | P0 | UC-13 Không phá cũ | — | Chạy toàn bộ test hiện có sau khi mọi lời gọi `/api/**` gửi header qua trợ giúp dùng chung | Không đổi kỳ vọng nào ngoài việc thêm header; `ApiEnvelopeTest`, `RegisterApiIntegrationTest`, `AcceptHeaderRealHttpTest`, `SecurityEnvelopeTest`, `ApiVersionRoutingTest` vẫn xanh; ArchUnit/ModuleBoundary xanh |
| TC-43 | P0 | UC-14 CORS trên lỗi mã | Origin `http://localhost:3000` được phép | `POST /api/v1/auth/register` có `Origin: http://localhost:3000` nhưng thiếu hoặc sai `X-Client-Message-Id` | `400` `CLIENT_MESSAGE_ID_INVALID` dạng bao **có** `Access-Control-Allow-Origin: http://localhost:3000`, `Vary: Origin` và `Access-Control-Expose-Headers` chứa `X-Request-Id` (trình duyệt đọc được thân lỗi) |
| TC-44 | P0 | UC-14 | — | Cùng request với `Origin: http://evil.example`; và không có header `Origin` | Origin lạ: `400` dạng bao **không** có `Access-Control-Allow-Origin`; không `Origin`: `400` như cũ không thêm header CORS; cấu hình CORS và hành vi preflight (TC-22) không đổi |

Priority: **P0** = phải qua mới giao · **P1** = nên qua · **P2** = tùy chọn. P0/P1 fail → `FAIL`.

## Test data
Dữ liệu giả: `customer01`, `customer01@example.com`, `StrongPass123`, `clientMessageId` như `reg-001`, `abc-123_X.y:Z`. Không dùng dữ liệu thật.

## Out of scope
Log JSON, ghi file/xoay vòng, gom log tập trung, tracing phân tán, đổi dạng bao, frontend.
