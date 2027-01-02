# ShopSphere – User Role Replacement API Design v1.0

## 1. Tổng quan

| Thuộc tính | Giá trị |
|---|---|
| API Name | User Role Replacement |
| Method | PUT |
| Endpoint | `/api/v1/users/{id}/roles` |
| Module | Identity & Access |
| Authentication | Bearer Access Token |
| Authorization | ADMIN + `user:manage_roles` |
| Success Status | 200 OK |
| Transaction | Required |
| Version | 1.0 |
| Status | Approved Baseline |

### 1.1. Mục đích

Thay thế toàn bộ danh sách Role hiện tại của một User bằng danh sách Role mới.

API hỗ trợ:
- Gán thêm Role.
- Gỡ Role hiện tại.
- Giữ nguyên Role không thay đổi.
- Gán nhiều Role cho một User.
- Bảo vệ ADMIN cuối cùng.
- Lưu lịch sử gán và gỡ Role.

Sử dụng `PUT` vì nghiệp vụ là thay thế toàn bộ danh sách Role.

## 2. Authentication & Authorization

- Bắt buộc Bearer Access Token hợp lệ.
- Chỉ ADMIN có permission `user:manage_roles` được phép thực hiện.
- STAFF và CUSTOMER không được phép.
- Không cho phép ADMIN tự thay đổi danh sách Role của chính mình.
- Kiểm tra Authentication và Authorization trước khi truy vấn User mục tiêu.

## 3. Path Parameter

| Parameter | Type | Required | Rule |
|---|---|---|---|
| id | UUID | Yes | ID của User cần thay thế Role |

Quy tắc:
- UUID không hợp lệ: `400 INVALID_UUID`.
- User không tồn tại hoặc đã soft delete: `404 USER_NOT_FOUND`.
- User ID của người thực hiện lấy từ JWT `sub`, không lấy từ Request.

## 4. Request Contract

### 4.1. Request Body

```json
{
  "roleIds": [
    "550e8400-e29b-41d4-a716-446655440000",
    "660e8400-e29b-41d4-a716-446655440000"
  ]
}
```

### 4.2. Field Specification

| Field | Type | Required | Validation |
|---|---|---|---|
| roleIds | Array<UUID> | Yes | Danh sách Role ID cần thay thế |

### 4.3. Validation Rules

- `roleIds` bắt buộc phải tồn tại.
- Không chấp nhận `null`.
- Không chấp nhận phần tử `null`.
- Không chấp nhận UUID không hợp lệ.
- Không chấp nhận Role ID trùng lặp.
- Mảng rỗng được phép.
- Không chấp nhận field ngoài `roleIds`.

Các field không được hỗ trợ:
- `roles`
- `roleCodes`
- `permissions`
- `userId`
- `assignedBy`
- `createdAt`
- `updatedAt`

Error:
- Field không được hỗ trợ: `400 UNSUPPORTED_FIELD`.
- UUID sai định dạng hoặc trùng lặp: `400 VALIDATION_ERROR`.
- Body rỗng hoặc không hợp lệ: `400 INVALID_REQUEST`.

## 5. Business Rules

### 5.1. User mục tiêu

Cho phép thay đổi Role đối với User có trạng thái `ACTIVE`, `LOCKED` hoặc `DISABLED`.

Điều kiện:
- User phải tồn tại.
- User chưa bị soft delete.
- Không cho phép ADMIN tự thay đổi Role của chính mình.

Không yêu cầu User phải ACTIVE mới được thay đổi Role.

### 5.2. Role được phép gán

Với từng Role ID trong Request, backend phải kiểm tra:
1. Role tồn tại.
2. Role chưa bị soft delete.
3. Role có thể được gán theo chính sách `is_assignable`.

Chính sách:
- Custom Role chỉ được gán khi `is_assignable = true`.
- ADMIN là ngoại lệ: ADMIN hiện tại được phép gán Role ADMIN cho User khác.
- STAFF và CUSTOMER phải có `is_assignable = true` mới được gán.

Không cho phép gán Role đã soft delete.

Nếu có bất kỳ Role nào không hợp lệ, rollback toàn bộ request.

### 5.3. Thay thế danh sách Role

Ví dụ:

Danh sách hiện tại:
```json
["CUSTOMER", "STAFF"]
```

Danh sách mới:
```json
["CUSTOMER", "ORDER_MANAGER"]
```

Kết quả:

| Role | Hành động |
|---|---|
| CUSTOMER | Giữ nguyên |
| STAFF | Gỡ Role |
| ORDER_MANAGER | Gán Role mới |

Nguyên tắc:
- Role đã tồn tại và vẫn nằm trong danh sách mới: giữ nguyên association.
- Role hiện tại không nằm trong danh sách mới: soft delete association.
- Role mới chưa có association active: tạo association mới.
- Không tạo association trùng lặp.
- Không thực hiện thao tác DB không cần thiết với Role không thay đổi.

### 5.4. Gỡ toàn bộ Role

Request:
```json
{
  "roleIds": []
}
```

Được phép thực hiện. Backend sẽ gỡ toàn bộ Role hiện tại của User.

Ngoại lệ: không được phép thực hiện nếu việc gỡ Role làm hệ thống không còn ADMIN ACTIVE nào.

### 5.5. Bảo vệ ADMIN cuối cùng

Không được phép thực hiện thay đổi khiến hệ thống không còn User nào thỏa mãn đồng thời:
- Có Role ADMIN đang active.
- User có status `ACTIVE`.
- User chưa bị soft delete.
- Association trong `user_roles` chưa bị soft delete.
- Role ADMIN chưa bị soft delete.

Nếu thao tác làm mất ADMIN ACTIVE cuối cùng, trả:
`409 LAST_ACTIVE_ADMIN_PROTECTED`

Kiểm tra phải được thực hiện trong transaction và sử dụng cơ chế khóa đồng bộ với:
- Update User API.
- Delete User API.
- User Role Replacement API.
- Các API gán hoặc gỡ Role ADMIN khác nếu được bổ sung.

Không chỉ sử dụng một câu SELECT thông thường vì có thể xảy ra race condition.

### 5.6. Chính sách Soft Delete User Role

Không xóa vật lý association trong `identity.user_roles`.

Khi gỡ Role:
```sql
UPDATE identity.user_roles
SET deleted_at = CURRENT_TIMESTAMP
WHERE user_id = :userId
  AND role_id = :roleId
  AND deleted_at IS NULL;
```

Khi gán Role mới, tạo association mới:

| Field | Value |
|---|---|
| id | UUID mới |
| user_id | User mục tiêu |
| role_id | Role mới |
| assigned_at | CURRENT_TIMESTAMP |
| assigned_by | ADMIN thực hiện |
| deleted_at | NULL |

Không khôi phục association đã soft delete trong MVP. Nếu User được gán lại một Role từng bị gỡ, tạo association mới để giữ lịch sử.

## 6. Database Design

Sử dụng bảng `identity.user_roles`.

| Column | Type | Description |
|---|---|---|
| id | UUID | Primary Key |
| user_id | UUID | User ID |
| role_id | UUID | Role ID |
| assigned_at | TIMESTAMPTZ | Thời điểm gán Role |
| assigned_by | UUID | ADMIN thực hiện |
| deleted_at | TIMESTAMPTZ | Thời điểm gỡ Role |

Không tạo Foreign Key xuyên schema. Trong Identity schema, duy trì Foreign Key nội bộ giữa `user_roles`, `users` và `roles` theo database baseline.

### 6.1. Unique Constraint

Chỉ cho phép một association active cho mỗi cặp User–Role:

```sql
CREATE UNIQUE INDEX uq_user_roles_active
ON identity.user_roles (user_id, role_id)
WHERE deleted_at IS NULL;
```

Unique index là lớp bảo vệ cuối cùng chống association trùng lặp.

## 7. Transaction & Concurrency

### 7.1. Transaction

Toàn bộ thay đổi phải nằm trong một DB transaction.

Luồng xử lý:
1. Validate Access Token.
2. Kiểm tra permission `user:manage_roles`.
3. Kiểm tra ADMIN không tự thay đổi Role.
4. Validate Path Parameter.
5. Validate Request Body.
6. Mở transaction.
7. Acquire khóa bảo vệ invariant ADMIN cuối cùng.
8. Lock User mục tiêu bằng `SELECT ... FOR UPDATE`.
9. Kiểm tra User tồn tại và chưa soft delete.
10. Lock các Role liên quan theo thứ tự ID thống nhất.
11. Kiểm tra Role tồn tại, chưa soft delete và đủ điều kiện gán.
12. Đọc danh sách association active hiện tại.
13. Tính toán Role cần thêm, giữ và gỡ.
14. Kiểm tra invariant ADMIN cuối cùng nếu có thay đổi liên quan đến ADMIN.
15. Soft delete association không còn trong danh sách mới.
16. Insert association mới.
17. Ghi Audit Log nếu có thay đổi.
18. Commit transaction.
19. Trả Response.

Nếu bất kỳ bước nào thất bại, rollback toàn bộ transaction.

### 7.2. Phối hợp với Delete Role API

Hai API phải sử dụng cùng cơ chế khóa trên Role row:
- `PUT /api/v1/users/{id}/roles`
- `DELETE /api/v1/roles/{id}`

Trường hợp gán Role hoàn tất trước:
- Delete Role phải nhìn thấy association active.
- Delete Role trả `409 ROLE_IN_USE`.

Trường hợp Delete Role hoàn tất trước:
- User Role Replacement phải phát hiện Role đã soft delete.
- Không được tạo association mới.
- Trả `404 ROLE_NOT_FOUND`.

### 7.3. Concurrent Request

- Hai request đồng thời thay đổi Role của cùng một User phải được tuần tự hóa bằng khóa User row.
- Request xử lý sau phải đọc lại trạng thái association sau khi lấy được khóa, không sử dụng dữ liệu cũ đã đọc trước transaction.
- Đối với invariant ADMIN cuối cùng, tất cả API có khả năng làm giảm số lượng ADMIN ACTIVE phải sử dụng cùng một cơ chế khóa.
- Nếu xảy ra xung đột không thể giải quyết, trả `409 USER_ROLE_UPDATE_CONFLICT`.

## 8. Audit Log

### 8.1. Event Type

`USER_ROLES_UPDATED`

Lưu tại `identity.user_security_events`.

### 8.2. Audit Fields

| Field | Value |
|---|---|
| user_id | User mục tiêu |
| actor_user_id | ADMIN thực hiện |
| event_type | USER_ROLES_UPDATED |
| result | SUCCESS |
| metadata | Thông tin thay đổi Role |
| created_at | Thời điểm thực hiện |

### 8.3. Metadata

Ví dụ:
```json
{
  "oldRoles": ["CUSTOMER", "STAFF"],
  "newRoles": ["CUSTOMER", "ORDER_MANAGER"],
  "addedRoles": ["ORDER_MANAGER"],
  "removedRoles": ["STAFF"]
}
```

Quy tắc:
- Chỉ ghi Audit khi có thay đổi thực tế.
- Ghi danh sách Role trước và sau.
- Ghi các Role được thêm và gỡ.
- Không ghi password, token hoặc thông tin nhạy cảm.
- Audit Log phải cùng transaction với thay đổi User Role.
- Nếu Audit Log thất bại, rollback toàn bộ thay đổi.
- Không cho phép sửa hoặc xóa Audit Log.

## 9. Response Contract

### 9.1. Success Response

HTTP Status: `200 OK`

```json
{
  "success": true,
  "data": {
    "userId": "550e8400-e29b-41d4-a716-446655440000",
    "roles": [
      {
        "id": "660e8400-e29b-41d4-a716-446655440000",
        "code": "CUSTOMER",
        "name": "Customer"
      },
      {
        "id": "770e8400-e29b-41d4-a716-446655440000",
        "code": "ORDER_MANAGER",
        "name": "Order Manager"
      }
    ],
    "addedRoles": ["ORDER_MANAGER"],
    "removedRoles": ["STAFF"]
  },
  "timestamp": "2027-01-02T02:30:00Z"
}
```

### 9.2. Field Specification

| Field | Type | Description |
|---|---|---|
| userId | UUID | User mục tiêu |
| roles | Array | Danh sách Role cuối cùng |
| roles[].id | UUID | Role ID |
| roles[].code | String | Role Code |
| roles[].name | String | Role Name |
| addedRoles | Array<String> | Role vừa được gán |
| removedRoles | Array<String> | Role vừa bị gỡ |
| timestamp | DateTime | Thời điểm response |

Quy tắc:
- `roles` phản ánh danh sách Role cuối cùng sau khi cập nhật.
- `addedRoles` và `removedRoles` sử dụng Role Code.
- Không trả về Permission chi tiết.
- Không trả về deletedAt hoặc thông tin nội bộ.
- Không trả trực tiếp Entity.
- Timestamp sử dụng UTC ISO-8601.
- Response header: `Cache-Control: no-store`.

Nếu không có thay đổi, `addedRoles` và `removedRoles` là mảng rỗng. Không cập nhật association và không ghi Audit Log.

## 10. Error Contract

| HTTP | Error Code | Description |
|---|---|---|
| 400 | INVALID_UUID | User ID không đúng UUID |
| 400 | INVALID_REQUEST | Request Body không hợp lệ |
| 400 | VALIDATION_ERROR | Role ID sai định dạng hoặc trùng lặp |
| 400 | UNSUPPORTED_FIELD | Field không được hỗ trợ |
| 401 | MISSING_ACCESS_TOKEN | Thiếu Access Token |
| 401 | INVALID_ACCESS_TOKEN | Access Token không hợp lệ |
| 401 | ACCESS_TOKEN_EXPIRED | Access Token hết hạn |
| 401 | UNSUPPORTED_TOKEN_TYPE | Sai loại Token |
| 403 | FORBIDDEN | Không đủ quyền |
| 403 | SELF_ROLE_UPDATE_NOT_ALLOWED | Không cho phép tự thay đổi Role |
| 404 | USER_NOT_FOUND | User không tồn tại hoặc đã soft delete |
| 404 | ROLE_NOT_FOUND | Role không tồn tại hoặc đã soft delete |
| 409 | LAST_ACTIVE_ADMIN_PROTECTED | Vi phạm invariant ADMIN cuối cùng |
| 409 | ROLE_NOT_ASSIGNABLE | Role không được phép gán |
| 409 | USER_ROLE_UPDATE_CONFLICT | Xung đột cập nhật đồng thời |
| 429 | TOO_MANY_REQUESTS | Vượt giới hạn request |
| 500 | INTERNAL_SERVER_ERROR | Lỗi hệ thống |
| 503 | SERVICE_UNAVAILABLE | Dịch vụ tạm thời không khả dụng |

Error Response thống nhất theo format hiện tại của ShopSphere.

## 11. Rate Limiting

| Scope | Limit |
|---|---|
| User ID | 10 requests/minute |
| IP Address | 30 requests/minute |

MVP:
- Sử dụng In-memory Rate Limiter.
- Khi triển khai nhiều instance, chuyển sang Redis.
- Chỉ tin cậy `X-Forwarded-For` từ Trusted Proxy.
- Không log Access Token hoặc Cookie.

## 12. Security Requirements

- Backend là nơi thực thi toàn bộ authorization.
- Không tin tưởng Role ID hoặc thông tin quyền từ frontend.
- User ID người thực hiện lấy từ JWT.
- Không cho phép ADMIN tự thay đổi Role.
- Không cho phép gán Role đã soft delete.
- Không cho phép gán Role không đủ điều kiện.
- Bảo vệ invariant ADMIN cuối cùng.
- Không trả thông tin nhạy cảm.
- Không ghi token hoặc credential vào log.
- Kiểm tra permission trước khi truy vấn User mục tiêu.
- Mọi thay đổi Role phải có Audit Log.

## 13. Acceptance Criteria

### Authentication & Authorization
- [ ] Request thiếu Access Token trả 401.
- [ ] Access Token không hợp lệ trả 401.
- [ ] User không có permission trả 403.
- [ ] STAFF và CUSTOMER không thể sử dụng API.
- [ ] ADMIN có permission có thể thực hiện API.
- [ ] ADMIN không thể tự thay đổi Role của mình.

### Request Validation
- [ ] UUID User hợp lệ.
- [ ] UUID User không hợp lệ trả 400.
- [ ] Request Body rỗng bị từ chối.
- [ ] `roleIds` bắt buộc.
- [ ] Không chấp nhận phần tử null.
- [ ] Không chấp nhận UUID trùng lặp.
- [ ] Không chấp nhận field ngoài hợp đồng.
- [ ] Cho phép mảng rỗng.

### Business Rules
- [ ] User ACTIVE có thể thay đổi Role.
- [ ] User LOCKED có thể thay đổi Role.
- [ ] User DISABLED có thể thay đổi Role.
- [ ] User soft-deleted không thể thay đổi Role.
- [ ] Role không tồn tại bị từ chối.
- [ ] Role soft-deleted bị từ chối.
- [ ] Custom Role có `is_assignable=false` bị từ chối.
- [ ] ADMIN có thể gán Role ADMIN cho User khác.
- [ ] Gán nhiều Role cùng lúc thành công.
- [ ] Gỡ Role thành công.
- [ ] Thay thế danh sách Role đúng hoàn toàn.
- [ ] Không thể loại bỏ ADMIN cuối cùng.

### Database & Transaction
- [ ] Association bị gỡ được soft delete.
- [ ] Association mới được insert.
- [ ] Association được giữ nguyên không bị tạo lại.
- [ ] Không có association active trùng lặp.
- [ ] Rollback toàn bộ nếu một Role không hợp lệ.
- [ ] Rollback nếu Audit Log thất bại.
- [ ] Không có association tới Role đã soft delete.
- [ ] Không xóa vật lý dữ liệu lịch sử.

### Concurrency
- [ ] Hai request cập nhật cùng User được tuần tự hóa.
- [ ] Delete Role và User Role Replacement sử dụng chung cơ chế khóa Role.
- [ ] Không tạo association tới Role đã bị xóa.
- [ ] Không thể đồng thời loại bỏ ADMIN cuối cùng thông qua nhiều API khác nhau.

### Audit & Response
- [ ] Có event `USER_ROLES_UPDATED` khi có thay đổi.
- [ ] Không tạo Audit Log khi không có thay đổi.
- [ ] Metadata chứa oldRoles/newRoles/addedRoles/removedRoles.
- [ ] Response trả danh sách Role cuối cùng.
- [ ] Response không chứa Permission hoặc dữ liệu nhạy cảm.
- [ ] Timestamp đúng UTC ISO-8601.
- [ ] Response có `Cache-Control: no-store`.

## 14. Implementation Notes

### 14.1. Backend Structure

```text
identity
├── controller
│   └── UserRoleController
├── service
│   └── UserRoleService
├── repository
│   ├── UserRepository
│   ├── RoleRepository
│   ├── UserRoleRepository
│   └── UserSecurityEventRepository
├── dto
│   ├── request
│   │   └── ReplaceUserRolesRequest
│   └── response
│       ├── ReplaceUserRolesResponse
│       └── UserRoleResponse
└── entity
    ├── User
    ├── Role
    ├── UserRole
    └── UserSecurityEvent
```

### 14.2. Technical Requirements

- Sử dụng Spring Transaction Management.
- Dùng `@Transactional` cho nghiệp vụ thay thế Role.
- Sử dụng pessimistic locking cho User và Role.
- Sử dụng chung cơ chế khóa bảo vệ ADMIN cuối cùng.
- Dùng DTO, không trả Entity trực tiếp.
- Sử dụng Flyway cho database migration.
- Kiểm tra unique constraint của active User Role.
- Xử lý transaction rollback khi có lỗi.

### 14.3. Implementation Order

1. Hoàn thiện Request DTO và validation.
2. Hoàn thiện Repository truy vấn và khóa User/Role.
3. Implement invariant ADMIN cuối cùng.
4. Implement tính toán Role cần thêm, giữ, gỡ.
5. Implement soft delete và insert association.
6. Implement Audit Log.
7. Implement Response DTO.
8. Implement Exception Handler.
9. Viết Unit Test.
10. Viết Integration Test với PostgreSQL.
11. Kiểm thử concurrency.
12. Kiểm thử toàn bộ Acceptance Criteria.

---

**Document:** User Role Replacement API Design  
**Version:** 1.0  
**Status:** APPROVED BASELINE  
**Module:** Identity & Access  
**Method:** PUT  
**Endpoint:** `/api/v1/users/{id}/roles`
