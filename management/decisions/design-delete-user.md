# SHOPSPHERE – SOFT DELETE USER API DESIGN

**Version:** 1.0  
**Module:** Identity & Access  
**API:** `DELETE /api/v1/users/{id}`  
**Status:** Approved

---

## 1. Mục tiêu

API cho phép ADMIN thực hiện xóa mềm (Soft Delete) một User khỏi hệ thống.

Soft Delete không xóa vật lý dữ liệu khỏi Database mà cập nhật trường `deleted_at`.

Mục tiêu:
- Ngăn User đã xóa tiếp tục sử dụng hệ thống.
- Bảo toàn dữ liệu và lịch sử hoạt động.
- Thu hồi toàn bộ Refresh Sessions đang hoạt động.
- Bảo toàn lịch sử phân quyền và Audit Log.
- Bảo vệ ADMIN cuối cùng đang ACTIVE.

## 2. Endpoint

```http
DELETE /api/v1/users/{id}
```

### 2.1. Authentication & Authorization

| Nội dung | Quy định |
|---|---|
| Authentication | Bearer Access Token bắt buộc |
| Role | ADMIN |
| Permission | `user:delete` |
| Target User | Phải tồn tại và chưa bị Soft Delete |
| Self-delete | Không cho phép ADMIN tự xóa tài khoản |

Chỉ ADMIN có permission `user:delete` mới được thực hiện thao tác.

Backend phải kiểm tra quyền, không phụ thuộc vào việc Frontend có hiển thị nút xóa hay không.

### 2.2. Path Parameter

| Parameter | Type | Required | Description |
|---|---|---|---|
| id | UUID | Yes | ID của User cần xóa |

## 3. Request Contract

### 3.1. Request

```http
DELETE /api/v1/users/550e8400-e29b-41d4-a716-446655440000
Authorization: Bearer <access-token>
```

### 3.2. Request Body

Không có Request Body.

### 3.3. Validation Rules

1. `id` phải đúng định dạng UUID.
2. User phải tồn tại và chưa bị Soft Delete.
3. Không cho phép ADMIN tự xóa tài khoản của chính mình.
4. Không cho phép xóa ADMIN cuối cùng đang ACTIVE.
5. Không nhận `userId`, `deletedAt`, `reason` hoặc dữ liệu bổ sung từ Request Body.

### 3.4. Target User Status Rules

ADMIN được phép xóa User ở cả ba trạng thái:

| Current Status | Soft Delete |
|---|---|
| ACTIVE | Allowed |
| LOCKED | Allowed |
| DISABLED | Allowed |
| Đã Soft Delete | Rejected |

Điều kiện: User chưa bị Soft Delete và không vi phạm quy tắc bảo vệ ADMIN cuối cùng.

## 4. Response Contract

### 4.1. Success Response

HTTP Status: `200 OK`

```json
{
  "success": true,
  "data": {
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "deleted": true,
    "deletedAt": "2026-12-29T02:30:00Z",
    "revokedSessions": 2
  },
  "timestamp": "2026-12-29T02:30:00Z"
}
```

### 4.2. Response Fields

| Field | Type | Description |
|---|---|---|
| id | UUID | ID của User vừa xóa |
| deleted | Boolean | Kết quả Soft Delete |
| deletedAt | DateTime | Thời điểm xóa mềm |
| revokedSessions | Integer | Số Refresh Sessions chuyển từ ACTIVE sang REVOKED |
| timestamp | DateTime | Thời điểm tạo Response |

### 4.3. Response Rules

- `deleted` luôn là `true` khi trả về thành công.
- `deletedAt` là thời điểm cập nhật `deleted_at` trong Database.
- `revokedSessions` là số session thực sự chuyển từ ACTIVE sang REVOKED.
- Nếu User không có session ACTIVE, `revokedSessions = 0`.
- Chỉ trả về thành công sau khi transaction commit.
- Không trả về username, email, password hoặc thông tin nhạy cảm của User đã xóa.

## 5. Business Rules

### 5.1. Soft Delete

Khi ADMIN xóa User:

```sql
UPDATE identity.users
SET deleted_at = CURRENT_TIMESTAMP,
    updated_at = CURRENT_TIMESTAMP
WHERE id = :userId
  AND deleted_at IS NULL;
```

Quy tắc:

- Không thực hiện DELETE vật lý.
- Cập nhật `deleted_at`.
- Cập nhật `updated_at`.
- User đã Soft Delete không được phép đăng nhập.
- User đã Soft Delete không xuất hiện trong API danh sách và chi tiết User thông thường.
- Không cho phép cập nhật User đã Soft Delete.
- Username và email đã xóa vẫn không được tái sử dụng.
- Không hỗ trợ khôi phục User trong MVP.

### 5.2. Refresh Session Management

Khi Soft Delete User, thu hồi toàn bộ Refresh Sessions đang ACTIVE.

SQL đề xuất:

```sql
UPDATE identity.refresh_sessions
SET status = 'REVOKED',
    revoked_at = CURRENT_TIMESTAMP,
    revocation_reason = 'USER_DELETED',
    updated_at = CURRENT_TIMESTAMP
WHERE user_id = :userId
  AND status = 'ACTIVE'
  AND revoked_at IS NULL;
```

Quy tắc:

- Chỉ thu hồi session đang ACTIVE.
- Không thay đổi session đã REVOKED hoặc EXPIRED.
- `revokedSessions` là số bản ghi thực sự được cập nhật.
- Sử dụng `revocation_reason = 'USER_DELETED'`.
- Việc cập nhật User và thu hồi Session phải nằm trong cùng transaction.

### 5.3. Role Management

- Không xóa vật lý các Role.
- Không xóa vật lý các liên kết `user_roles`.
- Giữ nguyên các liên kết Role để bảo toàn lịch sử phân quyền.
- User đã Soft Delete không được tính là ADMIN đang hoạt động.
- Không cho phép gán Role mới cho User đã Soft Delete.

### 5.4. Audit Log

Ghi nhận sự kiện:

```text
USER_DELETED
```

Metadata đề xuất:

```json
{
  "source": "ADMIN_MANUAL",
  "oldStatus": "ACTIVE",
  "deletedAt": "2026-12-29T02:30:00Z"
}
```

Audit cần lưu:

| Field | Description |
|---|---|
| user_id | User bị xóa |
| actor_user_id | ADMIN thực hiện |
| event_type | USER_DELETED |
| result | SUCCESS |
| metadata | Thông tin cần thiết về thao tác |
| created_at | Thời điểm phát sinh |

Quy tắc:

- Audit Log là append-only.
- Không xóa hoặc sửa lịch sử Audit.
- Không lưu Password, Access Token, Refresh Token hoặc thông tin bí mật.
- Chỉ ghi Audit khi thao tác xóa thành công.
- Audit và Soft Delete phải cùng transaction.

### 5.5. Last Active ADMIN Protection

Không cho phép xóa User nếu thao tác khiến hệ thống không còn ADMIN nào có trạng thái ACTIVE và chưa Soft Delete.

Điều kiện xác định ADMIN đang hoạt động:

- User có `status = ACTIVE`.
- User có `deleted_at IS NULL`.
- Có liên kết `user_roles` đang hoạt động.
- Role ADMIN chưa bị Soft Delete.

Nếu thao tác vi phạm:

```text
409 LAST_ACTIVE_ADMIN_PROTECTED
```

Việc kiểm tra phải thực hiện trong transaction và có cơ chế locking để tránh race condition.

Các API có khả năng làm giảm số ADMIN ACTIVE cũng phải tuân thủ cùng invariant:

- Cập nhật trạng thái User.
- Gán hoặc thu hồi Role ADMIN.
- Soft Delete User.

### 5.6. Self-delete Protection

ADMIN không được phép tự xóa tài khoản của chính mình.

So sánh:

```text
actorUserId == targetUserId
```

Nếu đúng:

```text
403 SELF_DELETE_NOT_ALLOWED
```

## 6. Error Contract

### 6.1. Error Codes

| HTTP Status | Error Code | Description |
|---|---|---|
| 400 | INVALID_UUID | ID không đúng định dạng UUID |
| 400 | INVALID_REQUEST | Request không hợp lệ |
| 401 | MISSING_ACCESS_TOKEN | Thiếu Access Token |
| 401 | INVALID_ACCESS_TOKEN | Access Token không hợp lệ |
| 401 | ACCESS_TOKEN_EXPIRED | Access Token hết hạn |
| 401 | UNSUPPORTED_TOKEN_TYPE | Sai loại Token |
| 403 | FORBIDDEN | Không có quyền `user:delete` |
| 403 | SELF_DELETE_NOT_ALLOWED | Không được tự xóa tài khoản |
| 404 | USER_NOT_FOUND | User không tồn tại hoặc đã Soft Delete |
| 409 | LAST_ACTIVE_ADMIN_PROTECTED | Không thể xóa ADMIN cuối cùng đang ACTIVE |
| 429 | TOO_MANY_REQUESTS | Vượt giới hạn request |
| 500 | INTERNAL_SERVER_ERROR | Lỗi hệ thống |
| 503 | SERVICE_UNAVAILABLE | Dịch vụ tạm thời không khả dụng |

### 6.2. Error Response Format

```json
{
  "success": false,
  "error": {
    "code": "LAST_ACTIVE_ADMIN_PROTECTED",
    "message": "Cannot delete the last active administrator."
  },
  "timestamp": "2026-12-29T02:30:00Z"
}
```

### 6.3. Error Handling Rules

1. User không tồn tại hoặc đã Soft Delete: `404 USER_NOT_FOUND`.
2. ADMIN tự xóa tài khoản: `403 SELF_DELETE_NOT_ALLOWED`.
3. Không có permission: `403 FORBIDDEN`.
4. Xóa ADMIN cuối cùng đang ACTIVE: `409 LAST_ACTIVE_ADMIN_PROTECTED`.
5. Không trả về SQL Exception, Stack Trace hoặc thông tin nội bộ cho Client.
6. Kiểm tra quyền trước khi truy vấn User mục tiêu để tránh tiết lộ sự tồn tại của tài khoản.

## 7. Transaction & Processing Flow

Toàn bộ các thao tác cập nhật User, thu hồi Refresh Sessions và ghi Audit phải nằm trong cùng một Database Transaction.

### 7.1. Processing Flow

1. Spring Security xác thực Bearer Access Token.
2. Kiểm tra quyền ADMIN và permission `user:delete`.
3. Kiểm tra `{id}` đúng định dạng UUID.
4. Truy vấn User mục tiêu, loại trừ User đã Soft Delete.
5. Kiểm tra ADMIN không tự xóa tài khoản.
6. Bắt đầu transaction.
7. Acquire cơ chế locking chung để bảo vệ quy tắc ADMIN cuối cùng.
8. Lock User mục tiêu bằng `SELECT ... FOR UPDATE`.
9. Kiểm tra User có phải ADMIN cuối cùng đang ACTIVE hay không.
10. Cập nhật `deleted_at` và `updated_at`.
11. Thu hồi toàn bộ Refresh Sessions ACTIVE.
12. Ghi Audit Event `USER_DELETED`.
13. Commit transaction.
14. Trả về `200 OK`.

Nếu bất kỳ thao tác nào trong transaction thất bại, rollback toàn bộ.

### 7.2. Concurrency & Data Integrity

**Concurrent Delete:**

Nếu hai ADMIN đồng thời xóa cùng một User:

- Chỉ một request được phép thành công.
- Request còn lại nhận `404 USER_NOT_FOUND`.
- Không được ghi Audit thành công hai lần.

**Last ADMIN Race Condition:**

Nếu hai ADMIN đồng thời xóa hoặc vô hiệu hóa lẫn nhau:

- Phải sử dụng cơ chế locking chung.
- Chỉ thực hiện thao tác nếu invariant vẫn được bảo đảm.
- Không được để hệ thống mất toàn bộ ADMIN ACTIVE.

Cơ chế đề xuất: PostgreSQL transaction-level advisory lock hoặc shared lock trên một bản ghi quản trị dùng chung, kết hợp kiểm tra lại invariant trong transaction.

## 8. Security Considerations

- Chỉ ADMIN có permission `user:delete`.
- Không cho phép tự xóa tài khoản.
- Không cho phép xóa User đã Soft Delete.
- Không xóa vật lý dữ liệu.
- Không xóa các liên kết `user_roles`.
- Thu hồi Refresh Sessions trong transaction.
- Không log Token, Password hoặc Cookie.
- Không trả về dữ liệu nhạy cảm của User.
- Sử dụng `Cache-Control: no-store`.
- Rate limit theo ADMIN User ID và IP.
- Access Token JWT đã phát hành vẫn có thể sử dụng đến khi hết hạn, tối đa 15 phút theo chính sách MVP.
- Các API yêu cầu User ACTIVE phải tiếp tục kiểm tra trạng thái và `deleted_at` từ Database.

## 9. Acceptance Criteria

- [ ] ADMIN xóa User ACTIVE thành công.
- [ ] ADMIN xóa User LOCKED thành công.
- [ ] ADMIN xóa User DISABLED thành công.
- [ ] Không cho phép xóa User đã Soft Delete.
- [ ] Không cho phép ADMIN tự xóa tài khoản.
- [ ] Không cho phép xóa ADMIN cuối cùng đang ACTIVE.
- [ ] `deleted_at` được cập nhật chính xác.
- [ ] `updated_at` được cập nhật chính xác.
- [ ] Tất cả Refresh Sessions ACTIVE được thu hồi.
- [ ] `revokedSessions` trả về chính xác.
- [ ] Các liên kết `user_roles` được giữ nguyên.
- [ ] Audit Event `USER_DELETED` được ghi nhận.
- [ ] Không có thao tác xóa vật lý.
- [ ] Nếu transaction thất bại, toàn bộ thao tác rollback.
- [ ] Hai request xóa đồng thời không thể cùng thành công.
- [ ] Các API khác không cho phép User đã Soft Delete tiếp tục hoạt động.

## 10. Final Design Summary

| Hạng mục | Quyết định |
|---|---|
| HTTP Method | DELETE |
| Endpoint | `/api/v1/users/{id}` |
| Authentication | Bearer Access Token |
| Authorization | ADMIN + `user:delete` |
| Request Body | Không có |
| Delete Strategy | Soft Delete |
| Database Field | `deleted_at` |
| Allowed Target Status | ACTIVE, LOCKED, DISABLED |
| Self Delete | Không cho phép |
| Last ADMIN Delete | Không cho phép |
| Refresh Session | Revoke toàn bộ ACTIVE |
| Session Revocation Reason | `USER_DELETED` |
| Role Associations | Giữ nguyên |
| Audit Event | `USER_DELETED` |
| Transaction | Bắt buộc |
| Success Response | `200 OK` |
| Restore User | Không hỗ trợ trong MVP |

**Architectural Decision:** ShopSphere sử dụng Soft Delete cho chức năng xóa User. Việc xóa User, thu hồi Refresh Sessions và ghi Audit Log được thực hiện nguyên tử trong cùng transaction. Không xóa vật lý User, Role hoặc lịch sử phân quyền.