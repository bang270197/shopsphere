# Test cases — API đăng ký tài khoản CUSTOMER (ticket 0028)

**Ticket:** [backlog/0028-identity-register-api.md](../../backlog/0028-identity-register-api.md) · **Source:** BA (gộp 15 case nghiệm thu của Owner + bổ sung) · **Date:** 2026-12-23
**Căn cứ:** hợp đồng trong ticket 0028, [ADR 0015](../../decisions/0015-register-api-contract-and-api-conventions.md), ADR 0013.

## Scope
`POST /api/v1/auth/register` trên ứng dụng thật chạy với Postgres thật: `curl`/HTTP thật, test tự động (unit cho validator và service, integration thật `@SpringBootTest` + Testcontainers), và `psql` để kiểm dữ liệu. Mọi lỗi đều đúng dạng bao ADR 0015.

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 Thành công | Role `CUSTOMER` đã seed | POST body hợp lệ (6 trường) | `201`; body `success=true`, `data` có `id`, `username`, `email`, `fullName`, `status = ACTIVE`, `roles = ["CUSTOMER"]`, `createdAt` (ISO UTC `Z`), `timestamp` |
| TC-02 | P0 | UC-1 | Như trên | Đọc body 201 | **Không có** `password`, `confirmPassword`, `passwordHash`, `phone`, token, `Set-Cookie`, header `Authorization` |
| TC-03 | P0 | UC-1 | Sau TC-01 | `psql` bảng `users` | 1 dòng: `status = ACTIVE`, `failed_login_attempts = 0`, `locked_until` rỗng, `password_changed_at` có giá trị (≈ `created_at`), `deleted_at` rỗng, `password_hash` bắt đầu `$2` và dài 60 (BCrypt), **không** chứa mật khẩu gốc |
| TC-04 | P0 | UC-1 | Sau TC-01 | `psql` `user_roles` | Đúng 1 dòng cho user: role `CUSTOMER`, `assigned_by` rỗng, `assigned_at` có giá trị, `deleted_at` rỗng; **không** có role nào khác |
| TC-05 | P0 | UC-1 | Sau TC-01 | `psql` `user_security_events` | Đúng 1 dòng `USER_REGISTERED`, `result = SUCCESS`, `user_id` = id mới, `actor_user_id` rỗng, `ip_address` và `user_agent` có (cắt ≤ 500), `metadata = {"role":"CUSTOMER"}` — **không** có email, username, SĐT, mật khẩu |
| TC-06 | P0 | UC-1 | Như trên | Xem phản hồi và `SecurityContext` | Không tự đăng nhập: không token, không cookie phiên; gọi tiếp endpoint cần xác thực vẫn `401` |
| TC-07 | P0 | UC-1 | — | POST `" Customer01 "`, `" Customer@Example.com "`, `" Nguyễn Văn A "`, `" 0912345678 "` | `201`; lưu và trả `Customer01`, `Customer@Example.com`, `Nguyễn Văn A` (cắt khoảng trắng, **giữ nguyên hoa/thường**); phone lưu `0912345678` |
| TC-08 | P0 | UC-2 Username | — | POST lần hai cùng username (email khác) | `409` `USERNAME_ALREADY_EXISTS` |
| TC-09 | P0 | UC-2 | Đã có `Customer01` | POST `customer01` và `CUSTOMER01` | Cả hai `409` `USERNAME_ALREADY_EXISTS` |
| TC-10 | P0 | UC-2 | User `Customer01` đã xóa mềm (`deleted_at` có giá trị) | POST `customer01` | `409` `USERNAME_ALREADY_EXISTS` (kể cả tài khoản đã xóa mềm) |
| TC-11 | P0 | UC-2 | — | POST username 3 ký tự (`cus`); 51 ký tự | `400` `VALIDATION_ERROR`, `details.username` |
| TC-12 | P1 | UC-2 | — | POST username đúng 4 ký tự và đúng 50 ký tự | Cả hai `201` (biên) |
| TC-13 | P0 | UC-2 | — | POST `customer 01`; `cus@01`; `user-name`; `tên_dùng`; `a\tb` | Mỗi cái `400` `VALIDATION_ERROR`, `details.username` |
| TC-14 | P1 | UC-2 | — | POST `_user1`, `user1.`, `..user`, `....` | Mỗi cái `400` (phải bắt đầu và kết thúc bằng chữ hoặc số) |
| TC-15 | P1 | UC-2 | — | POST `customer_01`, `customer.01` | Cả hai `201` |
| TC-16 | P0 | UC-2 | — | POST `Admin`, `ROOT`, `Support`, `ShopSphere`, `staff`, `system`, `administrator` | Mỗi cái `400` `VALIDATION_ERROR`, `details.username` (tên giữ chỗ, không phân biệt hoa/thường) |
| TC-17 | P0 | UC-2 | — | POST thiếu `username`, `null`, chuỗi rỗng, chỉ khoảng trắng | `400` `VALIDATION_ERROR`, `details.username` |
| TC-18 | P0 | UC-3 Email | — | POST lần hai cùng email (username khác) | `409` `EMAIL_ALREADY_EXISTS` |
| TC-19 | P0 | UC-3 | Đã có `User@example.com` | POST `user@example.com` và `USER@EXAMPLE.COM` | Cả hai `409` `EMAIL_ALREADY_EXISTS` |
| TC-20 | P0 | UC-3 | User có email `a@x.com` đã xóa mềm | POST `A@X.com` | `409` `EMAIL_ALREADY_EXISTS` |
| TC-21 | P0 | UC-3 | — | POST `user@`, `user@localhost`, `a b@x.com`, `@x.com`, `user@@x.com`, `user.x.com` | Mỗi cái `400` `VALIDATION_ERROR`, `details.email` |
| TC-22 | P1 | UC-3 | — | POST email dài đúng 255 ký tự hợp lệ và 256 ký tự | Cái đầu `201`, cái sau `400` |
| TC-23 | P0 | UC-3 | — | POST thiếu/rỗng/chỉ khoảng trắng `email` | `400` `VALIDATION_ERROR`, `details.email` |
| TC-24 | P0 | UC-3 | — | POST `User@example.com`; `user@gmail.com` | Cả hai `201` (email khác nhau, giữ nguyên hoa/thường khi lưu) |
| TC-25 | P0 | UC-4 Password | — | POST `password` 7 ký tự (cả `confirmPassword` giống) | `400` `VALIDATION_ERROR`, `details.password` |
| TC-26 | P1 | UC-4 | — | POST `password` đúng 8 ký tự | `201` |
| TC-27 | P0 | UC-4 | Các trường khác hợp lệ | POST `password` ≠ `confirmPassword` | `400` `PASSWORD_MISMATCH` (không phải `VALIDATION_ERROR`); không tạo user |
| TC-28 | P0 | UC-4 | — | POST `password` ≠ `confirmPassword` **và** username sai định dạng | `400` `VALIDATION_ERROR` (validate cấu trúc đi trước), không phải `PASSWORD_MISMATCH` |
| TC-29 | P0 | UC-4 | — | POST `" Pass1234 "` (khoảng trắng đầu/cuối) với `confirmPassword` giống hệt; rồi `confirmPassword` khác chỉ ở khoảng trắng | Lần đầu `201` và hash khớp với **đúng** chuỗi có khoảng trắng (không trim); lần hai `PASSWORD_MISMATCH` |
| TC-30 | P0 | UC-4 | — | POST mật khẩu ASCII đúng 72 byte; 73 byte | `201`; `400` `VALIDATION_ERROR`, `details.password` (không tự cắt) |
| TC-31 | P0 | UC-4 | — | POST mật khẩu 30 ký tự 3 byte (≈ 90 byte, ít hơn 72 ký tự) | `400` `VALIDATION_ERROR`, `details.password` (kiểm theo **byte UTF-8**); mật khẩu Unicode ≤ 72 byte (ví dụ 20 ký tự 3 byte) → `201` và đăng nhập sau này khớp |
| TC-32 | P0 | UC-4 | — | POST thiếu `password` hoặc `confirmPassword` | `400` `VALIDATION_ERROR` |
| TC-33 | P0 | UC-4 | — | Quét response, log ứng dụng, `toString()` của `RegisterRequest`, exception, sự kiện bảo mật | Không nơi nào chứa mật khẩu gốc hoặc `confirmPassword`; `details` lỗi không chứa giá trị đã gửi |
| TC-34 | P0 | UC-5 Hồ sơ | — | POST `fullName` rỗng/blank/thiếu | `400` `VALIDATION_ERROR`, `details.fullName` |
| TC-35 | P1 | UC-5 | — | POST `fullName` đúng 150 và 151 ký tự | `201`; `400` |
| TC-36 | P0 | UC-5 | — | POST `phone`: 9 số, 11 số, `1912345678`, `09123456a8`, `0912 345 678`, rỗng, thiếu | Mỗi cái `400` `VALIDATION_ERROR`, `details.phone` |
| TC-37 | P1 | UC-5 | — | Đăng ký hai tài khoản khác nhau cùng `phone` | Cả hai `201` (phone không unique) |
| TC-38 | P0 | UC-6 Hợp đồng | — | POST thêm `"roles":["ADMIN"]` (đủ trường hợp lệ) | `400` `VALIDATION_ERROR`; **không** tạo user; không bao giờ có role `ADMIN` |
| TC-39 | P0 | UC-6 | — | POST thêm `"role"`, `"status":"ADMIN"`, `"id"`, `"deletedAt"` | Mỗi cái `400` `VALIDATION_ERROR`, không tạo user |
| TC-40 | P0 | UC-6 | — | POST JSON sai cú pháp; body rỗng | `400` `VALIDATION_ERROR` dạng bao |
| TC-41 | P1 | UC-6 | — | POST `Content-Type: text/plain`; `GET /api/v1/auth/register` | `415` `UNSUPPORTED_MEDIA_TYPE` (dạng bao); `GET` (và mọi method khác `POST`) tới `/api/v1/auth/register` trả `401` `UNAUTHORIZED` dạng bao, **không phải 405**, vì chuỗi bảo mật chỉ mở đúng `POST` và `denyAll` chạy trước khi chọn handler (PM chốt theo thiết kế bảo mật hiện tại 2026-12-23; Owner có thể đổi) |
| TC-42 | P0 | UC-6 | — | Mọi phản hồi lỗi ở trên | Đúng dạng bao lỗi: `success=false`, `error.code/message/details`, `timestamp`; không có `data`; thông điệp tiếng Việt |
| TC-43 | P0 | UC-7 Trùng cả hai | Có user cùng username và cùng email | POST dùng cả hai | `409` `USERNAME_ALREADY_EXISTS` (kiểm username trước) |
| TC-44 | P0 | UC-8 Bảo mật | — | Gọi register không có `Authorization`; gọi endpoint khác không xác thực | Register thành công không cần token; endpoint khác vẫn `401` dạng bao; **chỉ** `POST /api/v1/auth/register` được mở |
| TC-45 | P0 | UC-8 | Sau nhiều lần đăng ký | `psql` đếm `user_roles` theo role | Không có dòng `ADMIN`/`STAFF` do API đăng ký tạo ra; mọi user mới chỉ có `CUSTOMER` |
| TC-46 | P0 | UC-9 Giao dịch | Role `CUSTOMER` đã xóa mềm / thiếu / `is_assignable = false` (3 trường hợp) | POST hợp lệ | `500` `INTERNAL_SERVER_ERROR`; body không lộ chi tiết; **không** tạo user; có log mức lỗi |
| TC-47 | P0 | UC-9 | Ép bước gán role thất bại (spy/mock ném lỗi) | POST hợp lệ | Lỗi `500`; rollback toàn bộ: không có `users`, `user_roles`, `user_security_events` mới |
| TC-48 | P0 | UC-9 | Ép bước ghi `USER_REGISTERED` thất bại | POST hợp lệ | Rollback toàn bộ: không còn user hay `user_roles` |
| TC-49 | P0 | UC-9 | — | 10 request song song cùng username (email khác nhau) | Đúng 1 `201`, 9 `409` `USERNAME_ALREADY_EXISTS`; đúng 1 dòng `users`, 1 `user_roles`, 1 sự kiện |
| TC-50 | P0 | UC-9 | — | 10 request song song cùng email khác chữ hoa/thường (username khác nhau) | Đúng 1 `201`, 9 `409` `EMAIL_ALREADY_EXISTS`; không để lại dòng thừa |
| TC-51 | P1 | UC-9 | — | 20 đăng ký song song với dữ liệu khác nhau | Tất cả `201`, không deadlock, mỗi user đúng 1 `user_roles` và 1 sự kiện |
| TC-52 | P0 | UC-10 Không phá cũ | — | `sh ./mvnw -B clean verify`; `ModuleBoundaryTest`; Javadoc tiếng Việt trên class/method viết tay mới; đối chiếu `api-design-java-api.md` với hành vi thật; tài liệu/code không liên kết tới `Register.md` | `BUILD SUCCESS`, số test tăng, 0 lỗi; Javadoc đủ; tài liệu khớp (hợp đồng đủ để thay `Register.md`); không có tham chiếu tới file tạm |
| TC-53 | P0 | UC-11 Hồ sơ | — | POST `fullName` chứa NUL (`\u0000`), xuống dòng, tab, ký tự điều khiển | Mỗi cái `400` `VALIDATION_ERROR`, `details.fullName`; **không** có 500, không stack trace trong log; không tạo user |
| TC-54 | P1 | UC-11 | — | POST `fullName` 150 emoji (150 code point) và 151 emoji; `fullName` có chữ có dấu/ghép | `201` cho 150; `400` cho 151; dấu và ký tự ghép được chấp nhận (đếm theo **code point**, không theo UTF-16) |
| TC-55 | P0 | UC-12 JSON chặt | — | POST `"password": 12345678` (số), `"username": true`, `"fullName": 1`, mảng/đối tượng ở trường chuỗi | Mỗi cái `400` `VALIDATION_ERROR` dạng bao; không ép kiểu thành chuỗi; không tạo user |
| TC-56 | P1 | UC-12 | — | POST body có khóa JSON trùng (`"username"` hai lần); body có dữ liệu thừa sau JSON (`{...}xyz`) | Cả hai `400` `VALIDATION_ERROR`; không tạo user |
| TC-57 | P0 | UC-13 Bảo mật | — | `POST /api/v1/auth/login`, `POST /api/v1/auth/anything`, `POST /api/v1/auth/register/` (có dấu `/` cuối) | `401` dạng bao (hoặc theo hành vi hiện tại của đường dẫn có `/` cuối, ghi rõ); chỉ đúng `POST /api/v1/auth/register` được mở |
| TC-58 | P0 | UC-13 | — | POST `password=Password1`, `confirmPassword=password1` | `400` `PASSWORD_MISMATCH` (so khớp phân biệt hoa/thường) |
| TC-59 | P0 | UC-13 | — | POST kèm header `X-Forwarded-For: 203.0.113.9` | `201`; `user_security_events.ip_address` là địa chỉ nguồn thật (`getRemoteAddr()`), **không** phải `203.0.113.9` |
| TC-60 | P1 | UC-13 | — | Khởi động ứng dụng; quét log khởi động | Không có dòng `Using generated security password`; ngữ cảnh khởi động bình thường; `401` của endpoint khác không đổi |
| TC-61 | P0 | UC-14 Dữ liệu không đổi thầm lặng | — | POST JSON thô có surrogate lẻ: `"fullName":"A\ud800B"`, `"password":"abcd\udc00efghij"` (cũng ở `confirmPassword`); cặp surrogate hợp lệ (emoji) ở cả hai trường | Surrogate lẻ: `400` `VALIDATION_ERROR` (`details.fullName` / `details.password`), **không** tạo user, không lưu `?`; emoji hợp lệ: `201`; mật khẩu emoji lưu và băm đúng chuỗi gửi lên |
| TC-62 | P1 | UC-14 | — | POST `fullName` chỉ gồm U+00A0; chỉ U+2007/U+202F/U+3000; chỉ khoảng trắng thường; `" Nguyễn "` có NBSP hai đầu | Ba cái đầu `400` `VALIDATION_ERROR`, `details.fullName`; trường hợp có chữ ở giữa `201` và được cắt đầu/cuối |
| TC-63 | P1 | UC-14 | — | POST `fullName` chứa U+2028, U+2029, U+200B, U+FEFF, U+202E | Mỗi cái `400` `VALIDATION_ERROR`, `details.fullName`; chữ có dấu, ký tự ghép (ZWJ trong emoji ghép hợp lệ), CJK vẫn `201` — **ghi rõ nếu ZWJ (U+200D) của emoji ghép bị chặn nhầm và quyết định** |

Priority: **P0** = phải qua mới giao · **P1** = nên qua · **P2** = tùy chọn. P0/P1 fail → `FAIL`.

## Test data
Dữ liệu giả: `customer01`, `customer01@example.com`, `StrongPass123`, `Nguyễn Văn A`, `0912345678`. Không dùng dữ liệu thật.

## Out of scope
Đăng nhập, token, xác thực email, giới hạn tần suất, CAPTCHA, `PUT /me`, bootstrap ADMIN, frontend.
