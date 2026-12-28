# ShopSphere – Get User Detail API Design

**Version:** 1.0  
**Status:** Approved  
**Module:** Identity & Access  
**API:** `GET /api/v1/users/{id}`

---

## 1. Overview

API lấy thông tin chi tiết của một User trong hệ thống ShopSphere.

| Attribute | Value |
|---|---|
| Method | GET |
| Endpoint | `/api/v1/users/{id}` |
| Authentication | Bearer Access Token required |
| Authorization | Permission `user:read` |
| Default authorized role | ADMIN |
| Request Body | None |
| Success Status | 200 OK |

### 1.1. Design Principles

- Backend chịu trách nhiệm xác thực và phân quyền.
- User ID được truyền qua Path Variable.
- User đã soft-delete không được truy vấn qua API này.
- User có trạng thái `LOCKED` hoặc `DISABLED` vẫn có thể được ADMIN xem chi tiết.
- Roles được truy vấn từ Database, không chỉ dựa vào JWT Claims.
- Không trả về thông tin xác thực hoặc dữ liệu bảo mật nội bộ.
- Response chứa dữ liệu cá nhân nên không được cache.

---

## 2. Request Contract

### 2.1. Endpoint

```http
GET /api/v1/users/{id}
```

### 2.2. Headers

```http
Authorization: Bearer <access-token>
Accept: application/json
```

### 2.3. Path Parameters

| Parameter | Type | Required | Description |
|---|---|---|---|
| `id` | UUID | Yes | ID của User cần xem chi tiết |

Example:

```http
GET /api/v1/users/550e8400-e29b-41d4-a716-446655440000
Authorization: Bearer <access-token>
```

### 2.4. Validation Rules

1. `id` bắt buộc phải có trong URL.
2. `id` phải đúng định dạng UUID.
3. UUID sai định dạng trả về `400 INVALID_UUID`.
4. Không sử dụng User ID từ Request Body hoặc Query Parameter để thay thế Path Variable.
5. API không có Request Body.

---

## 3. Authentication & Authorization

### 3.1. Authentication

- Bearer Access Token là bắt buộc.
- Access Token phải hợp lệ:
  - Signature.
  - Issuer.
  - Audience.
  - Expiration.
  - Token Type.
- User ID của người gọi được xác định từ JWT claim `sub`.
- Không nhận User ID của người gọi từ Client.

### 3.2. Authorization

- Yêu cầu permission `user:read`.
- Theo baseline RBAC hiện tại, `ADMIN` được cấp permission `user:read`.
- Backend kiểm tra permission, không dựa vào việc frontend ẩn/hiện chức năng.
- Authentication được kiểm tra trước Authorization.
- Permission được kiểm tra trước khi truy vấn User đích nhằm tránh dò tìm sự tồn tại của User khi không có quyền.

---

## 4. Response Contract

### 4.1. Success Response

HTTP Status: `200 OK`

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
    "updatedAt": "2026-12-25T08:30:00Z",
    "lastLoginAt": "2026-12-25T06:30:00Z",
    "passwordChangedAt": "2026-12-25T08:30:00Z"
  },
  "timestamp": "2026-12-28T07:00:00Z"
}
```

### 4.2. Field Definitions

| Field | Type | Nullable | Description |
|---|---|---|---|
| `success` | Boolean | No | Kết quả xử lý |
| `data.id` | UUID | No | ID của User |
| `data.username` | String | No | Tên đăng nhập |
| `data.email` | String | No | Email |
| `data.status` | String | No | `ACTIVE`, `LOCKED`, `DISABLED` |
| `data.roles` | Array[String] | No | Danh sách Role Code đang được gán |
| `data.createdAt` | DateTime | No | Thời điểm tạo User |
| `data.updatedAt` | DateTime | No | Thời điểm cập nhật gần nhất |
| `data.lastLoginAt` | DateTime | Yes | Lần đăng nhập thành công gần nhất |
| `data.passwordChangedAt` | DateTime | Yes | Thời điểm đổi mật khẩu gần nhất |
| `timestamp` | DateTime | No | Thời điểm server tạo Response |

### 4.3. Response Business Rules

- `roles` chỉ chứa Role có liên kết `user_roles` đang hoạt động và Role chưa soft-delete.
- Nếu User không có Role hợp lệ, trả về `roles: []`.
- `lastLoginAt` là `null` nếu User chưa từng đăng nhập thành công hoặc chưa có dữ liệu.
- `passwordChangedAt` là `null` nếu chưa có dữ liệu thay đổi mật khẩu.
- Các trường thời gian sử dụng UTC và định dạng ISO-8601.
- User ở trạng thái `ACTIVE`, `LOCKED` hoặc `DISABLED` đều có thể được trả về `200 OK` nếu không soft-delete và người gọi có quyền.

### 4.4. Sensitive Fields Excluded

Tuyệt đối không trả về:

- `password_hash`
- `failed_login_attempts`
- `locked_until`
- `deleted_at`
- `version`
- Refresh Token.
- Access Token.
- Thông tin phiên đăng nhập.
- Audit internals hoặc metadata bảo mật nội bộ.

### 4.5. Cache Policy

Response phải có header:

```http
Cache-Control: no-store
```

---

## 5. Error Response Contract

### 5.1. Error Codes

| HTTP Status | Error Code | Condition |
|---|---|---|
| 400 | `INVALID_UUID` | `{id}` không đúng định dạng UUID |
| 400 | `INVALID_REQUEST` | Request không hợp lệ |
| 401 | `MISSING_ACCESS_TOKEN` | Không gửi Access Token |
| 401 | `INVALID_ACCESS_TOKEN` | Access Token không hợp lệ |
| 401 | `ACCESS_TOKEN_EXPIRED` | Access Token hết hạn |
| 401 | `UNSUPPORTED_TOKEN_TYPE` | Token không đúng loại Access Token |
| 403 | `FORBIDDEN` | Người gọi không có permission `user:read` |
| 404 | `USER_NOT_FOUND` | User không tồn tại hoặc đã soft-delete |
| 429 | `TOO_MANY_REQUESTS` | Vượt quá Rate Limit |
| 500 | `INTERNAL_SERVER_ERROR` | Lỗi xử lý nội bộ |
| 503 | `SERVICE_UNAVAILABLE` | Database hoặc dependency không khả dụng |

### 5.2. Error Response Format

```json
{
  "success": false,
  "error": {
    "code": "USER_NOT_FOUND",
    "message": "User not found."
  },
  "timestamp": "2026-12-28T07:30:00Z"
}
```

### 5.3. Error Handling Rules

- UUID sai định dạng: `400 INVALID_UUID`.
- UUID hợp lệ nhưng User không tồn tại: `404 USER_NOT_FOUND`.
- User đã soft-delete: `404 USER_NOT_FOUND`.
- User `LOCKED`: Không phải lỗi, vẫn trả `200 OK`.
- User `DISABLED`: Không phải lỗi, vẫn trả `200 OK`.
- Người gọi không có `user:read`: `403 FORBIDDEN`.
- Không tiết lộ SQL, cấu trúc Database, Stack Trace hoặc thông tin nội bộ.
- Error Response không chứa dữ liệu nhạy cảm.
- Áp dụng `Cache-Control: no-store`.

---

## 6. Processing Flow

```text
Client
  |
  | GET /api/v1/users/{id}
  | Authorization: Bearer <access-token>
  v
Spring Security
  |
  | Validate Access Token
  v
Permission Check
  |
  | Check user:read
  v
UserController
  |
  | Validate UUID Path Variable
  v
UserService
  |
  | Find User by ID
  | Exclude soft-deleted User
  | Load active Roles
  v
UserRepository
  |
  v
PostgreSQL
  |
  v
Map to UserDetailResponse
  |
  v
Return 200 OK
```

### 6.1. Detailed Processing Steps

1. Client gửi `GET /api/v1/users/{id}` kèm Bearer Access Token.
2. Spring Security xác thực Access Token.
3. Backend kiểm tra permission `user:read`.
4. Backend validate Path Variable `{id}` là UUID hợp lệ.
5. `UserService` truy vấn User theo ID và loại trừ User đã soft-delete.
6. Nếu không tìm thấy User, trả `404 USER_NOT_FOUND`.
7. Nếu tìm thấy, truy vấn các Role đang hoạt động của User.
8. Map dữ liệu sang `UserDetailResponse`, không trả trực tiếp Entity.
9. Trả `200 OK` cùng header `Cache-Control: no-store`.

**Implementation Note:**

Thứ tự validation UUID và permission có thể được hiện thực theo cơ chế routing/security của Spring. Tuy nhiên, phải bảo đảm người không có quyền không thể truy cập dữ liệu User đích. Lỗi xác thực token phải được xử lý trước khi truy cập dữ liệu nghiệp vụ.

---

## 7. Data Access & Module Boundaries

- API thuộc Identity & Access module.
- Chỉ sử dụng Repository thuộc Identity & Access để đọc:
  - `users`
  - `user_roles`
  - `roles`
- Không truy cập Repository hoặc bảng thuộc module khác.
- Không trả trực tiếp JPA Entity ra ngoài Controller.
- Chỉ lấy Role có association đang hoạt động và Role chưa soft-delete.
- User đã soft-delete phải được loại trừ khỏi truy vấn chi tiết.

---

## 8. Acceptance Criteria

| # | Scenario | Expected Result |
|---|---|---|
| 1 | ADMIN có `user:read`, UUID hợp lệ, User ACTIVE | `200 OK` |
| 2 | ADMIN có `user:read`, User LOCKED | `200 OK`, status LOCKED |
| 3 | ADMIN có `user:read`, User DISABLED | `200 OK`, status DISABLED |
| 4 | Không gửi Access Token | `401 MISSING_ACCESS_TOKEN` |
| 5 | Access Token không hợp lệ | `401 INVALID_ACCESS_TOKEN` |
| 6 | Access Token hết hạn | `401 ACCESS_TOKEN_EXPIRED` |
| 7 | Token sai loại | `401 UNSUPPORTED_TOKEN_TYPE` |
| 8 | Người gọi không có `user:read` | `403 FORBIDDEN` |
| 9 | Path ID sai định dạng UUID | `400 INVALID_UUID` |
| 10 | UUID hợp lệ nhưng User không tồn tại | `404 USER_NOT_FOUND` |
| 11 | User đã soft-delete | `404 USER_NOT_FOUND` |
| 12 | User có nhiều Role đang hoạt động | Trả đầy đủ Role Code |
| 13 | User không có Role đang hoạt động | `roles: []` |
| 14 | User chưa từng đăng nhập | `lastLoginAt: null` |
| 15 | `passwordChangedAt` chưa có dữ liệu | `passwordChangedAt: null` |
| 16 | Response thành công | Không chứa sensitive fields |
| 17 | Response thành công hoặc lỗi | Có `Cache-Control: no-store` |

---

## 9. Implementation Checklist

- [ ] Khai báo `GET /api/v1/users/{id}` trong UserController.
- [ ] Validate Path Variable UUID.
- [ ] Bảo vệ endpoint bằng permission `user:read`.
- [ ] Tạo query lấy User theo ID, loại trừ soft-deleted.
- [ ] Trả `404 USER_NOT_FOUND` nếu không tìm thấy.
- [ ] Lấy danh sách Role đang hoạt động.
- [ ] Tạo `UserDetailResponse` DTO, không trả Entity.
- [ ] Chuẩn hóa Error Response theo contract.
- [ ] Thiết lập `Cache-Control: no-store`.
- [ ] Viết Unit Tests cho UserService.
- [ ] Viết Integration Tests cho Controller, Security và Repository.
- [ ] Kiểm tra không rò rỉ dữ liệu nhạy cảm.

---

## 10. Approved Decisions

Các quyết định sau đã được xác nhận:

1. Endpoint là `GET /api/v1/users/{id}`.
2. Bearer Access Token bắt buộc.
3. Permission bắt buộc là `user:read`; Role mặc định có quyền là `ADMIN`.
4. `{id}` phải là UUID hợp lệ.
5. User không tồn tại hoặc đã soft-delete trả `404 USER_NOT_FOUND`.
6. User `LOCKED` hoặc `DISABLED` vẫn trả `200 OK` cùng thông tin trạng thái.
7. Response bao gồm ID, username, email, status, roles, createdAt, updatedAt, lastLoginAt và passwordChangedAt.
8. Roles được lấy từ Database qua các association đang hoạt động và Role chưa soft-delete.
9. Không trả về sensitive fields.
10. Error Contract sử dụng các mã lỗi tại Mục 5.
11. Response sử dụng `Cache-Control: no-store`.

---

**End of document**