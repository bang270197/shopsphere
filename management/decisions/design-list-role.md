# ShopSphere – List Roles API Design

**Document:** Role Management – List Roles  
**API:** `GET /api/v1/roles`  
**Version:** 1.0  
**Status:** Design Baseline

---

## 1. Mục tiêu

API cho phép ADMIN lấy danh sách Role trong hệ thống ShopSphere để phục vụ:

- Quản lý Role.
- Tra cứu System Role và Custom Role.
- Phục vụ chức năng gán Role cho User.
- Phục vụ các chức năng quản lý Permission trong tương lai.

API chỉ trả về thông tin cơ bản của Role, không bao gồm danh sách Permission.

## 2. API Overview

| Thuộc tính | Giá trị |
|---|---|
| HTTP Method | GET |
| Endpoint | `/api/v1/roles` |
| Authentication | Bearer Access Token |
| Authorization | ADMIN + `role:read` |
| Request Body | Không có |
| Success Status | `200 OK` |
| Pagination | Không |
| Search / Filter | Không |

### 2.1. Authentication

Client phải gửi Access Token hợp lệ:

```http
GET /api/v1/roles HTTP/1.1
Authorization: Bearer <access-token>
Content-Type: application/json
```

### 2.2. Authorization

Chỉ ADMIN có Permission `role:read` được phép truy cập.

Quy tắc:

- ADMIN phải có `role:read`.
- STAFF không được truy cập.
- CUSTOMER không được truy cập.
- `role:read` độc lập với `role:manage`.

Backend phải thực hiện authorization, không phụ thuộc vào việc ẩn hoặc hiện chức năng trên Frontend.

## 3. Query Parameters

API không sử dụng Query Parameters trong MVP.

Lý do:

- Số lượng Role dự kiến khá ít.
- Không cần pagination.
- Không cần tìm kiếm hoặc lọc.
- Trả về toàn bộ Role chưa bị soft-delete.

## 4. Response Contract

### 4.1. Success Response

**HTTP Status:** `200 OK`

```json
{
  "success": true,
  "data": [
    {
      "id": "550e8400-e29b-41d4-a716-446655440000",
      "code": "ADMIN",
      "name": "Administrator",
      "description": "System administrator",
      "isSystem": true,
      "isAssignable": false,
      "createdAt": "2026-12-20T08:30:00Z",
      "updatedAt": "2026-12-20T08:30:00Z"
    },
    {
      "id": "660e8400-e29b-41d4-a716-446655440000",
      "code": "STAFF",
      "name": "Staff",
      "description": "Staff account",
      "isSystem": true,
      "isAssignable": true,
      "createdAt": "2026-12-20T08:30:00Z",
      "updatedAt": "2026-12-20T08:30:00Z"
    }
  ],
  "timestamp": "2026-12-29T10:00:00Z"
}
```

### 4.2. Response Fields

| Field | Type | Nullable | Description |
|---|---|---|---|
| `id` | UUID | No | ID của Role |
| `code` | String | No | Mã Role, duy nhất |
| `name` | String | No | Tên hiển thị |
| `description` | String | Yes | Mô tả Role |
| `isSystem` | Boolean | No | Phân biệt System Role và Custom Role |
| `isAssignable` | Boolean | No | Cho biết Role có được phép gán cho User hay không |
| `createdAt` | DateTime | No | Thời điểm tạo |
| `updatedAt` | DateTime | No | Thời điểm cập nhật gần nhất |

### 4.3. Response Rules

- `description` có thể là `null`.
- Thời gian sử dụng UTC, định dạng ISO-8601.
- Không trả về `deletedAt`.
- Không trả về `permissions`.
- Không trả về thông tin nội bộ hoặc audit.
- Không trả về Entity trực tiếp; sử dụng Response DTO.

### 4.4. Empty Response

Nếu hệ thống không có Role nào chưa bị soft-delete:

```json
{
  "success": true,
  "data": [],
  "timestamp": "2026-12-29T10:00:00Z"
}
```

Trả về `200 OK`, không trả về `404 NOT_FOUND`.

## 5. Error Contract

### 5.1. Error Codes

| HTTP Status | Error Code | Description |
|---|---|---|
| 400 | `INVALID_REQUEST` | Request không hợp lệ |
| 401 | `MISSING_ACCESS_TOKEN` | Không gửi Access Token |
| 401 | `INVALID_ACCESS_TOKEN` | Access Token không hợp lệ |
| 401 | `ACCESS_TOKEN_EXPIRED` | Access Token hết hạn |
| 401 | `UNSUPPORTED_TOKEN_TYPE` | Token không đúng loại Access Token |
| 403 | `FORBIDDEN` | Không có quyền `role:read` |
| 429 | `TOO_MANY_REQUESTS` | Vượt giới hạn request |
| 500 | `INTERNAL_SERVER_ERROR` | Lỗi hệ thống |
| 503 | `SERVICE_UNAVAILABLE` | Dịch vụ tạm thời không khả dụng |

### 5.2. Error Response Example

```json
{
  "success": false,
  "error": {
    "code": "FORBIDDEN",
    "message": "You do not have permission to access this resource."
  },
  "timestamp": "2026-12-29T10:00:00Z"
}
```

### 5.3. Error Handling Rules

- Kiểm tra Authentication trước Authorization.
- Kiểm tra quyền trước khi truy vấn danh sách Role.
- Không trả về SQL, stack trace hoặc thông tin nội bộ.
- Sử dụng Error Response Format thống nhất của ShopSphere.

## 6. Query & Data Processing Rules

### 6.1. Data Scope

- Bao gồm System Role và Custom Role.
- Chỉ lấy Role chưa bị soft-delete (`deleted_at IS NULL`).
- Không lấy Role đã bị soft-delete.
- Không JOIN bảng `permissions` hoặc `role_permissions`.

### 6.2. Sorting

Sắp xếp cố định:

1. `created_at ASC`
2. `code ASC`

Không cho phép Client truyền điều kiện sắp xếp.

### 6.3. SQL Reference

```sql
SELECT
    id,
    code,
    name,
    description,
    is_system,
    is_assignable,
    created_at,
    updated_at
FROM identity.roles
WHERE deleted_at IS NULL
ORDER BY created_at ASC, code ASC;
```

### 6.4. Module Boundary

API chỉ đọc dữ liệu thuộc Identity & Access Module.

- Chỉ sử dụng Repository của Identity & Access Module.
- Không truy cập trực tiếp Repository hoặc Database của Module khác.
- Không trả về JPA Entity trực tiếp.
- Map Entity sang Response DTO.

## 7. Security Rules

### 7.1. Authorization

- Chỉ ADMIN có `role:read` được truy cập.
- Backend chịu trách nhiệm kiểm tra Permission.
- Không tin tưởng Role hoặc Permission do Client gửi lên.

### 7.2. Data Protection

- Không trả về Role đã soft-delete.
- Không expose `deleted_at`, version hoặc audit information.
- Không trả về danh sách Permission trong API này.
- Không expose thông tin Database hoặc lỗi nội bộ.

### 7.3. HTTP Cache

Response phải có Header:

```http
Cache-Control: no-store
```

Không lưu cache danh sách Role trên trình duyệt hoặc proxy.

### 7.4. Rate Limiting

Áp dụng Rate Limiting theo:

- User ID.
- IP Address.

Nếu vượt giới hạn:

```http
HTTP/1.1 429 Too Many Requests
Retry-After: 60
```

Giá trị `Retry-After` phụ thuộc chính sách Rate Limiting thực tế.

## 8. Acceptance Criteria

| STT | Test Scenario | Expected Result |
|---|---|---|
| 1 | ADMIN có `role:read` gọi API | `200 OK`, trả về danh sách Role |
| 2 | ADMIN không có `role:read` | `403 FORBIDDEN` |
| 3 | STAFF gọi API | `403 FORBIDDEN` |
| 4 | CUSTOMER gọi API | `403 FORBIDDEN` |
| 5 | Không gửi Access Token | `401 MISSING_ACCESS_TOKEN` |
| 6 | Access Token hết hạn | `401 ACCESS_TOKEN_EXPIRED` |
| 7 | Access Token không hợp lệ | `401 INVALID_ACCESS_TOKEN` |
| 8 | Database không có Role | `200 OK`, `data: []` |
| 9 | Có System Role và Custom Role | Trả về cả hai loại |
| 10 | Có Role đã soft-delete | Không trả về Role đó |
| 11 | Nhiều Role có cùng thời điểm tạo | Sắp xếp tiếp theo `code ASC` |
| 12 | Request vượt Rate Limit | `429 TOO_MANY_REQUESTS` |

### Additional Test Cases

- Kiểm tra Response không chứa `permissions`, `deletedAt` hoặc thông tin nội bộ.
- Kiểm tra `description` có thể là `null`.
- Kiểm tra thời gian trả về đúng UTC ISO-8601.
- Kiểm tra Response có `Cache-Control: no-store`.
- Kiểm tra không truy vấn Role trước khi hoàn tất Authorization.
- Kiểm tra API không truy cập trực tiếp Repository của Module khác.

## 9. Implementation Checklist

### Backend

- [ ] Tạo `RoleController`.
- [ ] Tạo `RoleService`.
- [ ] Tạo `RoleRepository`.
- [ ] Tạo `RoleResponse`.
- [ ] Implement `GET /api/v1/roles`.
- [ ] Implement truy vấn chỉ lấy Role chưa soft-delete.
- [ ] Implement sorting `createdAt ASC`, `code ASC`.
- [ ] Implement Authorization với `role:read`.
- [ ] Implement Error Handling thống nhất.
- [ ] Cấu hình `Cache-Control: no-store`.
- [ ] Cấu hình Rate Limiting.
- [ ] Không trả về Entity trực tiếp.

### Testing

- [ ] Unit Test cho Service.
- [ ] Integration Test cho Repository.
- [ ] Integration Test cho Controller.
- [ ] Test Authentication.
- [ ] Test Authorization.
- [ ] Test Soft Delete.
- [ ] Test Empty Result.
- [ ] Test Sorting.
- [ ] Test Error Response.
- [ ] Test Rate Limiting.

### Documentation

- [ ] Cập nhật Swagger/OpenAPI.
- [ ] Cập nhật API Design Document.
- [ ] Cập nhật Permission Catalog với `role:read`.

## 10. Future Considerations

Trong MVP, API không cần pagination, search hoặc filter vì số lượng Role dự kiến nhỏ.

Khi hệ thống mở rộng, có thể bổ sung:

- Pagination.
- Search theo `code`, `name`.
- Filter theo `isSystem`, `isAssignable`.
- Cache khi có nhu cầu tối ưu hiệu năng.

Việc bổ sung các tính năng trên không làm thay đổi nguyên tắc phân quyền và quyền sở hữu dữ liệu của Identity & Access Module.

---

**End of Document**