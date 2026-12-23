# Test cases — API foundation (ticket 0027)

**Ticket:** [backlog/0027-api-foundation-envelope-errorcode.md](../../backlog/0027-api-foundation-envelope-errorcode.md) · **Source:** BA · **Date:** 2026-12-23
**Căn cứ:** [ADR 0015](../../decisions/0015-register-api-contract-and-api-conventions.md), [ADR 0010](../../decisions/0010-reconcile-coding-conventions.md). Các TC này **thay** mọi TC cũ (0024–0026) nói "tái dùng được username/email sau xóa mềm", "`REGISTERED`", "`/api/...`", body lỗi phẳng, `VALIDATION_FAILED`/`INTERNAL_ERROR` khi mâu thuẫn.

## Scope
Hạ tầng dùng chung: migration `V4`, `ErrorCode`, dạng bao `ApiResponse`, `/api/v1`, JSON chặt, `PasswordEncoder`, MapStruct, đổi tên `USER_REGISTERED`, quy tắc ArchUnit. Chưa có endpoint nghiệp vụ nên kiểm bằng: SQL (`psql`) trên Postgres thật, `curl` vào ứng dụng thật, test tự động (controller **chỉ có trong test** để chứng minh dạng bao).

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 Schema | DB mới, Flyway V1–V4 | `flyway_schema_history` và checksum V2/V3 | V1–V4 thành công; V2 và V3 không đổi so với đã commit |
| TC-02 | P0 | UC-1 | Như trên | Chỉ mục trên `identity.users` | `ux_users_username_lower` và `ux_users_email_lower` là unique trên `lower(...)` và **không** có `WHERE`; các partial unique của `roles`, `permissions`, `user_roles`, `role_permissions` không đổi |
| TC-03 | P0 | UC-1 | Có user `Customer01`, `a@x.com` đã `deleted_at` có giá trị | Chèn username `customer01`; chèn email `A@X.COM` | Cả hai bị từ chối bởi đúng tên chỉ mục (không tái dùng sau xóa mềm, không phân biệt hoa/thường) |
| TC-04 | P0 | UC-1 | Như trên | Chèn username 51 ký tự; kiểm kiểu cột | Bị từ chối (`varchar(50)`); `username` là `varchar(50)`, `email` vẫn `varchar(255)` |
| TC-05 | P0 | UC-2 ErrorCode | — | Liệt kê `ErrorCode` | Có đủ 10 mã tối thiểu với `httpStatus` đúng; mã chuỗi trùng tên enum; thông điệp tiếng Việt, không rỗng; không còn `VALIDATION_FAILED`, `INTERNAL_ERROR` |
| TC-06 | P0 | UC-3 Bao thành công | Controller test trả dữ liệu | `GET` đường dẫn test dưới `/api/v1/...` | `200`, body có đúng `success=true`, `data`, `timestamp` (ISO UTC có `Z`); **không có** khóa `error` |
| TC-07 | P0 | UC-3 | Controller test ném `ApiException(ErrorCode.X)` | Gọi | Status đúng `httpStatus`; body `success=false`, `error.code/message/details`, `timestamp`; **không có** `data`; `details` là object (rỗng mặc định) |
| TC-08 | P0 | UC-3 | Controller test có `@Valid` DTO với ràng buộc | Gửi body vi phạm 2 trường | `400` `VALIDATION_ERROR`; `details` có cả hai trường → thông điệp tiếng Việt; thông điệp **không chứa** giá trị đã gửi |
| TC-09 | P0 | UC-3 | Như trên | Gửi JSON sai cú pháp; gửi JSON có trường lạ (ví dụ `"roles":["ADMIN"]`) | Cả hai `400` `VALIDATION_ERROR` dạng bao; trường lạ không làm đổi dữ liệu |
| TC-10 | P1 | UC-3 | — | Sai method; `Content-Type` sai; đường dẫn không có | `405` `METHOD_NOT_ALLOWED`; `415` `UNSUPPORTED_MEDIA_TYPE`; `404` `NOT_FOUND` (nếu được xác thực; chưa đăng nhập thì 401) — mỗi cái đúng dạng bao |
| TC-11 | P0 | UC-3 | Controller test ném `RuntimeException("secret detail")` | Gọi | `500` `INTERNAL_SERVER_ERROR`; body **không** lộ `secret detail` hay stack trace; sự kiện được ghi log mức `error` |
| TC-12 | P0 | UC-4 Bảo mật | Chưa đăng nhập | `GET /api/v1/anything` bằng `curl` thật | `401` `UNAUTHORIZED` đúng dạng bao; có header `Content-Type: application/json` |
| TC-13 | P1 | UC-4 | Đã đăng nhập (giả lập quyền thiếu) | Gọi endpoint test yêu cầu quyền | `403` `FORBIDDEN` đúng dạng bao |
| TC-14 | P0 | UC-5 Prefix | — | Gọi `/api/v1/<test>` và `/api/<test>` | Cái đầu thấy endpoint (hoặc 401 khi cần xác thực); `/api/<test>` không tìm thấy; `GET /actuator/health` vẫn `200 {"status":"UP"}` và **không** bao |
| TC-15 | P0 | UC-6 Thời gian | — | Trả `Instant` trong `data` và `timestamp` | ISO-8601 UTC có hậu tố `Z`, không phải số epoch |
| TC-16 | P0 | UC-7 BCrypt | — | `PasswordEncoder.encode("StrongPass123")` hai lần; `matches` | Hai hash khác nhau, đều bắt đầu `$2a$`/`$2b$` và dài 60; `matches` đúng với mật khẩu đúng và sai với mật khẩu khác; strength đọc từ cấu hình (profile test = 4) |
| TC-17 | P1 | UC-7 | — | Mật khẩu có ký tự Unicode | Encode/matches hoạt động; (giới hạn 72 byte do lát đăng ký kiểm) |
| TC-18 | P0 | UC-8 MapStruct | — | Một mapper thử nghiệm trong test | Sinh được bean Spring (`componentModel=spring`), ánh xạ đúng; build không cảnh báo thiếu binding Lombok |
| TC-19 | P0 | UC-8 | — | Thêm lớp thử trong `com.shopsphere.<module-A>.mapper` bị lớp ở module khác gọi (tạm) | `ModuleBoundaryTest` đỏ; gỡ lớp thử thì xanh (ghi cả hai kết quả) |
| TC-20 | P0 | UC-9 Enum | — | `SecurityEventType.values()` | 22 giá trị, có `USER_REGISTERED`, **không còn** `REGISTERED`; lưu `USER_REGISTERED` thành công (STRING) |
| TC-21 | P0 | UC-10 Không hard-delete | — | Quy tắc ArchUnit | Đỏ khi một lớp thử gọi `UserRepository.delete(...)`/`deleteById`/`deleteAll`; xanh khi gỡ (ghi cả hai kết quả); code thật không gọi |
| TC-22 | P0 | UC-11 Không phá cũ | — | `sh ./mvnw -B clean verify`; Javadoc tiếng Việt; tài liệu khớp V1–V4 | `BUILD SUCCESS`, số test tăng, 0 lỗi; không thiếu Javadoc; tài liệu dữ liệu khớp migration (chỉ mục, `varchar(50)`, `USER_REGISTERED`) |
| TC-23 | P0 | UC-12 Accept lạ | Controller test + app thật | Gửi `Accept: application/xml`, `text/plain`, `text/html`, `*/*`, `application/json`, `garbage` và không có header tới endpoint thành công, và tới các tình huống 400, 401, 403, 404, 405, 500 | Mọi phản hồi đúng status và **đúng dạng bao** với `Content-Type: application/json`; không có 406 thân rỗng; không còn 401 sai mã cho endpoint thành công |
| TC-24 | P1 | UC-12 | — | Trả `Instant` có nano giây trong `data` và `timestamp` | Cả hai ra ISO-8601 UTC có `Z`, tối đa 3 chữ số thập phân (mili giây), không số epoch |
| TC-25 | P1 | UC-12 | — | Đọc `backend/README.md` và tài liệu hướng dẫn chạy | Đường dẫn dùng `/api/v1`, mô tả dạng bao; không còn `/api/` cũ |

Priority: **P0** = phải qua mới giao · **P1** = nên qua · **P2** = tùy chọn. P0/P1 fail → `FAIL`.

## Test data
Dữ liệu giả: `Customer01`, `a@x.com`, mật khẩu `StrongPass123`, `Instant` cố định qua `Clock` test. Không dùng dữ liệu thật.

## Out of scope
Endpoint đăng ký và các validator username/email/password, service/controller nghiệp vụ, JWT, filter xác thực, `.env.example`, frontend.
