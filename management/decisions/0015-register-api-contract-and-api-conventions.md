# ADR 0015: Hợp đồng API đăng ký và quy ước API chung (`/api/v1`, dạng bao response, không tái dùng username/email)

**Status:** Accepted — điểm 1 (tiền tố `/api/v1` cho mọi controller) được cụ thể hóa bởi [ADR 0017](0017-api-versioning-per-controller.md)
**Date:** 2026-12-23
**Owner:** <the Owner>
**Thay một phần:**
- [ADR 0010](0010-reconcile-coding-conventions.md): bỏ `ApiResponse` và không đánh phiên bản API (nay dùng cả hai).
- [ADR 0009](0009-adopt-identity-access-design-v1.md) điểm 2 và Design v1.0 mục 8.2 và 11.2: "cho tái dùng username/email sau khi xóa mềm" (nay cấm, chỉ với `username` và `email` của `users`).
- [ADR 0011](0011-customer-profile-columns-stay-in-users.md): quy tắc "email lưu chữ thường" (nay giữ nguyên hoa/thường, chỉ cắt khoảng trắng) và `SecurityEventType.REGISTERED` (đổi tên thành `USER_REGISTERED`).

## Context

Owner viết hợp đồng API đăng ký (`POST /api/v1/auth/register`) và yêu cầu đánh giá, bổ sung. Hợp đồng đó khác một số quyết định trước. Owner đã chọn qua hộp thoại (2026-12-23): thêm `fullName`, `phone` vào request; và bao cả response thành công lẫn lỗi trong cùng một dạng.

## Decision

### Quy ước API chung (áp dụng cho mọi endpoint từ nay)
1. **Tiền tố `/api/v1`.** Controller khai báo đường dẫn không có tiền tố (ví dụ `/auth/register`); `ApiPrefixConfig` thêm `/api/v1`. `/actuator/**` không đổi.
2. **Dạng bao response**, mọi thời điểm là ISO-8601 UTC có hậu tố `Z`:
   - Thành công: `{ "success": true, "data": { ... }, "timestamp": "..." }` (không có khóa `error`).
   - Lỗi: `{ "success": false, "error": { "code": "...", "message": "...", "details": { } }, "timestamp": "..." }` (không có khóa `data`). `details` là object, rỗng mặc định, `trường → thông điệp` cho lỗi validation. Áp dụng cả 401/403 do Spring Security và lỗi framework (sai JSON, sai method, không có đường dẫn).
3. **Mã lỗi** là enum `ErrorCode` (ADR 0010) gồm tối thiểu: `VALIDATION_ERROR`, `PASSWORD_MISMATCH`, `USERNAME_ALREADY_EXISTS`, `EMAIL_ALREADY_EXISTS`, `INTERNAL_SERVER_ERROR`, `UNAUTHORIZED`, `FORBIDDEN`, `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `UNSUPPORTED_MEDIA_TYPE`. Đổi tên so với skeleton: `VALIDATION_FAILED` → `VALIDATION_ERROR`, `INTERNAL_ERROR` → `INTERNAL_SERVER_ERROR`.
4. **JSON chặt:** trường lạ trong request bị từ chối bằng 400 `VALIDATION_ERROR` (không lặng lẽ bỏ qua), JSON sai cú pháp cũng 400 `VALIDATION_ERROR`.
5. **Request DTO có mật khẩu** phải có `toString()` không in mật khẩu; thông điệp lỗi không chứa giá trị người dùng đã nhập.

### Dữ liệu
6. **Username và email không bao giờ được tái dùng**, kể cả khi tài khoản đã xóa mềm: unique index `LOWER(username)` và `LOWER(email)` **không** có điều kiện `WHERE deleted_at IS NULL`. Chỉ áp dụng cho hai cột này của `users`; `roles.code`, `permissions.code`, `user_roles`, `role_permissions` vẫn dùng unique có điều kiện. **Ứng dụng không hard-delete `User`** (chỉ xóa mềm); ArchUnit cấm gọi các method `delete*` trên `UserRepository`. Nếu sau này cần xóa dữ liệu cá nhân theo chính sách lưu trữ thì phải có cơ chế giữ dấu định danh đã dùng trước.
7. **`username` tối đa 50 ký tự** (`VARCHAR(50)`).
8. **Chuẩn hóa:** username và email chỉ cắt khoảng trắng đầu/cuối, giữ nguyên hoa/thường để hiển thị; so sánh và đăng nhập không phân biệt hoa/thường (`LOWER()`). Mật khẩu không bị cắt.
9. **Migration `V4`** (không sửa V2 hoặc V3 vì đã commit và push): xóa hai index duy nhất có điều kiện (`ux_users_username_lower`, `ux_users_email_lower`), tạo lại cùng tên nhưng không điều kiện, đổi `username` sang `varchar(50)`.
10. **Sự kiện `USER_REGISTERED`** thay cho `REGISTERED` trong `SecurityEventType` (vẫn 22 giá trị; DB không check `event_type`).

### Đăng ký (chi tiết ở ticket 0028)
11. Request gồm `username`, `email`, `password`, `confirmPassword`, **`fullName`, `phone`** (ADR 0011). Response trả `id`, `username`, `email`, `fullName`, `status`, `roles`, `createdAt`; **không** trả phone, hash hay token.

### Điểm tài liệu để mở, PM chọn mặc định (Owner có thể bỏ)
12. Username chỉ nhận ASCII `A-Z a-z 0-9 _ .`, phải bắt đầu và kết thúc bằng chữ hoặc số, và không được thuộc danh sách tên giữ chỗ (`admin`, `administrator`, `root`, `system`, `support`, `staff`, `shopsphere`, so sánh không phân biệt hoa/thường).
13. Email: cắt khoảng trắng, định dạng hợp lệ **và** tên miền có dấu chấm, tối đa 255 ký tự.
14. Mật khẩu: tối thiểu 8 **ký tự**, tối đa **72 byte UTF-8** (BCrypt); vượt thì 400 `VALIDATION_ERROR` với thông điệp riêng cho trường `password`, không tự cắt. Không có yêu cầu độ phức tạp thêm.
15. `fullName`: cắt khoảng trắng, 1 đến 150 ký tự. `phone`: cắt khoảng trắng, đúng 10 chữ số bắt đầu bằng 0.
16. Thứ tự kiểm: validate cấu trúc → `PASSWORD_MISMATCH` → trùng username → trùng email. Kiểm trùng dùng **truy vấn native cố ý bỏ qua xóa mềm** (vì `@SQLRestriction`), cộng với việc dịch lỗi unique của DB sang 409 khi có hai request đồng thời.
17. Role `CUSTOMER` thiếu, đã xóa mềm hoặc không `is_assignable`: 500 `INTERNAL_SERVER_ERROR`, ghi log lỗi cấu hình, không lộ chi tiết; kiểm **trước** khi tạo user.
18. Băm BCrypt (strength cấu hình được, mặc định 10) **trước** transaction. Ghi `USER_REGISTERED` với `result = SUCCESS`, `actor_user_id` rỗng, IP và user-agent của request, `metadata` chỉ `{"role":"CUSTOMER"}` (không có email, username, SĐT). Không audit các lần đăng ký thất bại (tránh làm đầy nhật ký bằng rác).
19. Chưa làm (ghi vào danh sách việc còn mở): giới hạn tần suất, xác thực email, CAPTCHA; việc báo "username/email đã dùng" cho phép dò tài khoản tồn tại, chấp nhận ở mức này.

## Alternatives considered

- **Giữ ADR 0010 (không bao, không `/v1`):** ít thay đổi nhưng trái hợp đồng Owner viết và Owner chọn rõ.
- **Bao riêng thành công, lỗi để phẳng:** ít sửa code nhất nhưng client phải xử lý hai dạng.
- **Cho `full_name`, `phone` nullable và đăng ký 4 trường:** đúng nguyên văn hợp đồng nhưng phải bỏ `NOT NULL` và bổ sung hồ sơ sau; Owner không chọn.
- **Partial unique + giữ tái dùng:** đúng thiết kế v1.0 cũ nhưng một tài khoản bị xóa có thể bị mạo danh bằng đăng ký lại cùng tên.

## Consequences

- Mọi test và code hiện có dùng body lỗi phẳng, `/api/...` hay mã `VALIDATION_FAILED`/`INTERNAL_ERROR` phải đổi (ticket 0027).
- Frontend khi nối backend thật phải đọc dạng bao và tiền tố `/api/v1`; mock hiện tại chưa đổi.
- `V4` đổi chỉ mục nên các test và tài liệu từng khẳng định "tái dùng được sau xóa mềm" (ticket 0024/0025) bị thay; lịch sử ghi nhận ở đây.
- Cần thêm MapStruct, `PasswordEncoder` BCrypt, và package `mapper` vào danh sách phần nội bộ của `ModuleBoundaryTest` (ADR 0010) ở ticket 0027.
- File yêu cầu `management/decisions/Register.md` do Owner soạn tạm; hợp đồng đầy đủ đã được chép vào ticket 0028 và tài liệu `api-design-java-api.md` nên có thể xóa file đó khi ticket xong mà không mất thông tin.
