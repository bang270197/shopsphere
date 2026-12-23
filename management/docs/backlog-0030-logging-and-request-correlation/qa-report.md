# QA report — Log4j2, mã tương quan bắt buộc (ticket 0030) + hồi quy 0029 + Phase 3 của 0028

**Ticket:** [backlog/0030](../../backlog/0030-logging-and-request-correlation.md) · **Test cases:** [test-cases.md](test-cases.md) (BA, TC-01..44) · **Use cases:** [use-case.md](use-case.md) · **API design:** [api-design-java-api.md](api-design-java-api.md) · **ADR:** [0018](../../decisions/0018-logging-log4j2-and-request-correlation.md)
**Verdict:** PASS (tổng)
**Verdict (A, ticket 0030):** PASS · **Verdict (B, hồi quy 0029):** PASS · **Verdict (C, 0028 Phase 3):** PASS
**Date:** 2026-12-23 · **Người kiểm:** `qa` (độc lập, black-box) · **Hợp đồng kiểm:** bản hiện hành của ADR 0018 + Phase 3 + Phase 4 (không còn `srv-...`)

| Phạm vi | Verdict | Số liệu |
|---|---|---|
| **(A) Ticket 0030** (TC-01..44) | **PASS** | **44 passed / 0 failed / 0 blocked** (2 ca PASS có ghi chú: TC-18, TC-30); QA-NN: 15 ca, 1 FAIL mức P3 (QA-10) không đổi verdict |
| **(B) Hồi quy ticket 0029** (`BaseController`, `@ApiVersion`) | **PASS** | **B-01..B-12: 12 passed / 0 failed / 0 blocked** (không có `test-cases.md` của BA cho 0029; ID `B-NN` do QA đặt từ ticket + ADR 0016/0017) |
| **(C) Ticket 0028 Phase 3** (TC-61..63) | **PASS** | **3 passed / 0 failed / 0 blocked**; bổ sung 60+ biến thể `curl` thô |
| Ổn định test | PASS | `clean verify` 3 lần liên tiếp: **738 / 0 lỗi / 0 chập chờn** (xem mục 8) |
| Mutation | 43 lần, **42 bị bắt**, 1 không bị bắt (M08b, khoảng trống test, không phải lỗi sản phẩm) | `qa-evidence/mutation-results.txt` |

Phát hiện cần PM xử lý (không chặn): **QA-10** (log truy cập ghi sai status với request bị tường lửa Spring Security từ chối), **G-1** (không test nào chặn việc echo giá trị sai vào *header* phản hồi), **D-1** (lệch giữa TC-18 và hành vi thật), **J-1** (thiếu Javadoc ở vài hàm hỗ trợ test). Xem mục 6.

## 1. Môi trường và cách chạy
- Postgres 16 tạm: `docker run -d --name qa-pg-0030 -p 55441:5432 -e POSTGRES_DB=shopsphere -e POSTGRES_USER=qauser -e POSTGRES_PASSWORD=qapass postgres:16` (dữ liệu giả, DB trống, đã xóa khi xong). `CREATE EXTENSION pgcrypto` trong DB tạm để kiểm `crypt()`.
- Ứng dụng: `sh ./mvnw -B spring-boot:run` trong `backend/`, profile `dev` (mặc định), `JAVA_HOME` = openjdk 21.0.13.1, `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` trỏ vào container, cổng 8081; stdout ghi vào file để quét. Năm lần khởi động: `app1` (dev, `com.shopsphere=DEBUG` của profile dev; chuỗi request chính), `app2` (`LOGGING_LEVEL_COM_SHOPSPHERE=INFO`), `app3` (`=WARN`), `app4` (dev; Phase 3 của 0028 và hồi quy 0029), `app5` (dev; HTTP lạ). Flyway áp V1–V4, Hibernate `validate` qua.
- `curl` thật tới `127.0.0.1:8081`, `nc` cho byte thô (CR/LF, obs-fold, pipelining), `psql` qua `docker exec`. Script của QA nằm trong scratchpad, không nằm dưới `backend/`.
- `clean verify` 3 lần liên tiếp (Testcontainers cần Docker). Mutation chạy trên **bản sao** `backend/` trong scratchpad (`./mvnw -B -o test`, 738 test mỗi lần).
- Không git ghi, không sửa mã sản phẩm. Không có `Authorization`/token/cookie nào trong evidence (ứng dụng chưa có đăng nhập).

## 2. Kết quả TC-01..44 (A)

Evidence nằm ở `qa-evidence/` (viết tắt: `a1` = `a1-curl-main.txt`, `a2` = `a2-curl-crlf-cors.txt`, `a3` = `a3-409-500-parallel.txt`, `a5` = `a5-misc-http.txt`, `L1/L4/L5` = `app1/app4/app5-dev-debug.log`, `mut` = `mutation-results.txt`).

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | `tc01-dependency-tree.txt`, `grep-slf4j-srv.txt`, `mvn-verify-3runs.txt` | `dependency:tree`: có `spring-boot-starter-log4j2`, `log4j-core` 2.24.3, `log4j-slf4j2-impl`; **0** khớp `logback`. `LoggingRulesTest` 3/3 (kèm `Class.forName("ch.qos.logback.classic.Logger")` ném `ClassNotFoundException`). Mutation M16 (thêm lại `spring-boot-starter-logging`) làm JVM kiểm thử chết (ArchUnit engine không khởi động) |
| TC-02 | PASS | `L1` | Mỗi dòng: `2026-12-23T08:31:09.549Z INFO  [<requestId>] [<clientMessageId>] <logger> - <msg>`: UTC có `Z`, mức, hai mã, logger. Chỉ 7 dòng không theo mẫu (banner Spring) |
| TC-03 | PASS | `mut` (MS1) | `LoggingRulesTest` xanh với mã thật; thêm lớp `org.slf4j` vào `src/main` (bản sao) làm đúng `LoggingRulesTest` đỏ (MS1). Không còn `@Slf4j`/`org.slf4j`/`srv-` trong `src/main` (0 dòng) |
| TC-04 | PASS | `a1` (TC-04) | `POST /api/v1/auth/register` + `anonymous-20261223083109105` → 201; `X-Request-Id` UUID; `X-Client-Message-Id` echo đúng; hai dòng log (nghiệp vụ, truy cập) đều mang đúng hai mã |
| TC-05 | PASS | `a1` (TC-05) | `customer01-...106` tới `/api/v1/anything` → 401 dạng bao, có cả hai header, dòng truy cập có mã |
| TC-06 | PASS | `a1` (TC-06-*), `a2` (RAW *) | 30+ giá trị sai đều `400 CLIENT_MESSAGE_ID_INVALID`, có `X-Request-Id`, **không** có `X-Client-Message-Id`: thiếu tiền tố, 16/18 chữ số, `user-name-…`, tiền tố 51 ký tự, khoảng trắng giữa, Unicode, `<script>`, `srv-abc`, rỗng, tháng 13/00, ngày 32/00, 30/2, 29/2 năm không nhuận, giờ 24/25, phút 60, giây 60, dấu `:`, chữ số full-width và Ả Rập, `…T…`. CR/LF qua `nc`: tách header, chèn "dòng log giả", obs-fold, LF trần → 400 JSON; CR trần, NUL, header không có `:` → Tomcat tự trả 400 HTML (trước bộ lọc, không có header tương quan, đúng như tài liệu). Log: mỗi request đúng 1 WARN (lý do + độ dài) + 1 dòng truy cập, mã tạm `invalid-<requestId>`; 169 request bị từ chối ở `app1`, 0 lệch. Không có user nào được tạo. Ghi chú: giá trị có **khoảng trắng/tab ở cuối** (`…016 `, `…020⇥`) được nhận vì Tomcat cắt OWS theo RFC 9110 trước khi tới bộ lọc (xem QA-14) |
| TC-07 | PASS | `a1` (TC-07-*) | Hợp lệ & echo đúng: tiền tố 1 ký tự, 50 ký tự, `anonymous`, `a_b.c`, `CuStOmEr01` (hoa/thường), `…235959999`, năm `0001`. Năm `0000` và `9999` cũng được nhận (ghi rõ: bộ phân tích nhận năm 0000-9999, đúng tài liệu) |
| TC-08 | PASS | `a1` (TC-08-*) | Hai header (cả hai hợp lệ; hai giống hệt; một hợp lệ + một sai) → 400; cảnh báo "có 2 header cùng tên"; không chọn ngầm giá trị nào |
| TC-09 | PASS | `a1` (TC-09) | `X-Request-Id: 00000000-…` của client bị bỏ qua; server trả UUID riêng (`695cea12-…`). Mutation M27 (nhận `X-Request-Id` của client) bị bắt |
| TC-10 | PASS | `log-scan-app1-summary.txt`, `a3` | 60 request trộn (201/401/400/409, có và không mã) 12 luồng + 10 đăng ký đua + 300 request 30 luồng: **500 `requestId`, 0 `requestId` có hơn một `clientMessageId`**; mã giống nhau chỉ ở ca thử lại cố ý |
| TC-11 | PASS | `log-scan-app1-summary.txt`, `a5` | 300 request nhanh luân phiên có mã / không mã / `/actuator` trên cùng pool luồng: không dòng nào mang mã của request trước. Keep-alive một kết nối (có mã rồi không mã) và pipelining qua `nc`: request sau nhận `invalid-<uuid mới>`, không kế thừa mã. Client hủy giữa chừng (2 kiểu) rồi request kế tiếp: sạch. Mutation M01 (bỏ `ThreadContext.remove`) bị bắt (39 lỗi) |
| TC-12 | PASS | `a1` (TC-12-*) | Với mã hợp lệ: 401 (login, đường dẫn lạ, GET register), 400 `VALIDATION_ERROR` (JSON sai, `Accept: application/xml`), 415, 409, 500: tất cả có `X-Request-Id` + `X-Client-Message-Id` đúng giá trị, body đúng dạng bao. 404 và 405 của `/api/**` không tới được qua HTTP vì `denyAll` trả 401 trước (đúng thiết kế, BA đã chỉnh kỳ vọng ở 0028) |
| TC-13 | PASS | `tc15-tc28-info-level.txt`, `L1` | `POST …/register?x=secret&token=TOPSECRET` → đúng **một** dòng truy cập `INFO … POST /api/v1/auth/register -> 201 in 212 ms`; `secret`/`TOPSECRET` xuất hiện 0 lần trong log. Mutation M12 (log query) bị bắt |
| TC-14 | PASS | `L1`, `a3` | Mỗi request đúng một dòng truy cập: 401, 400, 409, 415, 500, 403, 404 (`/actuator/health/x`). `log-scan-app1-summary.txt`: 0 request thiếu hoặc thừa dòng truy cập (500 requestId). Ngoại lệ status sai: QA-10 |
| TC-15 | PASS | `tc15-tc28-info-level.txt` | Mức `INFO`: 10 lần `GET /actuator/health` → **0** dòng; ở `DEBUG` (profile dev) hiện `DEBUG … GET /actuator/health -> 200`. Mutation M20 (health ở INFO) bị bắt |
| TC-16 | PASS | `L1` | Một dòng `INFO … Đăng ký tài khoản thành công: userId=<uuid>`; không username/email/họ tên/SĐT; 0 `ERROR` trong luồng thành công |
| TC-17 | PASS | `L1` | 409: `WARN … Lỗi nghiệp vụ: USERNAME_ALREADY_EXISTS (HTTP 409)`; validation: `WARN … ở các trường: [password]` (chỉ tên trường); `PASSWORD_MISMATCH (HTTP 400)`. Không giá trị người dùng |
| TC-18 | PASS (có ghi chú D-1) | `a3`, `a3b-db-down.txt`, `L1` | Xóa mềm role `CUSTOMER` (rồi hoàn nguyên): client nhận **500** `INTERNAL_SERVER_ERROR` dạng bao, không lộ chi tiết; log có `ERROR … Cấu hình sai: vai trò CUSTOMER thiếu…` + `WARN … INTERNAL_SERVER_ERROR (HTTP 500)`, cả hai mang hai mã; **không có stack trace** ở đường này (do thiết kế: `ApiException`, không phải exception bất ngờ). Lỗi bất ngờ thật (dừng Postgres): 500 sau 30 s, `ERROR … Lỗi không mong đợi` **kèm stack trace** (292 dòng) mang `requestId` và `clientMessageId`; stack không có mật khẩu DB, email, tên |
| TC-19 | PASS | `log-sensitive-scan-app1.txt`, `log-sensitive-scan-app4.txt` | Quét toàn log (mọi đường): 0 lần `Password1/2`, `qapass`, hash `$2a$`, `example.com`, `0912345678`, `Nguyen Van`, `SUPERSECRET`, `CHANGE_ME_LOCAL_ONLY`, `jdbc:postgresql`, username đã đăng ký. Chữ `password` chỉ là tên trường |
| TC-20 | PASS | `a3` (TC-20-*) | 10 `curl` song song cùng `racer01`: **1×201 + 9×409**, DB có 1 user; log: 0 `Detail: Key`, 0 `racer01`, 0 email. Mutation M09 (bỏ `SqlExceptionHelper` OFF) bị bắt, chứng tỏ test thật sự chạm đường lỗi DB |
| TC-21 | PASS | `L1`, `L4` | Log khởi động (4 dòng INFO + banner): không `Using generated security password`, không `JWT_SECRET`/mật khẩu DB/`CHANGE_ME_LOCAL_ONLY` |
| TC-22 | PASS | `a1` (TC-39-preflight, TC-22-preflight-evil), `a2` | Preflight `Origin: http://localhost:3000` + `Access-Control-Request-Headers: x-client-message-id,content-type` → 200, `Allow-Headers: x-client-message-id, content-type`, `Expose-Headers: X-Request-Id, X-Client-Message-Id`, không cần mã; origin lạ → 403 `Invalid CORS request`. Phản hồi thật (401) có `Access-Control-Expose-Headers`. Mutation M13a/b bị bắt |
| TC-23 | PASS | `a2` (cuối), `b-regression-and-tc24.txt` | `psql`: `{"role": "CUSTOMER", "clientMessageId": "anonymous-20261223083109105"}`; 33/33 sự kiện `USER_REGISTERED` có `clientMessageId`, 0 có `requestId`. Mutation M14 bị bắt |
| TC-24 | PASS | `b-regression-and-tc24.txt` | 5 kiểu mã sai (thiếu, `bad`, 16 chữ số, tháng 13, header CR/LF qua `nc`) → 400; users 33→33, events 33→33; `tc24user`/`tc37user` = 0 |
| TC-25 | PASS | `mvn-verify-3runs.txt` | 738 test xanh, 3 lần; `RegisterApiIntegrationTest` 140, `AcceptHeaderRealHttpTest` 71, `CorrelationHeadersHttpTest` 95, `CorrelationFilterTest` 88. Không còn `ch.qos`/`ListAppender` trong `src` ngoài `LoggingRulesTest`; log bắt qua `support/LogCapture` (appender Log4j2) ở 6 lớp test. Chưa đối chiếu từng kỳ vọng với bản trước 0030 (xem Not verified) |
| TC-26 | PASS | `a1` (TC-26-*, TC-12-accept-xml) | `Accept: application/xml`/`text/plain` + mã hợp lệ: body JSON dạng bao (400 `VALIDATION_ERROR` cho `{}`), có header tương quan; `Accept: garbage` **không** mã → `400 CLIENT_MESSAGE_ID_INVALID` JSON |
| TC-27 | PASS | `a2` (LONGHEADER, UA-5000), `a5` | `User-Agent` 5000 ký tự → 401 bình thường; header phụ 20000 ký tự → Tomcat 400; 50 và 90 header phụ → 401 bình thường; từ ~99 header phụ trở lên Tomcat 400 (giới hạn container, QA-08). Bộ lọc không hỏng; body 3 MB không mã → 400 trong 1 ms (không đọc body) |
| TC-28 | PASS | `tc15-tc28-info-level.txt`, `tc28-warn-level.txt` | `LOGGING_LEVEL_COM_SHOPSPHERE=INFO`: 0 dòng DEBUG; `=WARN`: 201 và 409/400 vẫn đúng, log chỉ còn 2 dòng `WARN`, **0** dòng truy cập `INFO`; mặc định dev `DEBUG` hiện dòng health |
| TC-29 | PASS | `backend/documents/coding-conventions.md` mục 8, `backend/README.md` | Có `@Log4j2`, mức log, danh sách cấm ghi, `SqlExceptionHelper` OFF, MDC, header tương quan, `curl` có header, cách `grep`, gợi ý trường ELK; khớp hành vi đo được (kể cả "dòng bị từ chối có `invalid-<requestId>`", "400 do mã sai không có `X-Client-Message-Id`") |
| TC-30 | PASS (có ghi chú J-1) | `mvn-verify-3runs.txt`, `javadoc-scan-*.txt` | `BUILD SUCCESS` ×3, 738 test (726 ở lần 2 liên tiếp trước đó; +12), 0 lỗi, `ModuleBoundaryTest` 3/3. Javadoc tiếng Việt: mã chính `common/logging`, `common/api`, `common/config` đủ (trừ constructor `private` của lớp tiện ích); `support/*` đủ (trừ hai constructor `private` và `append` của lớp nặc danh); thiếu ở ~13 hàm hỗ trợ trong `CorrelationFilterTest`/`CorrelationHeadersHttpTest` (J-1, P3) |
| TC-31 | PASS | `a1` (TC-31-*, TC-06-srv-noformat) | `srv-<17 chữ số>`, `system-…`, `invalid-…` đúng định dạng → hợp lệ và echo (ghi nhận: tiền tố là username hợp lệ); `srv-abc` không đúng định dạng → 400. Khớp ADR 0018 (không còn tiền tố dành riêng) |
| TC-32 | PASS | `log-scan-app1-summary.txt`, `log-scan-app4-summary.txt`, `log-scan-app5-summary.txt` | Quét máy toàn bộ `app1` (743 dòng có mẫu, 500 `requestId`: thành công, 400 validation, 400 mã sai, 401, 403, 404, 409, 415, 500, song song): **0 dòng có `requestId` hoặc `clientMessageId` rỗng; 0 `requestId` với hơn một `clientMessageId`; 0 dòng truy cập thiếu/thừa; 169 request bị từ chối đều đúng 1 WARN + 1 truy cập, mã `invalid-<requestId>` khớp** (máy báo 1 ngoại lệ thứ 170 là ca TC-31 cố ý: client gửi `invalid-20261223083109010`, hợp lệ theo định dạng nên là mã client, không phải mã tạm). 3 dòng `[<requestId>] [system]` trên `/api/**` đều là `OPTIONS` preflight (được miễn mã); logger trong request: `CorrelationFilter`, `GlobalExceptionHandler`, `AuthRegistrationService` (+ `HikariPool` ở ca DB down, cũng mang mã) |
| TC-33 | PASS | `L1`, `L4`, `log-scan-*` | Dòng khởi động: `[-] [system]` (4 dòng + dòng `Filter 'correlationFilter' configured`); `/actuator/health`, `OPTIONS` không mã: `[<requestId>] [system]`; 0 ô rỗng. Tắt ứng dụng (SIGTERM): không có dòng nào ở mức mặc định nên không có gì để hiển thị (ghi nhận, không phải lỗi) |
| TC-34 | PASS | `tc34-tc35-grep.txt` | `grep -F '[customer01-20261223083234400]'` ra đúng 2 dòng của request đó (nghiệp vụ + truy cập), 0 dòng của `…401` |
| TC-35 | PASS | `tc34-tc35-grep.txt` | Cùng `retry01-…402` gọi hai lần: 4 dòng, 2 `requestId` khác nhau (201 rồi 409), phân biệt được |
| TC-36 | PASS | `backend/documents/coding-conventions.md` (quy tắc truyền MDC cho `@Async`/executor), `backend/README.md`, `api-design-java-api.md` | Có ví dụ JavaScript và shell (kể cả bản macOS dùng `python3`), `curl`, `grep`, trường ELK `clientPrefix`/`clientTime`; mô tả khớp hành vi |
| TC-37 | PASS | `a1` (TC-37) | Register hợp lệ không header → 400 `CLIENT_MESSAGE_ID_INVALID` dạng bao; `X-Request-Id` có, `X-Client-Message-Id` không; `tc37user` không tồn tại; log `invalid-7eed4457-…` |
| TC-38 | PASS | `a1` (TC-38a/b) | `GET /api/v1/anything` không mã → 400 (trước 401); có mã hợp lệ → 401 `UNAUTHORIZED` |
| TC-39 | PASS | `a1` (TC-39-*) | `/actuator/health` không mã, mã hợp lệ (echo), mã sai (bỏ qua im lặng, không cảnh báo): 200; preflight không mã: 200 |
| TC-40 | PASS | `a1`, `a2`, `L1` | Không giá trị sai nào trong body (`details: {}`), header hay log: quét `abc`, `bad`, `<script>`, `ngườidùng`, `srv-abc`, `FORGED` (trừ một dòng đường dẫn mã hóa `%0d%0a`, xem QA-10), `FAKE` → 0. Không có `clientMessageId` trong body lỗi. Mutation M08a (log giá trị sai) bị bắt; M08b không bị bắt (G-1) |
| TC-41 | PASS | `a1` (TC-41-*) | `u-99991231235959999`, `u-00000101000000000`, `u-00010101000000000`, `29/2/2028`, `29/2/2000` → nhận, không 500; không kiểm độ lệch đồng hồ |
| TC-42 | PASS | `mvn-verify-3runs.txt` | `ApiEnvelopeTest`, `RegisterApiIntegrationTest`, `AcceptHeaderRealHttpTest`, `SecurityEnvelopeTest`, `ApiVersionRoutingTest`, `ArchUnit`, `ModuleBoundaryTest` xanh ×3 |
| TC-43 | PASS | `a2` (TC-43/44), `a5` | `Origin: http://localhost:3000` thiếu mã và mã sai → `400` dạng bao có `Access-Control-Allow-Origin: http://localhost:3000`, `Vary: Origin`, `Access-Control-Expose-Headers: X-Request-Id, X-Client-Message-Id`; cũng với `HEAD`. Mutation M19c/d/f bị bắt |
| TC-44 | PASS | `a2`, `a5` | `Origin: http://evil.example`, `null`, `http://localhost:3001`, `https://localhost:3000` → 400 dạng bao **không** có header CORS; không `Origin` → 400 như cũ, không `Vary`/CORS; preflight (TC-22) không đổi (200 + `Allow-Headers`). Mutation M19a (cho mọi origin) và M19b (`DefaultCorsProcessor`, 403 đè) bị bắt; M19e (CORS khi không có Origin) bị bắt |

## 3. Use cases
UC-1..UC-14 đều thể hiện qua các TC trên; không UC nào FAIL. Mẫu UC-12 (đứng trước 401): TC-37/38. UC-14 (CORS trên 400): TC-43/44. Không có mâu thuẫn giữa `test-cases.md` và `use-case.md` cần chọn nghĩa; một khác biệt nhỏ ghi ở D-1.

## 4. QA-NN của riêng QA (báo riêng, không đổi verdict)

| ID | Status | Evidence | Notes |
|---|---|---|---|
| QA-01 | PASS | `a1` | Tiền tố chỉ khác hoa/thường (`ANONYMOUS-…` vs `anonymous-…`) là hai mã khác nhau, cả hai hợp lệ; `grep` phân biệt hoa thường nên tìm log theo mã phải đúng hoa/thường |
| QA-02 | PASS | `a1` | Năm 0000, 0001, 9999, 29/2 năm nhuận (2000, 2028) nhận; 29/2/2027 từ chối |
| QA-03 | PASS | `log-scan-app1-summary.txt` | Rất nhiều request nhanh: 300 + 60 request 30 và 12 luồng; 0 lệch mã, 0 rò MDC |
| QA-04 | PASS | `a3` (cuối) | Client hủy giữa chừng (body thiếu, đóng kết nối sau 1 s; `curl -m 0.001`): ứng dụng không lỗi; request kế tiếp sạch MDC. Ghi nhận: ca body thiếu ra 401 qua error dispatch |
| QA-05 | PASS | `a2` | Đường dẫn 3000 ký tự: 401, dòng truy cập cắt ở 200 ký tự + `...` (dòng log 376 ký tự); 20000 ký tự: Tomcat 400 |
| QA-06 | PASS (ghi nhận) | `a2` | Mã phần trăm lạ (`%00`, `%ff`, `%zz`, `%c0%af`, `/%2e%2e/…`) bị **Tomcat** từ chối 400 HTML trước bộ lọc: không `X-Request-Id`, không dòng log (đúng như tài liệu). `%0d%0a` trong đường dẫn: tới bộ lọc; được ghi dạng mã hóa trong một dòng (an toàn) |
| QA-07 | PASS | `a1` | `HEAD /api/v1/x`: không mã → 400 (có `X-Request-Id`), có mã → 401 |
| QA-08 | PASS (ghi nhận) | `a2`, `a5` | Lỗi do container ném trước bộ lọc (header không có `:`, CR trần, NUL, ≥ ~99 header, đường dẫn mã hóa sai, `TRACE`/`FOO`) là 400 HTML không header tương quan: giới hạn đã tài liệu hóa |
| QA-09 | PASS (ghi nhận) | `a2`, `a5` | `Origin: http://localhost:3000/` (dấu `/` cuối) và `HTTP://LOCALHOST:3000` (hoa/thường khác) được `CorsConfiguration.checkOrigin` coi là được phép và **phản chiếu nguyên giá trị** ở cả nhánh 400 lẫn nhánh qua `CorsFilter` (cùng hành vi, nhất quán); trình duyệt không gửi các dạng đó. `…:3000:80` → 403. Hai header `Origin`: giá trị **đầu** quyết định (hợp lệ-trước = có CORS, lạ-trước = không), cùng với `CorsFilter` |
| QA-10 | **FAIL (P3)** | `qa-firewall-status-mismatch.txt`, `L1` dòng `GET /actuator;a=b/health -> 400`, `GET /api/v1/zzz%0d%0aFORGED_PATH_MARKER -> 400` | Request bị `StrictHttpFirewall` của Spring Security từ chối (đường dẫn có `;`, `%0d%0a`, …) với mã hợp lệ: **dòng truy cập ghi `400` nhưng client nhận `401`** (bộ lọc ghi status lúc chuỗi lọc trả về `sendError(400)`; container sau đó chạy error dispatch, `denyAll` đổi thành `401`). Trái UC-4/TC-14 ("đúng status"). Chỉ ảnh hưởng đường dẫn bất thường; không rò dữ liệu |
| QA-11 | PASS | `a5` | Keep-alive (một kết nối TCP, request 1 có mã, request 2 không mã) và pipelining qua `nc`: request 2 là `invalid-<uuid mới>`, không nhận mã request 1 |
| QA-12 | PASS | `a3b-db-down.txt`, `L1` | Dừng Postgres giữa chừng: 500 sau 30 s, `ERROR` + stack có hai mã; các `WARN` của `HikariPool` cũng mang hai mã; stack không chứa thông tin đăng nhập DB |
| QA-13 | PASS | `a5` | `Expect: 100-continue` không mã: `100` rồi `400`; chunked có mã → 201, không mã → 400; body 3 MB không mã → 400 ngay |
| QA-14 | PASS (ghi nhận) | `a1` | Khoảng trắng/tab ở **cuối** giá trị header được Tomcat cắt (OWS) nên `…016␠` được nhận và echo đã cắt; khoảng trắng **giữa** bị từ chối |
| QA-15 | PASS (ghi nhận) | `a1` | Client có thể gửi `invalid-<17 chữ số>` hoặc `system-<17 chữ số>` (hợp lệ theo ADR); không nhầm với mã tạm `invalid-<uuid>` vì khác hình dạng, nhưng `grep invalid-` sẽ lẫn cả hai |

## 5. Mutation (phá thử trên bản sao, ghi test nào đỏ)
43 lần chạy, 738 test mỗi lần, `qa-evidence/mutation-results.txt` (mỗi dòng: số lỗi và lớp test đỏ). **42 bị bắt, 1 không.**

| ID | Phá thử | Kết quả |
|---|---|---|
| M01 | bỏ `ThreadContext.remove` trong `finally` | bị bắt (39 lỗi: `CorrelationFilterTest`, `CorrelationHeadersHttpTest`) |
| M02 | đặt header phản hồi sau `chain.doFilter` | bị bắt (206 lỗi, gồm `AcceptHeaderRealHttpTest`) |
| M03 | bỏ kiểm ngày giờ lịch | bị bắt (14) |
| M04a/b | `STRICT` → `SMART` / `LENIENT` | bị bắt (5 / 14) |
| M05a/b/c | bỏ giới hạn độ dài / bỏ kiểm ký tự / `find` thay `matches` | bị bắt (2 / 9 / 9) |
| M06 | chấp nhận nhiều header | bị bắt (2) |
| M07 | dùng đường dẫn thô thay đường dẫn chuẩn hóa | bị bắt (1: chỉ `CorrelationFilterTest`) |
| M08a | ghi giá trị sai vào log | bị bắt (28) |
| **M08b** | **echo giá trị sai vào *header* phản hồi 400** | **KHÔNG bị bắt** (0 lỗi): không test nào quét mọi header phản hồi tìm giá trị sai (G-1). Qua `curl` thật, bản gốc không echo (đã đọc toàn bộ header của mọi phản hồi 400 trong `a1`/`a2`) |
| M09 | bỏ `SqlExceptionHelper` OFF | bị bắt (2) |
| M10 | bỏ `%encode{CRLF}` | bị bắt (1) |
| M11 / M11b | mẫu log không có mặc định `system` / `-` | bị bắt (1 / 1) |
| M12 | log cả query | bị bắt (2) |
| M13a / M13b | bỏ `exposedHeaders` / allowed header CORS | bị bắt (4 / 2) |
| M14 | ghi `requestId` vào metadata | bị bắt (5, gồm `RegistrationWriterTest`) |
| M15 | `@Order(0)` thấp hơn Spring Security | bị bắt (32) |
| M16 | thêm lại `spring-boot-starter-logging` | bị bắt (JVM kiểm thử chết, 0 test chạy) |
| M17 | controller không `extends BaseController` | bị bắt (`ControllerRulesTest`) |
| M18 | `@ApiVersion(7)` ngoài danh sách | bị bắt (`ControllerRulesTest`) |
| M19a | Phase 4: cho mọi origin trên 400 | bị bắt (2) |
| M19b | Phase 4: `DefaultCorsProcessor` (403 đè) | bị bắt (2) (lần đầu mutation không biên dịch, đã sửa và chạy lại) |
| M19c / d / e / f | bỏ `Vary` / bỏ `Expose-Headers` / CORS khi không `Origin` / không gọi `applyCors` | bị bắt (7 / 7 / 2 / 8) |
| M20 | health ở `INFO` | bị bắt (1) |
| M25 / M26 / M27 / M29 | `OPTIONS` bắt buộc mã / `/api` trần miễn mã / nhận `X-Request-Id` client / bỏ mã tạm `invalid-` | bị bắt (3 / 2 / 1 / 66) |
| MS1 | lớp `org.slf4j` trong `src/main` | bị bắt (`LoggingRulesTest` 1) |
| MC1..MC7 | (C) bỏ kiểm surrogate lẻ ở mật khẩu / bỏ `UnicodeText.strip` / chặn nhầm ZWJ / bỏ surrogate ở `fullName` / ZWJ mọi vị trí / bỏ chặn U+2028-2029 / `isSpace` chỉ `isWhitespace` | bị bắt (7 / 2 / 5 / 11 / 6 / 4 / 15) |

## 6. Phát hiện (đề nghị PM ghi nhận; không đổi verdict)
- **QA-10 (P3, lỗi):** log truy cập ghi sai status với request bị tường lửa Spring Security từ chối (`400` trong log, `401` client nhận). Gợi ý: ghi dòng truy cập sau khi error dispatch kết thúc (ví dụ lọc cả `DispatcherType.ERROR` hoặc dùng `AfterCompletion`), hoặc ghi chú giới hạn trong tài liệu.
- **G-1 (P3, khoảng trống test):** thêm assertion "không header nào của phản hồi 400 chứa giá trị sai" (M08b không bị bắt).
- **D-1 (P3, TC ↔ mã):** TC-18 mô tả "ERROR kèm stack trace" cho ví dụ role `CUSTOMER` bị xóa mềm; mã thực ghi `ERROR` **không** stack (+ `WARN` từ `GlobalExceptionHandler`), còn lỗi bất ngờ thật (DB sập) có stack. Nên sửa lời TC hoặc ghi stack ở `AuthRegistrationService`; hiện coi PASS theo ý "lỗi bất ngờ có ERROR kèm hai mã và 500 không lộ".
- **J-1 (P3):** ~13 hàm hỗ trợ test thiếu Javadoc (`setUp`, `tearDown`, `wipe`, `register`, `registerBody`, `accessLines`, `registeredMetadata`, nhà cung cấp tham số…) trong `CorrelationFilterTest`/`CorrelationHeadersHttpTest`, cùng constructor `private` của lớp tiện ích (`CorrelationKeys`, `RealHttp`, `TestClientMessageId`, `UnicodeText`).
- **Thông tin:** `/actuator;a=b/health` trả 401 thay vì 404/200 (hành vi sẵn có của Spring Security, ngoài phạm vi); phản chiếu `Origin` thô (dấu `/` cuối, hoa/thường) là hành vi chuẩn của Spring.

## 7. Hồi quy ticket 0029 (B) — verdict **PASS**
Không có `test-cases.md` của BA cho 0029; QA lập B-NN từ `0029-base-controller.md` và ADR 0016/0017.

| ID | Status | Evidence | Notes |
|---|---|---|---|
| B-01 | PASS | `b-regression-and-tc24.txt` | `POST /api/v1/auth/register` + mã hợp lệ → 201 đúng body (`id`, `roles: ["CUSTOMER"]`) |
| B-02 | PASS | `b-regression-and-tc24.txt` | `POST /api/v2/auth/register` → 401 `UNAUTHORIZED` dạng bao (phiên bản chưa hỗ trợ không bị mở) |
| B-03 | PASS | idem | `/auth/register` (không tiền tố) → 401 dạng bao |
| B-04 | PASS | idem | `/api/auth/register` → 401 dạng bao |
| B-05 | PASS | idem | `/api/v1/auth/register/` (dấu `/` cuối) và `/api/V1/auth/register` → 401 |
| B-06 | PASS | `mvn-verify-3runs.txt` | `ControllerRulesTest` 4/4 ×3 |
| B-07 | PASS | idem | `BaseControllerTest` 4/4 ×3 |
| B-08 | PASS | idem | `ApiVersionRoutingTest` 6/6 ×3 |
| B-09 | PASS | đọc mã | `BaseController`: setter `@Autowired` `protected`, `success`/`created`/`successNoData`, Javadoc nêu lý do; `ApiVersion`: `SUPPORTED_VERSIONS = {1}`, `DEFAULT_VERSION = 1`; `ApiPrefixConfig`: một tiền tố mỗi phiên bản, `versionOf` qua `AnnotatedElementUtils`; `AuthController extends BaseController` dùng `created(...)` |
| B-10 | PASS | `mut` (M17, M18) | Bỏ `extends BaseController` và `@ApiVersion(7)` đều làm `ControllerRulesTest` đỏ |
| B-11 | PASS | `mvn-verify-3runs.txt` | `RegisterApiIntegrationTest` 140/140 ×3 (HTTP thật) |
| B-12 | PASS | `mvn-verify-3runs.txt` | Lỗi chập chờn của 0029 (70 ca `AcceptHeaderRealHttpTest` "Proxy…403") **không tái hiện** trong 3 lần `clean verify` + 43 lần `test` của mutation (khoảng 45 lần chạy `AcceptHeaderRealHttpTest` 71/71 khi mutation không đụng tới nó, 0 lần "Proxy"/403 ngoài ý muốn) |

## 8. Ổn định test (`clean verify` ×3) và đánh giá làm cứng
- Lần 1/2/3: `Tests run: 738, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`, 46,2 / 45,7 / 45,8 s (`mvn-verify-3runs.txt`). `MapStructSetupTest` 1/1, `AcceptHeaderRealHttpTest` 71/71, `CorrelationHeadersHttpTest` 95/95 ở cả ba lần. Không lỗi chập chờn nào.
- Đọc `RealHttp`: luôn `127.0.0.1` tường minh, `HttpClient` `NO_PROXY`, và **báo lỗi rõ** (địa chỉ, cổng, status, header, body) khi phản hồi thiếu `X-Request-Id` (tức không do ứng dụng này trả); `application-test.yml` đặt `server.address: 127.0.0.1` (server chỉ nghe loopback IPv4, khớp địa chỉ client). `TestClientMessageId` sinh mã bằng đồng hồ UTC hệ thống (không đụng độ vì mỗi test không cần duy nhất; mã chỉ cần hợp lệ).
- **Đánh giá:** bịt đúng hai giả thuyết (tên `localhost` ra IPv6/tiến trình khác; proxy hệ thống/`ProxySelector` mặc định) và biến lỗi mơ hồ thành lỗi tự giải thích; **nguyên nhân gốc của sự cố "Proxy 403" chưa chứng minh** (không tái hiện được, khoảng 45 lần chạy xanh). Rủi ro còn lại: cổng ngẫu nhiên có thể va tiến trình khác chỉ khi bind thất bại (khi đó Spring báo lỗi rõ), nên rủi ro thấp. Khuyến nghị: giữ chẩn đoán, nếu tái diễn ghi ngay bản dump lỗi của `RealHttp`.

## 9. Not verified
- Đối chiếu từng kỳ vọng của test cũ trước/sau 0030 (TC-25/42 dựa vào 738 test xanh và việc đọc `RealHttp`/`TestClientMessageId`, không so với bản Git trước).
- Hành vi thật trong trình duyệt (CORS) và sau reverse proxy/HTTPS; profile `prod`; log JSON/ELK thật; `userId` vào MDC (chưa có xác thực).
- Dòng log lúc tắt ứng dụng (không có dòng nào ở mức mặc định).
- 404/405 của `/api/**` qua HTTP (không tới được vì `denyAll`; phủ bằng test đơn vị `GlobalExceptionHandlerTest`/MockMvc, chưa chạy riêng bằng `curl`).
- Tải lớn hơn 360 request và nhiều tiến trình ứng dụng.

## 10. Số liệu và dọn dẹp
- **TC-01..44: 44 passed / 0 failed / 0 blocked.** B-01..12: 12/0/0. C (TC-61..63): 3/0/0. QA-NN: 14 passed (kể cả ghi nhận) / 1 failed (QA-10, P3).
- Container `qa-pg-0030` đã xóa; cổng 8081 và 55441 trống; không còn tiến trình `spring-boot:run`/`ShopSphereApplication`/`mutate.py` (`cleanup.txt`).
- Cây `backend/` không đổi do QA: băm nội dung (bỏ `target/`, `.idea/`, `.git/`, 171 file) trước và sau đều `ea051833a716bba3ed644214eb6ce239a39179e9`; `clean verify`/`spring-boot:run` chỉ tạo lại `target/`.
- Evidence (`qa-evidence/`): `a1-curl-main.txt`, `a2-curl-crlf-cors.txt`, `a3-409-500-parallel.txt`, `a3b-db-down.txt`, `a5-misc-http.txt`, `b-regression-and-tc24.txt`, `c-tc61-63-curl.txt`, `c-tc61-63-psql.txt`, `tc01-dependency-tree.txt`, `tc15-tc28-info-level.txt`, `tc28-warn-level.txt`, `tc34-tc35-grep.txt`, `qa-firewall-status-mismatch.txt`, `log-scan-app{1,4,5}-summary.txt`, `log-sensitive-scan-app{1,4}.txt`, `javadoc-scan-*.txt`, `grep-slf4j-srv.txt`, `mvn-verify-3runs.txt`, `mutation-results.txt`, `cleanup.txt`, và log ứng dụng `app{1,2,4,5}-*.log` (đã bỏ phần stack trace dài của `app1`). Mật khẩu/email/SĐT trong evidence là dữ liệu thử; không có `Authorization`/token/cookie.
