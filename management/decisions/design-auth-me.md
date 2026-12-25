# ShopSphere – Get Current User API Design

**Version:** 1.0  
**Module:** Identity & Access  
**Endpoint:** `GET /api/v1/auth/me`  
**Status:** Design Approved  
**Architecture:** Modular Monolith – DDD / Hexagonal Architecture

---

## 1. Overview

### 1.1. Mục đích

API lấy thông tin User hiện tại đang đăng nhập vào hệ thống ShopSphere.

API được sử dụng để:

- Lấy thông tin hồ sơ của User hiện tại.
- Lấy danh sách Roles đang được gán cho User.
- Cung cấp dữ liệu cho Frontend hiển thị thông tin tài khoản.
- Kiểm tra User còn đủ điều kiện sử dụng hệ thống hay không.

### 1.2. Endpoint

| Property | Value |
|---|---|
| HTTP Method | GET |
| Endpoint | `/api/v1/auth/me` |
| Authentication | Required |
| Authorization | Authenticated User |
| Content-Type | Không yêu cầu Request Body |
| Success Status | `200 OK` |

### 1.3. Scope

API chỉ lấy thông tin User hiện tại.

Không thực hiện:
- Cập nhật thông tin User.
- Thay đổi Password.
- Cập nhật Roles.
- Cấp mới Access Token hoặc Refresh Token.
- Trả về thông tin bảo mật nội bộ.

---

## 2. Request Contract

### 2.1. HTTP Request

```http
GET /api/v1/auth/me HTTP/1.1
Host: localhost:8080
Authorization: Bearer <access-token>
```

### 2.2. Request Headers

| Header | Required | Description |
|---|---|---|
| `Authorization` | Yes | Bearer Access Token |
| `Accept` | No | `application/json` |

### 2.3. Request Body

Không có Request Body.

### 2.4. User Identity Resolution

User ID được lấy từ JWT Claim `sub`.

Ví dụ JWT Payload:

```json
{
  "sub": "550e8400-e29b-41d4-a716-446655440000",
  "iss": "shopsphere",
  "aud": "shopsphere-api",
  "roles": ["CUSTOMER"],
  "iat": 1798186500,
  "exp": 1798187400,
  "jti": "token-unique-id"
}
```

Quy tắc:

- Không nhận `userId` từ Query Parameter.
- Không nhận `userId` từ Request Body.
- Không tin tưởng User ID do Client tự truyền.
- Không sử dụng Roles từ Client.
- Database là nguồn dữ liệu chính thức cho thông tin User và Roles.

---

## 3. User Account Status Policy

Chỉ User có trạng thái `ACTIVE` và chưa bị soft-delete mới được truy cập API.

| User Status | Soft Delete | Access |
|---|---|---|
| ACTIVE | No | Allowed |
| LOCKED | No | Denied |
| DISABLED | No | Denied |
| Any status | Yes | Denied |

Nếu User không ACTIVE hoặc đã soft-delete:

- HTTP Status: `403 Forbidden`
- Error Code: `ACCOUNT_NOT_ACTIVE`

Lưu ý: Chính sách này áp dụng riêng cho `/me`. API Logout vẫn cho phép User LOCKED, DISABLED hoặc soft-deleted thu hồi Refresh Sessions nếu Access Token còn hợp lệ.

---

## 4. Response Contract

### 4.1. Success Response

**HTTP Status:** `200 OK`

```json
{
  "success": true,
  "data": {
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "username": "customer01",
    "email": "customer01@example.com",
    "status": "ACTIVE",
    "roles": [
      "CUSTOMER"
    ],
    "createdAt": "2026-12-20T08:30:00Z",
    "lastLoginAt": "2026-12-25T06:30:00Z"
  },
  "timestamp": "2026-12-25T06:35:00Z"
}
```

### 4.2. Response Field Definitions

| Field | Type | Source | Description |
|---|---|---|---|
| `success` | Boolean | Backend | Kết quả xử lý |
| `data.id` | UUID | `users.id` | User ID |
| `data.username` | String | `users.username` | Username |
| `data.email` | String | `users.email` | Email |
| `data.status` | String | `users.status` | Trạng thái tài khoản |
| `data.roles` | String[] | Database | Danh sách Role |
| `data.createdAt` | ISO-8601 | `users.created_at` | Ngày tạo tài khoản |
| `data.lastLoginAt` | ISO-8601 / null | `users.last_login_at` | Lần đăng nhập thành công gần nhất |
| `timestamp` | ISO-8601 | Backend | Thời điểm tạo Response |

### 4.3. Response Rules

**Roles**

- Lấy Roles từ Database.
- Chỉ trả Roles có liên kết đang hoạt động.
- Không trả Role đã soft-delete.
- Trả Role Code, ví dụ: `ADMIN`, `STAFF`, `CUSTOMER`.
- Nếu User chưa có Role, trả mảng rỗng `[]`.

**Last Login**

- Lấy từ `users.last_login_at`.
- Nếu User chưa từng đăng nhập thành công, trả `null`.

**Timestamp**

- Sử dụng UTC.
- Định dạng ISO-8601.

### 4.4. Sensitive Fields Exclusion

Không trả các trường sau:

| Field | Reason |
|---|---|
| `password_hash` | Sensitive authentication data |
| `failed_login_attempts` | Internal security data |
| `locked_until` | Internal security data |
| `deleted_at` | Internal database information |
| `version` | Internal concurrency control |
| `security_events` | Audit information |
| `permissions` | Ngoài phạm vi Response API |
| `accessToken` | API không cấp Token |
| `refreshToken` | API không cấp Token |

---

## 5. Error Response Contract

### 5.1. Unified Error Response

```json
{
  "success": false,
  "error": {
    "code": "ACCOUNT_NOT_ACTIVE",
    "message": "Your account is not active."
  },
  "timestamp": "2026-12-25T07:00:00Z"
}
```

### 5.2. Error Code Definitions

| HTTP Status | Error Code | Description |
|---|---|---|
| 400 | `INVALID_REQUEST` | Request không hợp lệ |
| 401 | `MISSING_ACCESS_TOKEN` | Không cung cấp Bearer Token |
| 401 | `INVALID_ACCESS_TOKEN` | JWT không hợp lệ hoặc không tìm thấy User tương ứng |
| 401 | `ACCESS_TOKEN_EXPIRED` | Access Token hết hạn |
| 401 | `UNSUPPORTED_TOKEN_TYPE` | Token không phải Access Token |
| 403 | `ACCOUNT_NOT_ACTIVE` | User LOCKED, DISABLED hoặc soft-deleted |
| 429 | `TOO_MANY_REQUESTS` | Vượt giới hạn Request |
| 500 | `INTERNAL_SERVER_ERROR` | Lỗi xử lý nội bộ |
| 503 | `SERVICE_UNAVAILABLE` | Database hoặc dependency tạm thời không khả dụng |

### 5.3. Important Error Handling Rules

**JWT hợp lệ nhưng User không tồn tại**

Trả về:

- HTTP `401 Unauthorized`
- Error Code `INVALID_ACCESS_TOKEN`

Không sử dụng `404 USER_NOT_FOUND`.

Lý do:
- Client không cần biết chi tiết trạng thái tồn tại của User.
- Tránh tiết lộ thông tin nội bộ của Identity.
- Token tham chiếu đến User không còn tồn tại được xem là không còn hợp lệ trong ngữ cảnh API.

**User đã soft-delete**

Nếu bản ghi User còn tồn tại nhưng `deleted_at IS NOT NULL`:

- HTTP `403 Forbidden`
- Error Code `ACCOUNT_NOT_ACTIVE`

**User không ACTIVE**

Nếu User có trạng thái LOCKED hoặc DISABLED:

- HTTP `403 Forbidden`
- Error Code `ACCOUNT_NOT_ACTIVE`

---

## 6. Request Processing Flow

### 6.1. High-Level Flow

```text
Frontend
   |
   | GET /api/v1/auth/me
   | Authorization: Bearer <access-token>
   v
Spring Security Filter Chain
   |
   v
Validate JWT
   |
   +---- Missing Token
   |        |
   |        +---- 401 MISSING_ACCESS_TOKEN
   |
   +---- Invalid / Expired Token
   |        |
   |        +---- 401 INVALID_ACCESS_TOKEN
   |        +---- 401 ACCESS_TOKEN_EXPIRED
   |
   v
Extract userId from JWT sub
   |
   v
AuthController
   |
   v
AuthService.getCurrentUser(userId)
   |
   v
Query User from Database
   |
   +---- User Not Found
   |        |
   |        +---- 401 INVALID_ACCESS_TOKEN
   |
   +---- User Not ACTIVE / Soft Deleted
   |        |
   |        +---- 403 ACCOUNT_NOT_ACTIVE
   |
   v
Query Current Roles from Database
   |
   v
Build CurrentUserResponse
   |
   v
200 OK
```

### 6.2. Detailed Processing Steps

1. Frontend gửi GET Request kèm Bearer Access Token.
2. Spring Security Filter Chain tiếp nhận Request.
3. JWT Authentication Filter kiểm tra:
   - Signature.
   - Issuer.
   - Audience.
   - Expiration.
   - Subject.
   - Token Type.
4. Nếu hợp lệ, lấy User ID từ JWT `sub`.
5. AuthController gọi `AuthService.getCurrentUser(userId)`.
6. AuthService truy vấn User từ Database.
7. Nếu không tìm thấy User, trả `401 INVALID_ACCESS_TOKEN`.
8. Kiểm tra trạng thái User và `deleted_at`.
9. Nếu User không ACTIVE hoặc đã soft-delete, trả `403 ACCOUNT_NOT_ACTIVE`.
10. Truy vấn Roles hiện tại từ Database.
11. Mapping sang CurrentUserResponse DTO.
12. Trả về `200 OK`.

---

## 7. Database Access Design

### 7.1. Query User Information

```sql
SELECT
    id,
    username,
    email,
    status,
    created_at,
    last_login_at
FROM identity.users
WHERE id = :userId
  AND deleted_at IS NULL;
```

Nếu không tìm thấy bản ghi, trả `401 INVALID_ACCESS_TOKEN`.

Sau khi tìm thấy, kiểm tra:

```text
user.status == ACTIVE
```

Nếu không thỏa mãn, trả `403 ACCOUNT_NOT_ACTIVE`.

### 7.2. Query User Roles

```sql
SELECT r.code
FROM identity.user_roles ur
JOIN identity.roles r
    ON r.id = ur.role_id
WHERE ur.user_id = :userId
  AND ur.deleted_at IS NULL
  AND r.deleted_at IS NULL
ORDER BY r.code;
```

Quy tắc:

- Không sử dụng Role Claims trong JWT làm dữ liệu Response.
- Chỉ lấy các liên kết User-Role còn hoạt động.
- Chỉ lấy các Role chưa bị soft-delete.
- Nếu không có kết quả, trả `roles: []`.

---

## 8. Security Rules

| Category | Rule |
|---|---|
| Authentication | Bắt buộc Bearer Access Token |
| JWT Signature | Phải hợp lệ |
| JWT Issuer | `shopsphere` |
| JWT Audience | `shopsphere-api` |
| JWT Expiration | Phải còn hạn |
| JWT Subject | Phải chứa User ID hợp lệ |
| Token Type | Phải là Access Token |
| User Status | Chỉ ACTIVE |
| Soft Delete | `deleted_at IS NULL` |
| User ID Source | JWT `sub` |
| Roles Source | Database |
| Authorization | Không yêu cầu Role cụ thể |
| Cache | Không sử dụng Shared Cache |
| Response Cache | `Cache-Control: no-store` |
| Audit | Không bắt buộc ghi Security Audit cho thao tác đọc này |

### 8.1. JWT Filter Responsibility

JWT Filter chỉ chịu trách nhiệm:

- Xác thực Access Token.
- Kiểm tra Signature, Issuer, Audience, Expiration và Token Type.
- Extract User ID từ `sub`.
- Thiết lập Authentication trong Security Context.

Không kiểm tra trạng thái ACTIVE của User một cách toàn cục tại JWT Filter.

Lý do: Các API có chính sách trạng thái khác nhau. Ví dụ Logout vẫn phải hoạt động với User LOCKED, DISABLED hoặc soft-deleted.

Việc kiểm tra trạng thái tài khoản được thực hiện tại Service hoặc Authorization Policy phù hợp với từng API.

### 8.2. Role Consistency

`/me` truy vấn Roles mới nhất từ Database.

Ví dụ:

1. User đăng nhập với Role `CUSTOMER`.
2. ADMIN gán thêm Role `STAFF`.
3. User gọi lại `/me`.
4. Response chứa `CUSTOMER` và `STAFF`.

Lưu ý:

JWT đã phát hành vẫn có thể chứa Role cũ trong thời gian còn hiệu lực 15 phút. Việc `/me` trả Role mới không tự động cập nhật JWT.

Đây là giới hạn nhất quán được chấp nhận trong MVP. Cần thiết kế riêng chiến lược Authorization và thu hồi quyền cho các API nhạy cảm.

---

## 9. Frontend Integration Rules

Frontend thực hiện:

1. Gửi Request với Access Token trong Authorization Header.
2. Không truyền User ID.
3. Nhận thông tin User và Roles từ Response.
4. Sử dụng dữ liệu để hiển thị thông tin tài khoản.
5. Có thể sử dụng Roles để điều khiển hiển thị giao diện.
6. Không xem việc ẩn nút hoặc menu là cơ chế bảo mật.
7. Backend luôn phải tự xác thực và kiểm tra quyền cho các thao tác được bảo vệ.

Nếu nhận `401`:
- Xử lý Access Token không hợp lệ hoặc hết hạn theo Authentication Flow.
- Có thể thực hiện Refresh Token Flow nếu phù hợp.
- Nếu Refresh thất bại, đưa User về màn hình Login.

Nếu nhận `403 ACCOUNT_NOT_ACTIVE`:
- Không tiếp tục sử dụng chức năng được bảo vệ.
- Xóa trạng thái đăng nhập phía Client.
- Hiển thị thông báo tài khoản không hoạt động.

---

## 10. Acceptance Criteria

| # | Scenario | Expected Result |
|---|---|---|
| 1 | Không có Access Token | 401 `MISSING_ACCESS_TOKEN` |
| 2 | JWT sai Signature | 401 `INVALID_ACCESS_TOKEN` |
| 3 | JWT hết hạn | 401 `ACCESS_TOKEN_EXPIRED` |
| 4 | JWT sai Issuer | 401 `INVALID_ACCESS_TOKEN` |
| 5 | JWT sai Audience | 401 `INVALID_ACCESS_TOKEN` |
| 6 | JWT không có `sub` hợp lệ | 401 `INVALID_ACCESS_TOKEN` |
| 7 | User không tồn tại | 401 `INVALID_ACCESS_TOKEN` |
| 8 | User LOCKED | 403 `ACCOUNT_NOT_ACTIVE` |
| 9 | User DISABLED | 403 `ACCOUNT_NOT_ACTIVE` |
| 10 | User soft-deleted | 403 `ACCOUNT_NOT_ACTIVE` |
| 11 | User ACTIVE | 200 OK |
| 12 | ADMIN thay đổi Roles | `/me` trả Roles mới nhất |
| 13 | User không có Role | `roles: []` |
| 14 | `last_login_at` NULL | Response trả `null` |
| 15 | Database lỗi | 500 hoặc 503 theo nguyên nhân |
| 16 | Response chứa Password Hash | Test phải thất bại |
| 17 | Response chứa Token | Test phải thất bại |
| 18 | Client truyền User ID khác | Không ảnh hưởng đến User được truy vấn |

---

## 11. Implementation Checklist

### Backend

- [ ] Khai báo `GET /api/v1/auth/me`.
- [ ] Cấu hình Authentication bắt buộc.
- [ ] Validate JWT theo JWT Security Rules.
- [ ] Extract User ID từ `sub`.
- [ ] Implement `AuthService.getCurrentUser(userId)`.
- [ ] Truy vấn User từ Identity Database.
- [ ] Kiểm tra `status = ACTIVE`.
- [ ] Kiểm tra `deleted_at IS NULL`.
- [ ] Truy vấn Roles từ Database.
- [ ] Mapping sang Response DTO.
- [ ] Xây dựng Error Response thống nhất.
- [ ] Thiết lập `Cache-Control: no-store`.
- [ ] Không trả dữ liệu nhạy cảm.

### Testing

- [ ] Test Success Response.
- [ ] Test Missing Token.
- [ ] Test Invalid Token.
- [ ] Test Expired Token.
- [ ] Test User Not Found.
- [ ] Test LOCKED / DISABLED.
- [ ] Test Soft Deleted User.
- [ ] Test Role Updates.
- [ ] Test Empty Roles.
- [ ] Test Null Last Login.
- [ ] Test Sensitive Fields Exclusion.
- [ ] Test Database Failure.

### Frontend

- [ ] Implement API Client.
- [ ] Gửi Bearer Access Token.
- [ ] Mapping Current User Response.
- [ ] Hiển thị thông tin User.
- [ ] Đồng bộ Roles.
- [ ] Xử lý 401 và 403.

---

## 12. Final Design Summary

| Component | Status |
|---|---|
| Request Contract | Approved |
| Response Contract | Approved |
| Error Response Contract | Approved |
| User Status Policy | Approved |
| Processing Flow | Approved |
| Database Query Design | Approved |
| Security Rules | Approved |
| Acceptance Criteria | Approved |

**Final Decision:**

`GET /api/v1/auth/me` là API yêu cầu Bearer Access Token hợp lệ, lấy User ID từ JWT `sub`, kiểm tra User phải ACTIVE và chưa soft-delete, truy vấn Roles trực tiếp từ Database, sau đó trả về thông tin User hiện tại theo Response Contract đã thống nhất.

**End of Specification – v1.0**