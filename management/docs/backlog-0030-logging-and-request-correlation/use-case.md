# Use cases — Log4j2 và mã tương quan request (`requestId`, `X-Client-Message-Id`)

**Ticket:** [backlog/0030-logging-and-request-correlation.md](../../backlog/0030-logging-and-request-correlation.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-23
**Căn cứ:** [ADR 0018](../../decisions/0018-logging-log4j2-and-request-correlation.md) · **Test cases:** [test-cases.md](test-cases.md) · **API design:** [api-design-java-api.md](api-design-java-api.md)

## Summary
Backend ghi log bằng Log4j2 (`@Log4j2`), mỗi dòng log mang `requestId` do server sinh và `clientMessageId` **do client sinh và bắt buộc** với `/api/**` theo `<username|anonymous>-<yyyyMMddHHmmssSSS UTC>` (Phase 3, thay `srv-<requestId>` của Phase 2), nhờ đó người vận hành lần theo một request từ phản hồi tới log tới bản ghi audit và tìm theo người dùng/thời điểm trong ELK. Mã thiếu hoặc sai bị từ chối `400` trước cả xác thực. Mỗi request có đúng một dòng log truy cập, log nghiệp vụ vừa đủ và không bao giờ chứa dữ liệu nhạy cảm. Không đổi body của phản hồi thành công; thêm hai header chung và một mã lỗi mới.

## Actors
- **Client** (web storefront, ứng dụng khác, `curl`): **sinh và gửi** `X-Client-Message-Id` (bắt buộc với `/api/**`), nhận `X-Request-Id` (luôn có) và `X-Client-Message-Id` (echo khi hợp lệ).
- **Người vận hành / developer:** đọc log console (Docker thu thập) và tra theo mã.
- **Kẻ tấn công:** thử chèn dòng log giả hoặc làm rò rỉ dữ liệu qua giá trị header, query hay lỗi DB.
- **`qa`:** kiểm các hành vi trên bằng request thật và đọc log.

## Use cases

### UC-1 — Ghi log bằng Log4j2
- **Actor:** developer · **Trigger:** khởi động ứng dụng / viết code mới.
- **Main flow:** 1. Classpath chỉ có Log4j2 (Logback bị loại khỏi mọi starter). 2. `log4j2-spring.xml` in ra console: thời gian UTC ISO-8601 có `Z`, mức, `[requestId]`, `[clientMessageId]`, logger, thông điệp; ngoài request hiển thị `[-] [system]`. 3. Code dùng `@Log4j2`; ArchUnit cấm `org.slf4j` trong `com.shopsphere..`.
- **Business rules:** mức mặc định `com.shopsphere=INFO`, còn lại `WARN`; đổi bằng `logging.level.*`; `SqlExceptionHelper` = OFF; CR/LF trong thông điệp bị mã hóa.

### UC-2 — Gán và trả mã tương quan
- **Actor:** client · **Trigger:** mọi request tới ứng dụng.
- **Main flow:** 1. `CorrelationFilter` sinh `requestId` (UUID). 2. Với request `/api/**` (trừ `OPTIONS`): có đúng một `X-Client-Message-Id` khớp `[A-Za-z0-9_.]{1,50}-[0-9]{17}` và 17 chữ số là ngày giờ UTC hợp lệ theo lịch thì dùng làm `clientMessageId`. 3. Đặt MDC và header phản hồi **trước** khi chạy chuỗi lọc. 4. Sau request dọn MDC trong `finally`.
- **Alternative flows:** mã thiếu, hai header cùng tên, hoặc sai (xem UC-12) → `400`. `X-Request-Id` do client gửi → bỏ qua. `/actuator/**` và `OPTIONS`: không bắt buộc; có mã hợp lệ thì dùng, ngược lại MDC không có mã.
- **Postconditions:** request hợp lệ: phản hồi có `X-Request-Id` **và** `X-Client-Message-Id` (echo đúng); MDC `clientMessageId` khác rỗng trong request `/api/**`.
- **Business rules:** server không bao giờ sinh thay `clientMessageId`; tiền tố là `username` (đã đăng nhập) hoặc `anonymous` (chưa đăng nhập, đăng ký, đăng nhập) và **không phải danh tính** (server không tin tiền tố); MDC không rò rỉ giữa request/luồng.

```mermaid
flowchart TD
  A[Request tới] --> B[Sinh requestId UUID, MDC requestId, header X-Request-Id]
  B --> R{/api/** và không phải OPTIONS?}
  R -- không: /actuator, OPTIONS --> O{Có đúng 1 mã hợp lệ?}
  O -- có --> F
  O -- không --> N[MDC không có clientMessageId, mẫu log hiện system]
  R -- có --> C{Có đúng 1 header?}
  C -- không có hoặc nhiều --> X[400 CLIENT_MESSAGE_ID_INVALID]
  C -- có 1 --> D{Khớp regex tiền tố-17 chữ số?}
  D -- không --> X
  D -- có --> T{17 chữ số là ngày giờ hợp lệ theo lịch?}
  T -- không --> X
  T -- có --> F[clientMessageId = giá trị client: MDC, header phản hồi, request attribute]
  X --> W[MDC invalid-requestId; WARN lý do + độ dài, không kèm giá trị; ghi 400 dạng bao; không chạy chuỗi lọc]
  F --> H[Chạy chuỗi lọc: bảo mật, MVC]
  N --> H
  H --> I[Log truy cập, dọn MDC trong finally]
  W --> I
```

### UC-3 — Phản hồi lỗi cũng có mã tương quan
- **Actor:** client · **Trigger:** request bị 400/401/403/404/405/409/415/500 (kể cả lỗi của Spring Security, kể cả `Accept` lạ).
- **Main flow:** header đã được đặt trước chuỗi lọc nên mọi phản hồi lỗi của request hợp lệ có `X-Request-Id` và `X-Client-Message-Id`; riêng `400 CLIENT_MESSAGE_ID_INVALID` chỉ có `X-Request-Id`. Body vẫn là dạng bao ADR 0015, không đổi.

### UC-4 — Log truy cập
- **Actor:** vận hành · **Main flow:** cuối mỗi request, một dòng `INFO`: method, đường dẫn **không có query**, status, thời gian ms (kèm hai mã qua MDC). `/actuator/health` ở `DEBUG`. Chạy trước Spring Security nên 401/403 cũng có dòng.
- **Business rules:** không ghi query, header, body; đường dẫn dài hơn 200 ký tự bị cắt.

### UC-5 — Log nghiệp vụ vừa đủ
- **Main flow:** `INFO` đăng ký thành công chỉ có `userId`; `WARN` lỗi nghiệp vụ (mã lỗi và HTTP status) và lỗi validation (chỉ tên trường); `ERROR` kèm stack cho lỗi bất ngờ (client nhận 500 không lộ chi tiết).

### UC-6 — Không lộ dữ liệu nhạy cảm trong log
- **Main flow:** không ghi mật khẩu, hash, token, email, SĐT, họ tên, query, body. Khi hai request đăng ký tranh nhau cùng username, Hibernate không ghi `Detail: Key (...)=(<giá trị>)` (logger `SqlExceptionHelper` tắt); kết quả vẫn 1×201 và 9×409.

### UC-7 — CORS cho hai header
- **Main flow:** preflight từ origin được phép với `Access-Control-Request-Headers: x-client-message-id` được chấp nhận; phản hồi thật có `Access-Control-Expose-Headers: X-Request-Id, X-Client-Message-Id`; origin lạ vẫn bị từ chối (403).

### UC-14 — CORS trên phản hồi 400 do mã sai (Phase 4)
- **Actor:** trình duyệt từ origin được phép (ví dụ `http://localhost:3000`) gọi `/api/**` mà quên hoặc gửi sai `X-Client-Message-Id`.
- **Main flow:** bộ lọc từ chối `400 CLIENT_MESSAGE_ID_INVALID` và, vì `Origin` được phép theo cấu hình CORS hiện có, thêm `Access-Control-Allow-Origin: <origin>`, `Vary: Origin`, `Access-Control-Expose-Headers: X-Request-Id, X-Client-Message-Id`; trình duyệt đọc được body lỗi.
- **Alternative flows:** origin lạ → 400 dạng bao không có header CORS (trình duyệt chặn đọc, đúng ý đồ); không có `Origin` → 400 như cũ. Preflight và cấu hình CORS không đổi.

```mermaid
flowchart TD
  A[Request /api/** thiếu hoặc sai mã] --> B{Có header Origin?}
  B -- không --> R[400 như cũ]
  B -- có --> C{Origin được phép theo cấu hình CORS?}
  C -- không --> R
  C -- có --> D[400 + Allow-Origin, Vary: Origin, Expose-Headers]
```

### UC-8 — Truy ngược audit về log
- **Main flow:** `metadata` của `USER_REGISTERED` luôn có `clientMessageId` của request: `{"role":"CUSTOMER","clientMessageId":"anonymous-20261223071904105"}`; không bao giờ có `requestId`. Request thiếu/sai mã bị từ chối trước nghiệp vụ nên không tạo user và không tạo sự kiện.

### UC-9 — Không phá hành vi cũ
- Toàn bộ test cũ giữ xanh; chỉ phần bắt log Logback đổi sang appender Log4j2. `Accept` lạ vẫn ra đúng dạng bao.

### UC-11 — Mọi dòng log có `clientMessageId` và tra log theo mã
- **Actor:** người vận hành · **Trigger:** nhận báo lỗi kèm `X-Client-Message-Id` (hoặc `X-Request-Id` đọc từ phản hồi).
- **Main flow:** 1. `grep '\[<mã>\]' app.log` ra mọi dòng của request: truy cập, nghiệp vụ, `WARN`/`ERROR` của `GlobalExceptionHandler`, cảnh báo của bộ lọc. 2. Cùng một mã gắn nhiều lần gọi (tự thử lại) thì phân biệt bằng `requestId`. 3. Trong ELK lọc theo `clientMessageId` (tách `clientPrefix` và `clientTime`).
- **Alternative flows:** dòng ngoài request (khởi động, tắt, luồng nền chưa truyền MDC, `/actuator`, preflight không mã) hiển thị `[-] [system]` hoặc `[requestId] [system]`; request bị từ chối vì mã sai mang mã tạm `invalid-<requestId>` (tìm bằng `X-Request-Id`).
- **Business rules:** không dòng nào trong request `/api/**` có `clientMessageId` rỗng; mỗi dòng của một request mang cùng cặp (`requestId`, `clientMessageId`); thêm `@Async`/executor phải truyền MDC (`coding-conventions.md`); tiền tố không đáng tin, lọc đáng tin cần `userId` (lát sau).

### UC-12 — Mã bắt buộc, do client sinh, đúng định dạng (Phase 3)
- **Actor:** client (frontend, `curl`, test) · **Trigger:** mọi request `/api/**` trừ `OPTIONS`.
- **Main flow:** 1. Client sinh `<username|anonymous>-<yyyyMMddHHmmssSSS UTC>` cho mỗi lần gọi (JavaScript: `` `${username ?? 'anonymous'}-${new Date().toISOString().replace(/\D/g,'').slice(0,17)}` ``; shell: `anonymous-$(date -u +%Y%m%d%H%M%S%3N)` trên GNU date). 2. Gửi trong header `X-Client-Message-Id`. 3. Server kiểm và xử lý như UC-2.
- **Alternative flows:** thiếu, hai header, sai định dạng, ngày giờ sai lịch (tháng 13, ngày 32, 30/2, 29/2 không nhuận, giờ 24-25...) → `400` `CLIENT_MESSAGE_ID_INVALID` dạng bao, không chạy bảo mật và nghiệp vụ (đứng **trước** 401/403), phản hồi chỉ có `X-Request-Id`; log có đúng một cảnh báo nêu lý do và độ dài (không in giá trị sai) và một dòng truy cập, đều mang `invalid-<requestId>`.
- **Business rules:** giá trị sai không bao giờ vào log, body hay header; năm nhận `0000`-`9999`, không kiểm độ lệch đồng hồ; `/actuator/**` và preflight không bắt buộc.

### UC-13 — Không phá hành vi cũ khi thêm header bắt buộc (Phase 3)
- **Main flow:** mọi test gọi `/api/**` gửi mã hợp lệ qua một trợ giúp dùng chung (`TestClientMessageId`, `RealHttp`); không đổi kỳ vọng nào khác (ngoại lệ ghi trong `api-design-java-api.md`, TC-25).

### UC-10 — Cấu hình mức log và tài liệu
- Đổi `logging.level.com.shopsphere` bằng biến môi trường hoặc profile; ở `WARN` không còn dòng truy cập. `coding-conventions.md`, `01-overview.md` và `backend/README.md` mô tả quy ước và cách tra log.

## Non-functional notes
- **Bảo mật:** giá trị header là dữ liệu không tin cậy: validate bằng danh sách ký tự cho phép, không bao giờ in giá trị sai, mã hóa CR/LF trong thông điệp (chống chèn dòng log giả).
- **Hiệu năng:** thêm một UUID, một lần duyệt header, một dòng log mỗi request.
- **Quan sát:** lỗi bất ngờ vẫn có thể ghi thông điệp exception chứa dữ liệu (ADR 0018, mục "Cần theo dõi"): lọc trước khi ghi ở các lát sau.

## Assumptions & open questions
- Assumption: metadata của `USER_REGISTERED` ghi `system` nếu ngữ cảnh không đi qua bộ lọc (chỉ xảy ra khi dựng `ClientContext` ngoài request, ví dụ test); đường thật luôn có mã.
- Assumption: hai header `X-Client-Message-Id` trong một request bị từ chối (không đoán giá trị nào đúng), kèm một cảnh báo.
- Assumption: dòng header sai cú pháp giao thức (không có `:`) bị Tomcat từ chối `400` bằng HTML trước bộ lọc nên không có header tương quan; CR/LF tách thành header riêng hoặc gập dòng tới bộ lọc dưới dạng giá trị thường và bị từ chối theo định dạng.
- Đã xử lý ở Phase 4 (UC-14): phản hồi 400 do mã sai có header CORS cho origin được phép.
- Open: gom log tập trung, JSON log và xoay vòng file thuộc `ops`; `userId` vào MDC làm cùng lát xác thực.

## Out of scope
Log JSON/ELK, ghi file và xoay vòng, tracing phân tán (OpenTelemetry), đổi dạng bao `ApiResponse`, log body, frontend.

## Related
- API design: [api-design-java-api.md](api-design-java-api.md) · Ticket: [0030](../../backlog/0030-logging-and-request-correlation.md) · ADR: [0018](../../decisions/0018-logging-log4j2-and-request-correlation.md), [0015](../../decisions/0015-register-api-contract-and-api-conventions.md)
