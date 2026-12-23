# Use cases — API foundation (dạng bao, ErrorCode, `/api/v1`, BCrypt, MapStruct, V4)

**Ticket:** [backlog/0027-api-foundation-envelope-errorcode.md](../../backlog/0027-api-foundation-envelope-errorcode.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-23

## Summary
Ticket này đặt hạ tầng dùng chung cho mọi API về sau: một dạng bao response thống nhất cho cả thành công lẫn lỗi, danh mục mã lỗi `ErrorCode`, tiền tố `/api/v1`, JSON chặt, băm mật khẩu BCrypt, MapStruct, và thay đổi schema để username/email không bao giờ được tái dùng. **Không có endpoint nghiệp vụ**; "người dùng" của ticket là các lát sau (đăng ký, đăng nhập...) và frontend sẽ đọc dạng bao này.

## Actors
- **Client (frontend/curl):** gọi API dưới `/api/v1`, đọc dạng bao và `error.code`.
- **Lập trình viên lát sau:** viết controller/service dùng `ApiResponse`, `ApiException(ErrorCode)`, `PasswordEncoder`, mapper.
- **Spring Security / MVC:** tầng sinh lỗi 401/403 và lỗi framework.

## Use cases

### UC-1 — Schema không tái dùng username/email
- **Actor:** DB (Flyway) · **Preconditions:** V1-V3 đã áp · **Trigger:** khởi động ứng dụng áp `V4`.
- **Main flow:** 1. Xóa hai unique index có điều kiện. 2. Tạo lại cùng tên, không điều kiện `WHERE`. 3. Đổi `username` sang `varchar(50)`.
- **Alternative / error flows:** DB đã có dữ liệu trùng `lower(...)` hoặc username dài hơn 50 → migration thất bại (câu SELECT kiểm trước nằm trong comment của V4).
- **Postconditions:** chèn username/email trùng (không phân biệt hoa/thường) với bản ghi đã xóa mềm bị từ chối đúng tên chỉ mục; username 51 ký tự bị từ chối.
- **Business rules:** chỉ áp cho `users.username`, `users.email`; các unique có điều kiện khác giữ nguyên; V2/V3 không sửa.

```mermaid
flowchart TD
  A[Khởi động, Flyway] --> B[V4: DROP 2 index có WHERE]
  B --> C[CREATE UNIQUE INDEX cùng tên, không WHERE]
  C --> D[ALTER username varchar 50]
  D --> E{Chèn user trùng lower username/email kể cả đã xóa mềm?}
  E -- có --> F[DB từ chối: ux_users_username_lower / ux_users_email_lower]
  E -- không --> G[Chèn thành công]
```

### UC-2 — Danh mục mã lỗi `ErrorCode`
- **Actor:** lập trình viên lát sau · **Trigger:** cần báo lỗi nghiệp vụ.
- **Main flow:** 1. Chọn một giá trị `ErrorCode`. 2. Ném `new ApiException(ErrorCode.X[, details])`. 3. `GlobalExceptionHandler` đổi thành body lỗi.
- **Business rules:** mã chuỗi trùng tên enum và không đổi; thông điệp tiếng Việt, không chứa giá trị người dùng đã nhập; 10 mã tối thiểu (xem api-design).

### UC-3 — Mọi response đi qua dạng bao
- **Actor:** client · **Trigger:** gọi bất kỳ endpoint dưới `/api/v1`.
- **Main flow (thành công):** controller trả `ApiResponse.success(data)` → `{success:true, data, timestamp}`.
- **Alternative flows (lỗi):** `ApiException` → status theo `ErrorCode`; validation → 400 `VALIDATION_ERROR` với `details` trường → thông điệp; JSON sai hoặc trường lạ → 400 `VALIDATION_ERROR`; sai method → 405; sai Content-Type → 415; không có đường dẫn → 404; ngoại lệ khác → 500 `INTERNAL_SERVER_ERROR` ghi log, không lộ nội bộ.
- **Postconditions:** body lỗi luôn `{success:false, error:{code,message,details}, timestamp}`, không có khóa `data`; thành công không có khóa `error`.

```mermaid
flowchart TD
  R[Request /api/v1/...] --> S{Qua Spring Security?}
  S -- chưa đăng nhập --> U[401 UNAUTHORIZED, bao lỗi]
  S -- thiếu quyền --> F[403 FORBIDDEN, bao lỗi]
  S -- qua --> M{MVC xử lý}
  M -- đọc body/chọn handler lỗi --> E1[400 / 404 / 405 / 415, bao lỗi]
  M -- validation sai --> E2[400 VALIDATION_ERROR + details]
  M -- ApiException --> E3[status theo ErrorCode, bao lỗi]
  M -- ngoại lệ khác --> E4[log error; 500 INTERNAL_SERVER_ERROR]
  M -- thành công --> OK[200/201 success + data + timestamp]
```

### UC-4 — Bảo mật chặn mặc định
- **Actor:** client chưa đăng nhập hoặc thiếu quyền · **Main flow:** mọi đường dẫn ngoài `/actuator/health` vẫn `denyAll`; chưa đăng nhập → 401, đã đăng nhập → 403, cùng dạng bao. Đăng ký sẽ mở ở ticket 0028.

### UC-5 — Tiền tố `/api/v1`
- Controller khai báo đường dẫn không tiền tố, `ApiPrefixConfig` thêm `/api/v1`; `/api/...` cũ không có endpoint; `/actuator/health` không đổi và không bao; CORS vẫn áp cho `/api/**`.

### UC-6 — Thời gian ISO-8601 UTC
- Mọi `Instant` (trong `data` và `timestamp`) ra dạng `2026-12-23T03:04:05.678Z` (không phải số epoch). `timestamp` lấy từ `Clock` để test thay được.

### UC-7 — Băm mật khẩu BCrypt
- Bean `PasswordEncoder` BCrypt, strength từ `app.security.bcrypt-strength` (mặc định 10, profile test 4); hash 60 ký tự, có salt (cùng mật khẩu ra hash khác nhau), không có tiền tố `{id}`. Giới hạn 72 byte do lát đăng ký kiểm.

### UC-8 — MapStruct sẵn sàng
- Dependency + processor cùng Lombok (`lombok-mapstruct-binding`), mặc định `componentModel=spring`; package `mapper` của module là nội bộ (`ModuleBoundaryTest` chặn module khác truy cập).

### UC-9 — Sự kiện `USER_REGISTERED`
- `SecurityEventType.REGISTERED` đổi tên `USER_REGISTERED` (vẫn 22 giá trị, DB không check `event_type`).

### UC-10 — Không hard-delete user
- ArchUnit cấm mọi lớp gọi `UserRepository.delete*` và cấm khai báo `delete*` trong `UserRepository`; xóa user chỉ bằng xóa mềm.

## Non-functional notes
- Bảo mật: thông điệp lỗi không phản chiếu giá trị đầu vào; 500 không lộ stack trace; BCrypt có salt; không log mật khẩu.
- Hiệu năng: strength 10 mặc định (cân bằng); test hạ còn 4 cho nhanh.

## Assumptions & open questions
- Assumption: lỗi 4xx của framework không có `ErrorCode` riêng (ví dụ 406) quy về `VALIDATION_ERROR` giữ nguyên status; 5xx quy về `INTERNAL_SERVER_ERROR`.
- Assumption: `AccessDeniedException` ném trong controller (`@PreAuthorize`) được advice đổi thành 401 nếu chưa đăng nhập, 403 nếu đã đăng nhập.
- Open: chưa có `.env.example` cho `BCRYPT_STRENGTH` (ngoài phạm vi; biến môi trường tùy chọn, mặc định 10).
- Open: quy tắc ArchUnit chỉ bắt lời gọi có kiểu tĩnh là `UserRepository`; gọi qua biến kiểu `JpaRepository<User,...>` hay `@Query` xóa tự viết không bị bắt (cần review).

## Out of scope
Endpoint đăng ký, validator username/email, JWT, filter xác thực, `.env.example`, frontend.

## Related
- [api-design-java-api.md](api-design-java-api.md) · [test-cases.md](test-cases.md) · [ADR 0015](../../decisions/0015-register-api-contract-and-api-conventions.md) · [ADR 0010](../../decisions/0010-reconcile-coding-conventions.md) · [ADR 0013](../../decisions/0013-identity-security-principles.md)
