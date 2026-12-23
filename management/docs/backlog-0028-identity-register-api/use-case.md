# Use case — Đăng ký tài khoản CUSTOMER (java-api)

**Ticket:** [backlog/0028-identity-register-api.md](../../backlog/0028-identity-register-api.md) · **API design:** [api-design-java-api.md](api-design-java-api.md) · **Test cases:** [test-cases.md](test-cases.md) · **Tier:** Full · **Date:** 2026-12-23

## Actors
- **Khách chưa đăng nhập** (người dùng vô danh): gọi `POST /api/v1/auth/register`.
- **Hệ thống**: kiểm tra dữ liệu, băm mật khẩu, tạo tài khoản + gán vai trò + ghi nhật ký bảo mật.
- Không có ADMIN/STAFF tham gia: API này **không bao giờ** tạo vai trò nào ngoài `CUSTOMER`.

## Use cases
| ID | Tên | Kết quả |
|---|---|---|
| UC-1 | Đăng ký thành công | `201`, tài khoản `ACTIVE` + vai trò `CUSTOMER` + sự kiện `USER_REGISTERED`, chưa đăng nhập |
| UC-2 | Username không hợp lệ hoặc đã dùng | `400 VALIDATION_ERROR` / `409 USERNAME_ALREADY_EXISTS` |
| UC-3 | Email không hợp lệ hoặc đã dùng | `400 VALIDATION_ERROR` / `409 EMAIL_ALREADY_EXISTS` |
| UC-4 | Mật khẩu không hợp lệ / không khớp | `400 VALIDATION_ERROR` / `400 PASSWORD_MISMATCH` |
| UC-5 | Hồ sơ (`fullName`, `phone`) không hợp lệ | `400 VALIDATION_ERROR` |
| UC-6 | Body sai hợp đồng (trường lạ, JSON sai, sai media type) | `400`/`415` dạng bao; không bao giờ cấp ADMIN |
| UC-7 | Trùng cả username và email | `409 USERNAME_ALREADY_EXISTS` (username kiểm trước) |
| UC-8 | Truy cập công khai nhưng chỉ đúng endpoint này | Chỉ `POST /api/v1/auth/register` mở; mọi đường dẫn/method khác `401` |
| UC-9 | Toàn vẹn dữ liệu: transaction, đồng thời, cấu hình vai trò | Một transaction; rollback khi lỗi; 1 thắng + còn lại 409; thiếu role `CUSTOMER` → `500` |
| UC-10 | Không phá phần có sẵn | Build xanh, `ModuleBoundaryTest` xanh |

## Luồng chính (UC-1) và các nhánh lỗi
```mermaid
flowchart TD
    A[POST /api/v1/auth/register] --> B{JSON đọc được, đúng Content-Type, không trường lạ?}
    B -- không --> E1[400 VALIDATION_ERROR hoặc 415 UNSUPPORTED_MEDIA_TYPE]
    B -- có --> C[Cắt khoảng trắng username/email/fullName/phone, giữ hoa/thường]
    C --> D{Validate cấu trúc 6 trường}
    D -- sai --> E2[400 VALIDATION_ERROR + details trường → thông điệp]
    D -- đạt --> F{password == confirmPassword chính xác?}
    F -- không --> E3[400 PASSWORD_MISMATCH]
    F -- có --> G{Username đã dùng? kể cả đã xóa mềm}
    G -- có --> E4[409 USERNAME_ALREADY_EXISTS]
    G -- không --> H{Email đã dùng? kể cả đã xóa mềm}
    H -- có --> E5[409 EMAIL_ALREADY_EXISTS]
    H -- không --> I{Role CUSTOMER tồn tại, chưa xóa mềm, is_assignable?}
    I -- không --> E6[log.error + 500 INTERNAL_SERVER_ERROR]
    I -- có --> J[Băm BCrypt, NGOÀI transaction]
    J --> K[[Một transaction: lưu User ACTIVE + UserRole CUSTOMER + SecurityEvent USER_REGISTERED]]
    K -- vi phạm unique index lúc ghi --> E7[409 theo tên chỉ mục]
    K -- lỗi khác --> E8[rollback toàn bộ + 500]
    K -- ok --> Z[201 Created + ApiResponse RegisterResponse]
```

## Vòng đời tài khoản (phần liên quan)
```mermaid
stateDiagram-v2
    [*] --> ACTIVE: đăng ký thành công
    ACTIVE --> LOCKED: ADMIN khóa (ngoài phạm vi)
    ACTIVE --> DISABLED: vô hiệu hóa (ngoài phạm vi)
    ACTIVE --> Deleted: xóa mềm (vẫn giữ username/email, không tái dùng)
```

## Ma trận lỗi
| HTTP | `error.code` | Điều kiện | Ghi chú |
|---|---|---|---|
| 400 | `VALIDATION_ERROR` | Thiếu/sai định dạng trường, trường lạ, JSON sai, body rỗng, mật khẩu >72 byte | `details` = trường → thông điệp tiếng Việt, không chứa giá trị đã nhập |
| 400 | `PASSWORD_MISMATCH` | Cấu trúc hợp lệ nhưng `password` ≠ `confirmPassword` | Chỉ xét sau validate cấu trúc |
| 401 | `UNAUTHORIZED` | Bất kỳ method khác (kể cả `GET`) tới `/api/v1/auth/register` | Chuỗi bảo mật chặn trước MVC |
| 409 | `USERNAME_ALREADY_EXISTS` | Trùng username không phân biệt hoa/thường, kể cả đã xóa mềm; hoặc vi phạm `ux_users_username_lower` khi đồng thời | Ưu tiên hơn email |
| 409 | `EMAIL_ALREADY_EXISTS` | Tương tự cho email / `ux_users_email_lower` | |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type` không phải JSON | |
| 500 | `INTERNAL_SERVER_ERROR` | Role `CUSTOMER` thiếu/xóa mềm/không gán được; lỗi hệ thống; rollback | Không lộ chi tiết; có `log.error` |
