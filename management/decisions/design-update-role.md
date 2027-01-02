# ShopSphere – Update Role API Design

**Version:** 1.0  
**Status:** Approved  
**Method:** PATCH  
**Endpoint:** `/api/v1/roles/{id}`

---

## 1. Overview

API cho phép ADMIN cập nhật thông tin của một Custom Role trong hệ thống ShopSphere.

### 1.1. Authentication

- Bearer Access Token bắt buộc.
- Caller phải có Role `ADMIN`.
- Caller phải có Permission `role:manage`.
- Backend chịu trách nhiệm xác thực và phân quyền.

### 1.2. Authorization

Chỉ ADMIN có `role:manage` mới được cập nhật Role.

Các Role `ADMIN`, `STAFF`, `CUSTOMER` là System Role và không được phép cập nhật thông qua API này.

---

## 2. API Specification

| Property | Value |
|---|---|
| Method | PATCH |
| Endpoint | `/api/v1/roles/{id}` |
| Authentication | Bearer Access Token |
| Authorization | ADMIN + `role:manage` |
| Content-Type | `application/json` |
| Success Status | `200 OK` |

### 2.1. Path Parameter

| Field | Type | Required | Description |
|---|---|---|---|
| id | UUID | Yes | ID của Role cần cập nhật |

Nếu ID không đúng UUID, trả về `400 INVALID_UUID`.

---

## 3. Request Contract

### 3.1. Request Body

```json
{
  "name": "Order Supervisor",
  "description": "Supervise customer orders",
  "isAssignable": true
}
```

### 3.2. Supported Fields

| Field | Type | Required | Description |
|---|---|---|---|
| name | String | Optional | Tên Role |
| description | String / null | Optional | Mô tả Role |
| isAssignable | Boolean | Optional | Cho phép gán Role cho User |

Chỉ được cập nhật các field trên.

### 3.3. Unsupported Fields

Các field sau không được phép cập nhật:

- `id`
- `code`
- `isSystem`
- `permissions`
- `createdAt`
- `updatedAt`
- `deletedAt`
- Các field nội bộ khác.

Nếu Request chứa field không hỗ trợ, trả về:

`400 UNSUPPORTED_FIELD`

### 3.4. PATCH Semantics

| Trường hợp | Xử lý |
|---|---|
| Field không được gửi | Giữ nguyên giá trị hiện tại |
| name = null | Reject |
| name = "" | Reject |
| name chỉ chứa whitespace | Reject |
| description = null | Cho phép, xóa mô tả |
| description = "" | Chuẩn hóa thành null |
| description chỉ chứa whitespace | Chuẩn hóa thành null |
| isAssignable = null | Reject |
| Request Body = {} | Reject |
| Field không hỗ trợ | Reject |

Backend phải phân biệt được:
- Field không xuất hiện trong JSON.
- Field xuất hiện với giá trị `null`.

Có thể sử dụng presence-aware DTO hoặc Jackson `JsonNode` để xử lý chính xác.

### 3.5. Normalization

**name**
- Trim khoảng trắng đầu và cuối.
- Giữ nguyên chữ hoa/thường.
- Giữ nguyên khoảng trắng bên trong.
- Sau trim phải có 1–100 ký tự.

**description**
- Trim khoảng trắng đầu và cuối.
- Tối đa 255 ký tự sau trim.
- Chuỗi rỗng chuyển thành `null`.
- Cho phép `null`.

**isAssignable**
- Chỉ chấp nhận Boolean `true` hoặc `false`.
- Không chấp nhận `null`.

---

## 4. Business Rules

### 4.1. Role Protection

Chỉ Custom Role được phép cập nhật.

Điều kiện:

```text
is_system = false
deleted_at IS NULL
```

System Roles không được cập nhật:

- ADMIN
- STAFF
- CUSTOMER

`code` bất biến sau khi tạo.

Permissions được quản lý bằng API riêng, không cập nhật thông qua API này.

### 4.2. isAssignable Behavior

**Trường hợp 1: true → false**

- Không cho phép gán Role mới.
- Không tự động thu hồi Role khỏi User hiện tại.
- User đang sở hữu Role vẫn giữ Role.
- Các API gán Role cho User phải kiểm tra `isAssignable`.

**Trường hợp 2: false → true**

- Cho phép gán Role trở lại.
- Không tự động gán Role cho User.

**Trường hợp 3: Giá trị không thay đổi**

- Không cập nhật field đó.
- Không tạo Audit Event nếu toàn bộ Request không có thay đổi.

### 4.3. No-op Update

Nếu các giá trị sau normalization giống dữ liệu hiện tại:

- Không thực hiện UPDATE Database.
- Không thay đổi `updated_at`.
- Không tăng `version`.
- Không ghi Audit Event.
- Vẫn trả về `200 OK` với Role hiện tại.

### 4.4. Partial Update

Nếu chỉ gửi một field, các field còn lại phải giữ nguyên.

Ví dụ:

```json
{
  "name": "Order Supervisor"
}
```

Chỉ cập nhật `name`.

---

## 5. Response Contract

### 5.1. Success Response

HTTP `200 OK`

```json
{
  "success": true,
  "data": {
    "id": "770e8400-e29b-41d4-a716-446655440000",
    "code": "ORDER_MANAGER",
    "name": "Order Supervisor",
    "description": "Supervise customer orders",
    "isSystem": false,
    "isAssignable": true,
    "createdAt": "2026-12-20T08:30:00Z",
    "updatedAt": "2026-12-31T08:30:00Z"
  },
  "timestamp": "2026-12-31T08:30:00Z"
}
```

### 5.2. Response Fields

| Field | Type | Description |
|---|---|---|
| id | UUID | Role ID |
| code | String | Role Code |
| name | String | Role Name |
| description | String / null | Role Description |
| isSystem | Boolean | System Role flag |
| isAssignable | Boolean | Assignable flag |
| createdAt | DateTime | Creation timestamp |
| updatedAt | DateTime | Last update timestamp |
| timestamp | DateTime | Response timestamp |

### 5.3. Response Rules

- Trả về toàn bộ Role sau cập nhật.
- `description` có thể là `null`.
- `createdAt` giữ nguyên.
- `updatedAt` chỉ thay đổi khi có thay đổi thực tế.
- Không trả về `deletedAt`.
- Không trả về Permissions.
- Không trả về thông tin nội bộ.
- Không trả về JPA Entity trực tiếp.
- Mapping sang Response DTO.
- Timestamp sử dụng UTC ISO-8601.

### 5.4. Headers

```http
HTTP/1.1 200 OK
Content-Type: application/json
Cache-Control: no-store
```

---

## 6. Error Contract

| HTTP Status | Error Code | Description |
|---|---|---|
| 400 | INVALID_UUID | Role ID không đúng UUID |
| 400 | INVALID_REQUEST | Request không hợp lệ hoặc body rỗng |
| 400 | VALIDATION_ERROR | Field không đạt validation |
| 400 | UNSUPPORTED_FIELD | Có field không được phép cập nhật |
| 401 | MISSING_ACCESS_TOKEN | Thiếu Access Token |
| 401 | INVALID_ACCESS_TOKEN | Access Token không hợp lệ |
| 401 | ACCESS_TOKEN_EXPIRED | Access Token hết hạn |
| 401 | UNSUPPORTED_TOKEN_TYPE | Token không đúng loại |
| 403 | FORBIDDEN | Không có quyền role:manage |
| 403 | SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED | Không được cập nhật System Role |
| 404 | ROLE_NOT_FOUND | Role không tồn tại hoặc đã Soft Delete |
| 409 | ROLE_UPDATE_CONFLICT | Xung đột Optimistic Locking |
| 429 | TOO_MANY_REQUESTS | Vượt Rate Limit |
| 500 | INTERNAL_SERVER_ERROR | Lỗi hệ thống |
| 503 | SERVICE_UNAVAILABLE | Dịch vụ tạm thời không khả dụng |

### 6.1. Error Response Example

```json
{
  "success": false,
  "error": {
    "code": "ROLE_UPDATE_CONFLICT",
    "message": "The role has been modified by another request. Please reload and try again."
  },
  "timestamp": "2026-12-31T08:30:00Z"
}
```

### 6.2. Error Processing Priority

1. Authentication.
2. Authorization.
3. Validate UUID.
4. Validate Request Body.
5. Check Role existence.
6. Check System Role protection.
7. Validate business rules.
8. Perform update.

Nếu Request có field không hỗ trợ, ưu tiên trả về `UNSUPPORTED_FIELD` trước validation các field được hỗ trợ.

Permission phải được kiểm tra trước khi truy vấn Role mục tiêu để tránh dò tìm sự tồn tại của Role.

---

## 7. Database Design

### 7.1. Roles Table

Bổ sung Optimistic Locking:

```sql
ALTER TABLE identity.roles
ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
```

### 7.2. JPA Entity

```java
@Version
@Column(nullable = false)
private Long version;
```

### 7.3. Optimistic Locking

Ví dụ:

1. Admin A đọc Role với `version = 0`.
2. Admin B đọc Role với `version = 0`.
3. Admin A cập nhật thành công, version tăng thành 1.
4. Admin B cập nhật dựa trên version cũ.

Kết quả:

- Admin A: `200 OK`.
- Admin B: `409 ROLE_UPDATE_CONFLICT`.

Backend không được âm thầm ghi đè dữ liệu mới của Admin A.

Lưu ý: Chỉ tăng version khi có thay đổi thực tế.

---

## 8. Audit Log

Sử dụng bảng:

`identity.user_security_events`

Event Type:

`ROLE_UPDATED`

### 8.1. Audit Metadata

Ví dụ Admin thay đổi name và isAssignable:

```json
{
  "roleId": "770e8400-e29b-41d4-a716-446655440000",
  "roleCode": "ORDER_MANAGER",
  "changes": {
    "name": {
      "oldValue": "Order Supervisor",
      "newValue": "Order Manager"
    },
    "isAssignable": {
      "oldValue": true,
      "newValue": false
    }
  }
}
```

### 8.2. Audit Rules

- `actor_user_id`: ID ADMIN thực hiện cập nhật.
- `event_type`: ROLE_UPDATED.
- `result`: SUCCESS.
- `metadata`: Chỉ lưu những field thực sự thay đổi.
- Không ghi Audit nếu Request không tạo ra thay đổi.
- Audit và Role Update nằm trong cùng Database Transaction.
- Audit thất bại → Rollback toàn bộ Transaction.
- Audit Log là append-only.
- Không lưu Token, Password hoặc thông tin xác thực.

---

## 9. Transaction Flow

Các thao tác sau phải nằm trong cùng Database Transaction:

1. Load Role và kiểm tra tồn tại, chưa Soft Delete.
2. Kiểm tra Role không phải System Role.
3. Kiểm tra và xác định các field thay đổi.
4. Validate dữ liệu sau normalization.
5. Thực hiện UPDATE với Optimistic Locking.
6. Cập nhật `updated_at`.
7. Tăng `version`.
8. Ghi Audit Event `ROLE_UPDATED`.
9. Commit Transaction.

Nếu bất kỳ bước nào thất bại, toàn bộ Transaction phải rollback.

### 9.1. Important Implementation Notes

- Không cập nhật `updated_at` khi không có thay đổi.
- Không tăng `version` khi không có thay đổi.
- Không ghi Audit cho no-op request.
- Phải kiểm tra `deleted_at IS NULL` khi cập nhật.
- Phải kiểm tra `is_system = false`.
- Không được cập nhật Permissions trong API này.
- Không được thay đổi Role Code.

---

## 10. Rate Limiting & Security

Tái sử dụng chính sách Rate Limiting của Create Role API.

| Scope | Limit |
|---|---:|
| User ID | 10 requests/minute |
| IP Address | 30 requests/minute |

### Security Rules

1. Chỉ ADMIN có `role:manage` được cập nhật Role.
2. Vượt giới hạn trả `429 TOO_MANY_REQUESTS`.
3. Có thể trả thêm `Retry-After`.
4. Không ghi Access Token, Refresh Token hoặc Cookie vào log.
5. Chỉ tin `X-Forwarded-For` từ Trusted Proxy.
6. Local MVP sử dụng In-memory Rate Limiter.
7. Multi-instance sử dụng Redis.

---

## 11. Acceptance Criteria

### Authentication & Authorization

- [ ] Request không có Access Token → 401.
- [ ] Access Token không hợp lệ → 401.
- [ ] Access Token hết hạn → 401.
- [ ] User không có `role:manage` → 403.
- [ ] STAFF/CUSTOMER không thể cập nhật Role.
- [ ] Permission được kiểm tra trước khi truy vấn Role mục tiêu.

### Path Parameter

- [ ] UUID hợp lệ.
- [ ] UUID không hợp lệ → 400 INVALID_UUID.
- [ ] Role không tồn tại → 404 ROLE_NOT_FOUND.
- [ ] Role Soft Deleted → 404 ROLE_NOT_FOUND.

### Request Validation

- [ ] Chỉ hỗ trợ `name`, `description`, `isAssignable`.
- [ ] `name` từ 1–100 ký tự sau trim.
- [ ] `description` tối đa 255 ký tự.
- [ ] `description = null` được chấp nhận.
- [ ] `description` rỗng được chuyển thành null.
- [ ] `isAssignable` chỉ nhận Boolean.
- [ ] Reject `name = null`.
- [ ] Reject `isAssignable = null`.
- [ ] Reject Request Body rỗng.
- [ ] Reject field không hỗ trợ.
- [ ] Phân biệt field không gửi và field gửi null.

### Business Rules

- [ ] Không cập nhật System Role.
- [ ] Không thay đổi Role Code.
- [ ] Không thay đổi `isSystem`.
- [ ] Không cập nhật Permissions qua API này.
- [ ] `isAssignable = false` ngăn gán Role mới.
- [ ] User hiện tại vẫn giữ Role khi `isAssignable = false`.
- [ ] `isAssignable = true` cho phép gán Role trở lại.

### No-op Update

- [ ] Không thay đổi dữ liệu nếu giá trị không đổi.
- [ ] Không thay đổi `updated_at`.
- [ ] Không tăng version.
- [ ] Không ghi Audit Event.
- [ ] Vẫn trả về 200 OK.

### Response

- [ ] Trả về đầy đủ thông tin Role sau cập nhật.
- [ ] `description` nullable.
- [ ] `createdAt` không đổi.
- [ ] `updatedAt` phản ánh thời điểm cập nhật thực tế.
- [ ] Không trả về deletedAt.
- [ ] Không trả về thông tin nội bộ.
- [ ] Không trả về Entity trực tiếp.
- [ ] Có `Cache-Control: no-store`.

### Audit & Transaction

- [ ] Có thay