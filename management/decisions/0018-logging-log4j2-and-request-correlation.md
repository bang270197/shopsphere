# ADR 0018: Log bằng Log4j2 (`@Log4j2`) và mã tương quan request (`requestId`, `clientMessageId`)

**Status:** Accepted
**Date:** 2026-12-23
**Owner:** <the Owner>
**Thay một phần:** [ADR 0010](0010-reconcile-coding-conventions.md) (quy ước log `@Slf4j` và Logback mặc định).

## Context

Backend chưa có cơ chế log: chỉ vài dòng `log.error`/`log.info` lẻ tẻ qua SLF4J với Logback mặc định, không có log truy cập, không có mã để lần theo một request, và Hibernate ghi giá trị username/email vào log khi hai request tranh nhau. Owner yêu cầu log đầy đủ nhưng không quá nhiều, dùng `@Log4j2`, và thêm một trường `clientMessageId` do client gửi để tra log về sau (2026-12-23).

## Decision

### Thư viện
- Dùng **Log4j2** làm backend log của Spring Boot (`spring-boot-starter-log4j2`, loại `spring-boot-starter-logging` khỏi mọi starter) và **`@Log4j2` của Lombok** trong code. Không còn phụ thuộc Logback trong classpath.
- Cấu hình `log4j2-spring.xml`: ghi ra **console** (Docker thu thập), thời gian UTC, mỗi dòng có `requestId` và `clientMessageId` lấy từ MDC. Mức log đặt qua `logging.level.*` trong `application.yml`. Dạng JSON cho production để lại sau.
- Logger `org.hibernate.engine.jdbc.spi.SqlExceptionHelper` tắt (OFF) vì nó ghi `Detail: Key (...)=(<username/email>)` vào log; lỗi vẫn được xử lý và trả lỗi nghiệp vụ như cũ.

### Mã tương quan (áp dụng cho mọi endpoint)
- **`requestId`:** UUID do server sinh cho **mọi** request; header `X-Request-Id` từ client bị bỏ qua.
- **`clientMessageId` bắt buộc và luôn do client sinh** (Owner quyết 2026-12-23), gửi qua header **`X-Client-Message-Id`**, định dạng **`<tiền tố>-<yyyyMMddHHmmssSSS>`**:
  - `<tiền tố>` là **`username`** của người đang đăng nhập (chỉ gồm `A-Za-z0-9_.`, 1–50 ký tự, nên không chứa `-` và dấu `-` tách tiền tố khỏi thời gian không nhập nhằng) hoặc **`anonymous`** khi chưa đăng nhập (đăng ký, đăng nhập).
  - Phần thời gian là **17 chữ số theo UTC** (`yyyyMMddHHmmssSSS`, ví dụ `20261223071904105`) và phải là ngày giờ hợp lệ theo lịch.
  - Ví dụ: `customer01-20261223071904105`, `anonymous-20261223071904105`. Regex: `[A-Za-z0-9_.]{1,50}-[0-9]{17}`.
- **Áp dụng cho mọi request vào `/api/**` (trừ `OPTIONS` preflight).** Thiếu header, gửi nhiều header, hoặc sai định dạng thì server trả **`400` `CLIENT_MESSAGE_ID_INVALID`** đúng dạng bao (ADR 0015), **không** xử lý nghiệp vụ và **không bao giờ in lại giá trị sai** vào log hay phản hồi. Phản hồi này vẫn có `X-Request-Id`. Bộ lọc chạy trước Spring Security nên kiểm này đứng **trước** 401/403 (request thiếu mã tới endpoint cần đăng nhập nhận 400 trước 401).
- **Server không bao giờ sinh thay `clientMessageId`** (bỏ phương án `srv-...`). Dòng log của chính request bị từ chối mang mã tạm `invalid-<requestId>` chỉ để dòng đó không trống, không dùng để tìm theo người dùng.
- **Ngoài phạm vi bắt buộc:** `/actuator/**` và preflight không cần mã: nếu client gửi mã hợp lệ thì dùng, nếu không thì MDC không có `clientMessageId` và mẫu log hiển thị mặc định `system` (như dòng khởi động hoặc luồng không có request).
- **Mọi dòng log trong phạm vi một request đều có `clientMessageId` khác rỗng** (mã client, hoặc `invalid-<requestId>` cho request bị từ chối) cùng `requestId`; ngoài request hiển thị `[-] [system]`. Header phản hồi `X-Request-Id` luôn có; `X-Client-Message-Id` được echo khi hợp lệ. MDC không tự truyền sang luồng khác: khi thêm `@Async`/executor phải truyền MDC (quy tắc ghi trong `coding-conventions.md`). CORS cho phép client gửi `X-Client-Message-Id` và đọc hai header phản hồi.
- `requestId` là mã duy nhất cho từng lần gọi; cùng một `clientMessageId` có thể ứng với nhiều lần gọi (ví dụ tự thử lại).
- Dạng bao `ApiResponse` **không đổi** (ADR 0015), chỉ có thêm mã lỗi mới `CLIENT_MESSAGE_ID_INVALID`; mã tương quan đi qua header, không vào body thành công.
- Sự kiện đăng ký (`USER_REGISTERED`) luôn ghi `clientMessageId` của request vào `metadata` để truy ngược audit về log; không ghi `requestId`.

### Về `username` trong mã (Owner quyết, khác khuyến nghị ban đầu của PM)
PM từng khuyến nghị không nhúng `username` (dữ liệu định danh đi vào mọi dòng log và header, client có thể giả mạo). Owner quyết dùng `username` làm tiền tố để tìm log theo người dùng trong ELK. Hệ quả cần chấp nhận và giữ:
- `username` nằm trong mọi dòng log, header phản hồi và ELK: **quyền truy cập và thời gian lưu log phải được kiểm soát như dữ liệu cá nhân** (việc của `ops` khi dựng ELK).
- Server **không tin** tiền tố: client có thể gửi tiền tố của người khác. Muốn lọc log theo người dùng **đáng tin**, dùng `userId` do server đặt vào MDC từ token (làm cùng lát đăng nhập và xác thực), còn `clientMessageId` dùng để lần theo một thao tác.
- Request đăng ký và đăng nhập dùng tiền tố `anonymous`, không dùng chữ người dùng đang gõ trong ô username (chưa được kiểm hợp lệ).
- Khi dùng ELK, `requestId`, `clientMessageId` (và `userId`) nên là các trường có cấu trúc riêng; định dạng log JSON cho production là việc của `ops`.

### Nội dung log (vừa đủ)
- **Log truy cập:** một dòng `INFO` ở cuối mỗi request: method, đường dẫn (không ghi query), status, thời gian xử lý (ms). Probe `/actuator/health` ghi ở `DEBUG`. Bộ lọc chạy **trước** Spring Security nên 401/403 cũng có log.
- **Nghiệp vụ:** `INFO` cho sự kiện chính (ví dụ đăng ký thành công kèm `userId`); `WARN` cho lỗi nghiệp vụ (chỉ mã lỗi, tên trường sai); `ERROR` kèm stack cho lỗi bất ngờ.
- **Không bao giờ ghi:** mật khẩu, hash, token, bí mật, giá trị query, body request/response, email, số điện thoại, họ tên; dùng `userId` khi cần nhận diện.
- Code trong `com.shopsphere` không dùng `org.slf4j` trực tiếp (ArchUnit).

## Alternatives considered

- **Giữ Logback + `@Slf4j`:** không đổi phụ thuộc, nhưng Owner muốn `@Log4j2` và đã dùng Log4j2 trong dự án tham khảo.
- **Log4j2 làm backend nhưng code vẫn `@Slf4j`:** dễ đổi thư viện sau này, nhưng không đúng ý muốn thấy `@Log4j2`.
- **Server sinh thay khi client không gửi (phương án `srv-...`, đã làm rồi bỏ):** log luôn có mã nhưng không bảo đảm mọi mã do client sinh, trái ý Owner.
- **`clientMessageId` trong body JSON:** chỉ dùng được cho `POST`/`PUT`, còn header dùng được cho mọi method và lọc được trước khi vào controller.
- **Trả `requestId` trong body lỗi:** tiện cho người dùng báo lỗi nhưng đổi hợp đồng của mọi phản hồi; để header làm đường chính.

## Consequences

- Frontend phải sinh `clientMessageId` đúng định dạng cho **mọi** lần gọi `/api/**` (kể cả công cụ như `curl` và test); thiếu thì 400. Phải đổi mọi chỗ đang dùng `@Slf4j`/SLF4J sang `@Log4j2`, và các test đang bắt log bằng Logback phải đổi sang appender của Log4j2.
- Hợp đồng chung có thêm hai header (`X-Client-Message-Id` vào, `X-Request-Id` và `X-Client-Message-Id` ra) và CORS phải mở chúng; frontend sinh `clientMessageId` cho mỗi lần gọi khi nối backend thật.
- Cần theo dõi: lỗi bất ngờ vẫn có thể ghi thông điệp ngoại lệ chứa dữ liệu; mọi `ERROR` phải lọc dữ liệu cá nhân trước khi ghi.
- Việc xoay vòng file log và gom log tập trung thuộc hạ tầng (`ops`), chưa làm.
