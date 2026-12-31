# ShopSphere – Create Role API Design

**Document:** Role Management – Create Role  
**API:** `POST /api/v1/roles`  
**Version:** 1.0  
**Status:** Design Baseline

---

## 1. Mục tiêu

API cho phép ADMIN tạo Custom Role trong hệ thống ShopSphere.

Mục đích:

- Tạo Role mới để phục vụ quản lý phân quyền người dùng.
- Hỗ trợ mở rộng RBAC mà không cần sửa các System Role.
- Làm nền tảng cho chức năng gán Permission vào Role.
- Phục vụ chức năng gán Role cho User trong tương lai.

### 1.1. Nguyên tắc thiết kế

- Chỉ cho phép tạo Custom Role.
- Không cho phép Client tạo System Role.
- Không cho phép Client tự gán Permission khi tạo Role.
- Role mới tạo chưa có Permission.
- ADMIN sẽ cấu hình Permission qua API riêng.
- Backend chịu trách nhiệm sinh ID, thiết lập trạng thái và ghi Audit.

## 2. API Overview

| Thuộc tính | Giá trị |
|---|---|
| HTTP Method | POST |
| Endpoint | `/api/v1/roles` |
| Module | Identity & Access |
| Authentication | Bearer Access Token |
| Authorization | ADMIN + `role:manage` |
| Content-Type | `application/json` |
| Request Body | JSON |
| Success Status | `201 Created` |

### 2.1. Authentication

Client phải gửi Access Token hợp lệ:

```http
POST /api/v1/roles HTTP/1.1
Authorization: Bearer <access-token>
Content-Type: application/json
```

### 2.2. Authorization

Chỉ ADMIN có Permission `role:manage` được phép tạo Role.

Quy tắc:

- ADMIN phải có `role:manage`.
- STAFF không được truy cập.
- CUSTOMER không được truy cập.
- `role:manage` là Permission quản lý Role.
- Không tin tưởng Role hoặc Permission do Client gửi lên.

## 3. Request Contract

### 3.1. Request Body

```json
{
  "code": "ORDER_MANAGER",
  "name": "Order Manager",
  "description": "Manage customer orders"
}
```

### 3.2. Request Fields

| Field | Type | Required | Validation | Description |
|---|---|---|---|---|
| `code` | String | Yes | 4–50 ký tự | Mã Role |
| `name` | String | Yes | 1–100 ký tự | Tên Role |
| `description` | String | No | Tối đa 255 ký tự | Mô tả Role |

### 3.3. Fields không được phép gửi

| Field | Lý do |
|---|---|
| `id` | Backend tự sinh UUID |
| `isSystem` | Backend tự thiết lập `false` |
| `isAssignable` | Backend tự thiết lập `true` |
| `permissions` | Quản lý qua API riêng |
| `createdAt` | Backend tự quản lý |
| `updatedAt` | Backend tự quản lý |
| `deletedAt` | Backend tự quản lý |

Nếu Client gửi field không được hỗ trợ, trả về:

`400 UNSUPPORTED_FIELD`

## 4. Data Normalization Rules

Backend chuẩn hóa dữ liệu trước khi thực hiện Validation và kiểm tra Uniqueness.

| Field | Quy tắc |
|---|---|
| `code` | Trim khoảng trắng đầu/cuối, chuyển thành UPPERCASE |
| `name` | Trim khoảng trắng đầu/cuối, giữ nguyên chữ hoa/thường |
| `description` | Trim khoảng trắng đầu/cuối; chuỗi rỗng sau trim chuyển thành `null` |

### 4.1. Normalization Example

Request:

```json
{
  "code": "  order_manager  ",
  "name": "  Order Manager  ",
  "description": "  Manage customer orders  "
}
```

Sau chuẩn hóa:

```json
{
  "code": "ORDER_MANAGER",
  "name": "Order Manager",
  "description": "Manage customer orders"
}
```

### 4.2. Lưu ý

- Validation và kiểm tra uniqueness được thực hiện sau chuẩn hóa.
- Không tự động thay khoảng trắng bên trong `code` bằng `_`.
- Không tự ý thay đổi nội dung `name` ngoài việc trim đầu/cuối.
- Không trim hoặc biến đổi giá trị thành `null` đối với những trường không được phép.

## 5. Request Validation Rules

### 5.1. Code Validation

Sau khi trim và chuyển UPPERCASE, `code` phải thỏa mãn:

```regex
^[A-Z0-9_]{4,50}$
```

Ví dụ hợp lệ:

- `ORDER_MANAGER`
- `PRODUCT_ADMIN`
- `CUSTOMER_SUPPORT`
- `STAFF_LEVEL_1`

Ví dụ không hợp lệ:

- `ORD` – dưới 4 ký tự.
- `ORDER-MANAGER` – chứa dấu `-`.
- `ORDER MANAGER` – chứa khoảng trắng.
- `ORDER@MANAGER` – chứa ký tự đặc biệt.

### 5.2. Name Validation

- Bắt buộc.
- Không được `null`.
- Trim khoảng trắng đầu/cuối.
- Sau trim phải có ít nhất 1 ký tự.
- Tối đa 100 ký tự.

### 5.3. Description Validation

- Không bắt buộc.
- Cho phép `null`.
- Tối đa 255 ký tự.
- Chuỗi rỗng hoặc chỉ có khoảng trắng sau trim được chuẩn hóa thành `null`.

### 5.4. Request Validation & Edge Cases

| Trường hợp | Expected Result |
|---|---|
| Không gửi Request Body | `400 INVALID_REQUEST` |
| Request Body rỗng `{}` | `400 VALIDATION_ERROR` |
| `code` bị thiếu hoặc `null` | `400 VALIDATION_ERROR` |
| `code` dưới 4 hoặc trên 50 ký tự | `400 VALIDATION_ERROR` |
| `code` chứa ký tự không hợp lệ | `400 VALIDATION_ERROR` |
| `name` bị thiếu hoặc `null` | `400 VALIDATION_ERROR` |
| `name` rỗng sau trim | `400 VALIDATION_ERROR` |
| `name` vượt 100 ký tự | `400 VALIDATION_ERROR` |
| `description` vượt 255 ký tự | `400 VALIDATION_ERROR` |
| `description = null` | Chấp nhận |
| `description = ""` | Chuẩn hóa thành `null` |
| Gửi field không hỗ trợ | `400 UNSUPPORTED_FIELD` |
| `code` trùng Role hiện có | `409 ROLE_CODE_ALREADY_EXISTS` |
| `code` trùng Role đã soft-delete | `409 ROLE_CODE_ALREADY_EXISTS` |
| `code` trùng System Role | `409 ROLE_CODE_ALREADY_EXISTS` |

### 5.5. Unknown Fields

Không cho phép Client gửi các trường ngoài Request Contract.

Ví dụ:

```json
{
  "code": "ORDER_MANAGER",
  "name": "Order Manager",
  "isSystem": true,
  "isAssignable": false,
  "permissions": ["order:read"]
}
```

Expected Result:

`400 UNSUPPORTED_FIELD`

Backend không được âm thầm bỏ qua những field này.

## 6. Role Code Uniqueness Rules

`code` là định danh logic của Role trong hệ thống RBAC.

Các quy tắc:

1. `code` phải duy nhất, không phân biệt chữ hoa/thường.
2. Không cho phép tạo Role có `code` trùng System Role (`ADMIN`, `STAFF`, `CUSTOMER`).
3. Không cho phép tái sử dụng `code` của Role đã soft-delete.
4. Nếu `code` đã tồn tại, trả về `409 ROLE_CODE_ALREADY_EXISTS`.
5. Database phải có Unique Index bảo vệ tính duy nhất.

### 6.1. Database Unique Index

```sql
CREATE UNIQUE INDEX uq_roles_code
ON identity.roles (UPPER(code));
```

Không sử dụng điều kiện:

```sql
WHERE deleted_at IS NULL
```

Mục đích: giữ `code` đã bị soft-delete không thể được tái sử dụng.

### 6.2. Concurrent Request

Nếu hai ADMIN đồng thời tạo Role có cùng `code`:

- Chỉ một request được phép tạo thành công.
- Request còn lại nhận `409 ROLE_CODE_ALREADY_EXISTS`.
- Database Unique Index là lớp bảo vệ cuối cùng.
- Không trả về `500 INTERNAL_SERVER_ERROR` trong trường hợp duplicate do concurrent request.

## 7. System Role Protection Rules

API chỉ tạo Custom Role.

### 7.1. Default Values

Backend luôn thiết lập:

```text
is_system = FALSE
is_assignable = TRUE
deleted_at = NULL
```

### 7.2. Các quy tắc bảo vệ

- Không cho phép Client truyền `isSystem`.
- Không cho phép Client truyền `isAssignable`.
- Không cho phép tạo Role trùng code với System Role.
- Không cho phép tạo Role có quyền ADMIN hoặc tự động kế thừa quyền ADMIN.
- Không tự động gán Permission cho Role mới.
- Việc gán Permission thực hiện qua API riêng.

### 7.3. Phân biệt các nghiệp vụ

| Nghiệp vụ | API |
|---|---|
| Tạo Role | `POST /api/v1/roles` |
| Danh sách Role | `GET /api/v1/roles` |
| Gán Permission cho Role | API riêng trong Role Management |
| Gán Role cho User | API riêng trong User Management |

## 8. Response Contract

### 8.1. Success Response

**HTTP Status:** `201 Created`

```json
{
  "success": true,
  "data": {
    "id": "770e8400-e29b-41d4-a716-446655440000",
    "code": "ORDER_MANAGER",
    "name": "Order Manager",
    "description": "Manage customer orders",
    "isSystem": false,
    "isAssignable": true,
    "createdAt": "2026-12-31T01:30:00Z",
    "updatedAt": "2026-12-31T01:30:00Z"
  },
  "timestamp": "2026-12-31T01:30:00Z"
}
```

### 8.2. Response Fields

| Field | Type | Nullable | Description |
|---|---|---|---|
| `id` | UUID | No | ID do Backend sinh |
| `code` | String | No | Code sau chuẩn hóa |
| `name` | String | No | Name sau chuẩn hóa |
| `description` | String | Yes | Mô tả Role |
| `isSystem` | Boolean | No | Luôn là `false` |
| `isAssignable` | Boolean | No | Luôn là `true` |
| `createdAt` | DateTime | No | Thời điểm tạo |
| `updatedAt` | DateTime | No | Thời điểm cập nhật |

### 8.3. Response Rules

- Không trả về Permission.
- Không trả về `deletedAt`.
- Không trả về thông tin nội bộ hoặc Audit.
- Không trả về Entity trực tiếp.
- Sử dụng Response DTO.
- Thời gian UTC, định dạng ISO-8601.

### 8.4. Response Headers

```http
HTTP/1.1 201 Created
Location: /api/v1/roles/770e8400-e29b-41d4-a716-446655440000
Cache-Control: no-store
```

## 9. Error Contract

### 9.1. Error Codes

| HTTP Status | Error Code | Description |
|---|---|---|
| 400 | `INVALID_REQUEST` | Request không hợp lệ |
| 400 | `VALIDATION_ERROR` | Dữ liệu không đạt validation |
| 400 | `UNSUPPORTED_FIELD` | Request chứa field không được hỗ trợ |
| 401 | `MISSING_ACCESS_TOKEN` | Không gửi Access Token |
| 401 | `INVALID_ACCESS_TOKEN` | Access Token không hợp lệ |
| 401 | `ACCESS_TOKEN_EXPIRED` | Access Token hết hạn |
| 401 | `UNSUPPORTED_TOKEN_TYPE` | Token không đúng loại Access Token |
| 403 | `FORBIDDEN` | Không có quyền `role:manage` |
| 409 | `ROLE_CODE_ALREADY_EXISTS` | Role Code đã tồn tại hoặc từng được sử dụng |
| 429 | `TOO_MANY_REQUESTS` | Vượt giới hạn request |
| 500 | `INTERNAL_SERVER_ERROR` | Lỗi hệ thống |
| 503 | `SERVICE_UNAVAILABLE` | Dịch vụ tạm thời không khả dụng |

### 9.2. Error Response Example

```json
{
  "success": false,
  "error": {
    "code": "ROLE_CODE_ALREADY_EXISTS",
    "message": "Role code already exists."
  },
  "timestamp": "2026-12-31T01:30:00Z"
}
```

### 9.3. Error Handling Rules

- Authentication được kiểm tra trước Authorization.
- Authorization được kiểm tra trước xử lý nghiệp vụ.
- Kiểm tra uniqueness sau chuẩn hóa `code`.
- Database Unique Constraint bảo vệ trường hợp concurrent request.
- Duplicate do concurrent request trả về `409 ROLE_CODE_ALREADY_EXISTS`.
- Không trả về SQL, stack trace hoặc thông tin nội bộ.

## 10. Database Design

Sử dụng bảng:

`identity.roles`

### 10.1. Table Structure

| Column | Type | Constraint | Description |
|---|---|---|---|
| `id` | UUID | PK, NOT NULL | Role ID |
| `code` | VARCHAR(50) | NOT NULL | Role Code |
| `name` | VARCHAR(100) | NOT NULL | Role Name |
| `description` | VARCHAR(255) | NULL | Role Description |
| `is_system` | BOOLEAN | NOT NULL DEFAULT FALSE | System Role |
| `is_assignable` | BOOLEAN | NOT NULL DEFAULT TRUE | Cho phép gán User |
| `created_at` | TIMESTAMPTZ | NOT NULL | Thời điểm tạo |
| `updated_at` | TIMESTAMPTZ | NOT NULL | Thời điểm cập nhật |
| `deleted_at` | TIMESTAMPTZ | NULL | Soft Delete |

### 10.2. Unique Index

```sql
CREATE UNIQUE INDEX uq_roles_code
ON identity.roles (UPPER(code));
```

### 10.3. Database Rules

- UUID được Backend sinh.
- `code` có Unique Index.
- `is_system = FALSE`.
- `is_assignable = TRUE`.
- `deleted_at = NULL`.
- Không tạo Permission khi tạo Role.
- Không tạo association trong `role_permissions` khi tạo Role.
- Sử dụng Flyway quản lý Database Migration.

### 10.4. Module Boundary

- Không tạo Foreign Key sang schema khác.
- Quan hệ `role_permissions` và `user_roles` thuộc cùng Identity schema có thể sử dụng Foreign Key.
- Không truy cập Repository của Module khác.

## 11. Transaction & Audit Logging

### 11.1. Transaction Flow

Thực hiện trong một Database Transaction:

1. Xác thực Access Token.
2. Kiểm tra ADMIN và Permission `role:manage`.
3. Validate Request Body.
4. Chuẩn hóa dữ liệu.
5. Kiểm tra Role Code đã tồn tại.
6. Tạo Role mới.
7. Ghi Audit Event.
8. Commit Transaction.
9. Trả về `201 Created`.

Nếu tạo Role hoặc ghi Audit thất bại, toàn bộ Transaction phải rollback.

### 11.2. Audit Event

Event Type:

`ROLE_CREATED`

Sử dụng bảng `user_security_events` hiện có của Identity & Access Module nếu schema đáp ứng.

| Field | Value |
|---|---|
| `user_id` | NULL hoặc không áp dụng |
| `actor_user_id` | ID ADMIN thực hiện |
| `event_type` | `ROLE_CREATED` |
| `result` | `SUCCESS` |
| `created_at` | UTC timestamp |

### 11.3. Audit Metadata

```json
{
  "roleId": "770e8400-e29b-41d4-a716-446655440000",
  "roleCode": "ORDER_MANAGER",
  "roleName": "Order Manager",
  "isSystem": false
}
```

### 11.4. Audit Rules

- Tạo Role và ghi Audit trong cùng Transaction.
- Không ghi Audit SUCCESS nếu tạo Role thất bại.
- Không ghi Access Token, Refresh Token hoặc dữ liệu nhạy cảm.
- Audit là append-only.
- Không cần tạo bảng Audit riêng nếu bảng hiện tại đáp ứng được nhu cầu.

## 12. Rate Limiting & Security

### 12.1. Rate Limiting Policy

| Scope | Limit |
|---|---|
| Theo User ID | 10 requests/phút |
| Theo IP | 30 requests/phút |

Nếu vượt giới hạn:

```http
HTTP/1.1 429 Too Many Requests
Retry-After: 60
```

### 12.2. Implementation

- Local, một instance: In-memory Rate Limiter.
- Multi-instance: Redis Rate Limiter.
- Chỉ tin tưởng `X-Forwarded-For` từ Trusted Proxy.

### 12.3. Security Rules

- Bắt buộc Bearer Access Token.
- Chỉ ADMIN có `role:manage`.
- Validate toàn bộ Request Body.
- Sử dụng Parameterized Query/JPA để tránh SQL Injection.
- Không log Access Token, Refresh Token.
- Response có `Cache-Control: no-store`.
- Không tin tưởng dữ liệu phân quyền từ Client.

## 13. Acceptance Criteria

| STT | Test Scenario | Expected Result |
|---|---|---|
| 1 | ADMIN có `role:manage` tạo Role hợp lệ | `201 Created` |
| 2 | ADMIN không có `role:manage` | `403 FORBIDDEN` |
| 3 | STAFF gọi API | `403 FORBIDDEN` |
| 4 | CUSTOMER gọi API | `403 FORBIDDEN` |
| 5 | Không gửi Access Token | `401 MISSING_ACCESS_TOKEN` |
| 6 | Access Token hết hạn | `401 ACCESS_TOKEN_EXPIRED` |
| 7 | Không gửi Request Body | `400 INVALID_REQUEST` |
| 8 | Request Body rỗng | `400 VALIDATION_ERROR` |
| 9 | Thiếu `code` hoặc `name` | `400 VALIDATION_ERROR` |
| 10 | `code` không hợp lệ | `400 VALIDATION_ERROR` |
| 11 | `name` vượt 100 ký tự | `400 VALIDATION_ERROR` |
| 12 | `description` vượt 255 ký tự | `400 VALIDATION_ERROR` |
| 13 | `code` chứa khoảng trắng đầu/cuối | Chuẩn hóa thành công |
| 14 | `code` chứa chữ thường | Chuyển thành UPPERCASE |
| 15 | `code` trùng Role hiện có | `409 ROLE_CODE_ALREADY_EXISTS` |
| 16 | `code` trùng Role đã soft-delete | `409 ROLE_CODE_ALREADY_EXISTS` |
| 17 | `code` trùng System Role | `409 ROLE_CODE_ALREADY_EXISTS` |
| 18 | Gửi `isSystem` hoặc `isAssignable` | `400 UNSUPPORTED_FIELD` |
| 19 | Gửi `permissions` | `400 UNSUPPORTED_FIELD` |
| 20 | Nhiều request tạo cùng `code` đồng thời | Chỉ một request thành công |
| 21 | Audit ghi thành công | Có `ROLE_CREATED` |
| 22 | Audit thất bại | Transaction rollback |
| 23 | Vượt Rate Limit | `429 TOO_MANY_REQUESTS` |
| 24 | Database xảy ra lỗi | `500 INTERNAL_SERVER_ERROR` |

### 13.1. Additional Test Cases

- Kiểm tra Role mới có `isSystem = false`.
- Kiểm tra Role mới có `isAssignable = true`.
- Kiểm tra Role mới chưa có Permission.
- Kiểm tra `createdAt` và `updatedAt` sử dụng UTC ISO-8601.
- Kiểm tra Response có Header `Location`.
- Kiểm tra Response có `Cache-Control: no-store`.
- Kiểm tra không có dữ liệu nhạy cảm trong Audit.
- Kiểm tra Role và Audit được tạo trong cùng Transaction.

## 14. Implementation Checklist

### Backend

- [ ] Tạo hoặc cập nhật `RoleController`.
- [ ] Implement `POST /api/v1/roles`.
- [ ] Tạo `CreateRoleRequest`.
- [ ] Tạo `RoleResponse`.
- [ ] Implement `RoleService`.
- [ ] Implement `RoleRepository`.
- [ ] Implement chuẩn hóa dữ liệu.
- [ ] Implement Validation.
- [ ] Implement kiểm tra trùng Role Code.
- [ ] Xử lý Database Unique Constraint.
- [ ] Thiết lập `is_system = false`.
- [ ] Thiết lập `is_assignable = true`.
- [ ] Ghi Audit `ROLE_CREATED`.
- [ ] Đảm bảo Transaction rollback khi Audit thất bại.
- [ ] Implement Authorization `role:manage`.
- [ ] Cấu hình Error Handling.
- [ ] Cấu hình Rate Limiting.
- [ ] Cấu hình Response Headers.
- [ ] Không trả về Entity trực tiếp.

### Testing

- [ ] Unit Test cho Service.
- [ ] Unit Test cho Validation.
- [ ] Integration Test cho Repository.
- [ ] Integration Test cho Controller.
- [ ] Test Authentication.
- [ ] Test Authorization.
- [ ] Test Duplicate Role Code.
- [ ] Test Soft-deleted Role Code.
- [ ] Test Concurrent Requests.
- [ ] Test Transaction Rollback.
- [ ] Test Audit Logging.
- [ ] Test Rate Limiting.

### Documentation

- [ ] Cập nhật Swagger/OpenAPI.
- [ ] Cập nhật Role Management API Design.
- [ ] Cập nhật Permission Catalog với `role:manage`.

## 15. Future Considerations

Các chức năng chưa thuộc phạm vi API tạo Role:

- Update Role.
- Soft Delete Role.
- Get Role Detail.
- Gán Permission cho Role.
- Thu hồi Permission khỏi Role.
- Quản lý Role và Permission theo UI.
- Cache Permission/Role khi hệ thống mở rộng.

Những chức năng này sẽ được thiết kế thành API riêng để đảm bảo Single Responsibility và phân định rõ nghiệp vụ.

---

**End of Document**