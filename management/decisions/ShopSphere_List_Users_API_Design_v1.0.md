# ShopSphere -- List Users API Design

**API:** `GET /api/v1/users`\
**Module:** Identity & Access\
**Version:** 1.0\
**Status:** Request, Response và Error Contracts đã chốt

## 1. Tổng quan

API cho phép quản trị viên xem danh sách tài khoản người dùng.

  Thuộc tính       Giá trị
  ---------------- --------------------------------
  Method           `GET`
  Endpoint         `/api/v1/users`
  Authentication   Bearer Access Token
  Authorization    Permission `user:read` (ADMIN)
  Success Status   `200 OK`
  Request Body     Không có
  Response         JSON

Chỉ người dùng có Permission `user:read` được truy cập. Theo RBAC
baseline, Permission này được cấp cho Role `ADMIN`. Backend phải kiểm
tra quyền, không dựa vào Frontend.

## 2. Request Contract

### 2.1. Request Example

``` http
GET /api/v1/users?page=0&size=20&keyword=customer&status=ACTIVE&role=CUSTOMER
Authorization: Bearer <access-token>
```

### 2.2. Query Parameters

  Parameter   Type      Required   Default   Description
  ----------- --------- ---------- --------- ------------------------------
  `page`      Integer   No         `0`       Trang, bắt đầu từ 0
  `size`      Integer   No         `20`      Số User mỗi trang
  `keyword`   String    No         Không     Tìm theo username hoặc email
  `status`    String    No         Không     Lọc trạng thái
  `role`      String    No         Không     Lọc theo Role Code

### 2.3. Pagination Rules

-   `page` là số nguyên không âm, bắt đầu từ `0`.
-   `size` mặc định `20`, giới hạn từ `1` đến `100`.
-   `page` hoặc `size` không hợp lệ: `400 VALIDATION_ERROR`.
-   `page` vượt trang cuối: vẫn trả `200 OK`, `items: []`.

### 2.4. Keyword Search

-   Tìm gần đúng (`contains`) trên cả `username` và `email`.
-   Không phân biệt chữ hoa/chữ thường.
-   Trim khoảng trắng đầu và cuối.
-   Ví dụ `keyword=customer` có thể khớp `customer01` hoặc
    `customer01@example.com`.

### 2.5. Status Filter

Các giá trị hợp lệ:

  Value        Ý nghĩa
  ------------ --------------------------
  `ACTIVE`     Tài khoản hoạt động
  `LOCKED`     Tài khoản đang bị khóa
  `DISABLED`   Tài khoản bị vô hiệu hóa

Giá trị không hợp lệ trả `400 VALIDATION_ERROR`. User soft-deleted mặc
định bị loại khỏi kết quả; không có filter `DELETED`.

### 2.6. Role Filter

Role Code theo baseline hiện tại: `ADMIN`, `STAFF`, `CUSTOMER`.

Một User có thể có nhiều Role. Khi lọc `role=CUSTOMER`, chỉ lấy User có
liên kết Role `CUSTOMER` đang hoạt động và Role chưa soft-delete. Role
Code không hợp lệ trả `400 VALIDATION_ERROR`.

## 3. Response Contract

### 3.1. Success Response

**HTTP Status:** `200 OK`

``` json
{
  "success": true,
  "data": {
    "items": [
      {
        "id": "550e8400-e29b-41d4-a716-446655440000",
        "username": "customer01",
        "email": "customer01@example.com",
        "status": "ACTIVE",
        "roles": ["CUSTOMER"],
        "createdAt": "2026-12-20T08:30:00Z",
        "lastLoginAt": "2026-12-25T06:30:00Z"
      }
    ],
    "pagination": {
      "page": 0,
      "size": 20,
      "totalElements": 125,
      "totalPages": 7,
      "hasNext": true,
      "hasPrevious": false
    }
  },
  "timestamp": "2026-12-28T02:00:00Z"
}
```

### 3.2. User Item Fields

  -----------------------------------------------------------------------
  Field             Type              Nullable          Description
  ----------------- ----------------- ----------------- -----------------
  `id`              UUID              No                User ID

  `username`        String            No                Tên đăng nhập

  `email`           String            No                Email

  `status`          String            No                Trạng thái tài
                                                        khoản

  `roles`           String Array      No                Danh sách Role
                                                        đang hoạt động

  `createdAt`       ISO-8601 UTC      No                Thời điểm tạo tài
                                                        khoản

  `lastLoginAt`     ISO-8601 UTC      Yes               Lần đăng nhập
                                                        thành công gần
                                                        nhất
  -----------------------------------------------------------------------

Quy tắc: - `roles` chỉ gồm Role có liên kết đang hoạt động và Role chưa
soft-delete. - User không có Role trả `roles: []`. - `lastLoginAt` là
`null` nếu User chưa từng đăng nhập thành công. - Không trả
`password_hash`, `failed_login_attempts`, `locked_until`, `deleted_at`
hoặc audit internals.

### 3.3. Pagination Fields

  Field             Type      Description
  ----------------- --------- ------------------------------
  `page`            Integer   Trang hiện tại, bắt đầu từ 0
  `size`            Integer   Kích thước trang
  `totalElements`   Long      Tổng User sau tất cả bộ lọc
  `totalPages`      Integer   Tổng số trang
  `hasNext`         Boolean   Có trang tiếp theo
  `hasPrevious`     Boolean   Có trang trước

-   `totalElements` tính sau khi áp dụng `keyword`, `status`, `role`.
-   `totalPages = 0` khi không có kết quả.
-   `page` vượt trang cuối: `200 OK`, `items: []`.

### 3.4. Sorting

Thứ tự mặc định:

``` text
createdAt DESC, id DESC
```

`id DESC` là tiêu chí phụ để bảo đảm thứ tự ổn định khi nhiều User có
cùng `createdAt`.

## 4. Error Contract

### 4.1. Error Response Format

``` json
{
  "success": false,
  "error": {
    "code": "FORBIDDEN",
    "message": "You do not have permission to access this resource."
  },
  "timestamp": "2026-12-28T02:00:00Z"
}
```

### 4.2. Error Codes

  --------------------------------------------------------------------------
  HTTP Status             Error Code                 Điều kiện
  ----------------------- -------------------------- -----------------------
  `400`                   `VALIDATION_ERROR`         Query Parameter không
                                                     hợp lệ

  `400`                   `INVALID_REQUEST`          Request không hợp lệ

  `401`                   `MISSING_ACCESS_TOKEN`     Thiếu Access Token

  `401`                   `INVALID_ACCESS_TOKEN`     Access Token không hợp
                                                     lệ

  `401`                   `ACCESS_TOKEN_EXPIRED`     Access Token hết hạn

  `401`                   `UNSUPPORTED_TOKEN_TYPE`   Token không đúng loại

  `403`                   `FORBIDDEN`                Không có Permission
                                                     `user:read`

  `429`                   `TOO_MANY_REQUESTS`        Vượt Rate Limit

  `500`                   `INTERNAL_SERVER_ERROR`    Lỗi nội bộ

  `503`                   `SERVICE_UNAVAILABLE`      Database hoặc dịch vụ
                                                     phụ thuộc tạm thời
                                                     không khả dụng
  --------------------------------------------------------------------------

Không tiết lộ dữ liệu User cho caller không đủ quyền. Không trả SQL,
stack trace hoặc thông tin database. Lỗi Access Token tuân theo
Authentication API security contract đã thống nhất.

## 5. Business Rules

1.  Chỉ lấy User có `deleted_at IS NULL`.
2.  User soft-deleted mặc định không xuất hiện.
3.  Một User có thể có nhiều Role; trả đầy đủ Role đang hoạt động.
4.  User không có Role trả `roles: []`.
5.  Không truy cập trực tiếp Repository hoặc bảng thuộc module khác.
6.  Kết quả phải phân trang và sắp xếp ổn định.
7.  `totalElements` phản ánh chính xác toàn bộ bộ lọc.
8.  Không cho phép client truyền tên cột hoặc biểu thức SQL tùy ý để sắp
    xếp.

## 6. Security & HTTP Headers

-   Bắt buộc Bearer Access Token hợp lệ.
-   Backend kiểm tra Permission `user:read`.
-   Không dựa vào giao diện Frontend làm cơ chế phân quyền.
-   Response chứa dữ liệu cá nhân phải có:

``` http
Cache-Control: no-store
```

-   Không log Access Token hoặc thông tin xác thực.
-   Không trả các trường bảo mật nội bộ trong User Item.

## 7. Acceptance Criteria

  ----------------------------------------------------------------------------
  STT                     Test Case               Expected Result
  ----------------------- ----------------------- ----------------------------
  1                       ADMIN có `user:read`    `200 OK`
                          gọi API                 

  2                       Thiếu Access Token      `401 MISSING_ACCESS_TOKEN`

  3                       Access Token không hợp  `401 INVALID_ACCESS_TOKEN`
                          lệ                      

  4                       Access Token hết hạn    `401 ACCESS_TOKEN_EXPIRED`

  5                       User không có           `403 FORBIDDEN`
                          `user:read`             

  6                       Không truyền query      Dùng `page=0`, `size=20`
                          parameters              

  7                       `page` âm hoặc không    `400 VALIDATION_ERROR`
                          phải số nguyên          

  8                       `size` ngoài khoảng     `400 VALIDATION_ERROR`
                          1--100                  

  9                       Keyword khớp username   User xuất hiện

  10                      Keyword khớp email      User xuất hiện

  11                      Keyword khác hoa/thường Tìm kiếm không phân biệt
                                                  hoa/thường

  12                      Status hợp lệ           Chỉ trả User có status tương
                                                  ứng

  13                      Status không hợp lệ     `400 VALIDATION_ERROR`

  14                      Role hợp lệ             Chỉ trả User có Role tương
                                                  ứng

  15                      Role không hợp lệ       `400 VALIDATION_ERROR`

  16                      User soft-deleted       Không xuất hiện

  17                      User có nhiều Role      Trả đầy đủ Role đang hoạt
                                                  động

  18                      User không có Role      `roles: []`

  19                      User chưa đăng nhập     `lastLoginAt: null`

  20                      Không có kết quả        `items: []`,
                                                  `totalElements: 0`,
                                                  `totalPages: 0`

  21                      Page vượt trang cuối    `200 OK`, `items: []`

  22                      Nhiều User cùng         Thứ tự phụ `id DESC`
                          `createdAt`             

  23                      Kiểm tra dữ liệu nhạy   Không có password
                          cảm                     hash/security internals

  24                      Kiểm tra Cache Header   Có `Cache-Control: no-store`
  ----------------------------------------------------------------------------

## 8. Implementation Checklist

-   [ ] Tạo `GET /api/v1/users`.
-   [ ] Tạo Request DTO hoặc Query Criteria phù hợp.
-   [ ] Validate `page`, `size`, `keyword`, `status`, `role`.
-   [ ] Implement Permission check `user:read`.
-   [ ] Implement keyword search trên username và email.
-   [ ] Implement status filter.
-   [ ] Implement role filter.
-   [ ] Loại trừ User soft-deleted.
-   [ ] Trả danh sách Role đang hoạt động.
-   [ ] Implement pagination và stable sorting.
-   [ ] Tính `totalElements` và `totalPages`.
-   [ ] Tạo Response DTO, không trả trực tiếp Entity.
-   [ ] Implement Error Handling thống nhất.
-   [ ] Cấu hình `Cache-Control: no-store`.
-   [ ] Viết Unit Test và Integration Test theo Acceptance Criteria.

## 9. Trạng thái thiết kế

  Hạng mục                      Trạng thái
  ----------------------------- -----------------
  Request Contract              Đã chốt
  Response Contract             Đã chốt
  Error Contract                Đã chốt
  Authorization (`user:read`)   Đã chốt
  Pagination & Filtering        Đã chốt
  Sorting                       Đã chốt
  Soft Delete behavior          Đã chốt
  Security baseline             Đã chốt
  Implementation                Chưa triển khai

**Bước tiếp theo:** Thiết kế API xem chi tiết một User:
`GET /api/v1/users/{userId}`.
