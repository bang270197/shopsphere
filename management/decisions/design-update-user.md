# ShopSphere – Update User API Design

**API:** `PATCH /api/v1/users/{id}`  
**Version:** 1.0  
**Status:** Request Contract, Response Contract và Error Contract đã được xác nhận.

---

## 1. Overview

### 1.1. Mục đích

API cho phép ADMIN cập nhật thông tin của một User trong hệ thống ShopSphere.

### 1.2. Endpoint

| Thuộc tính | Giá trị |
|---|---|
| HTTP Method | PATCH |
| Endpoint | `/api/v1/users/{id}` |
| Authentication | Bearer Access Token |
| Authorization | Permission `user:update` |
| Content-Type | `application/json` |
| Success Status | `200 OK` |

### 1.3. Phạm vi cập nhật

API chỉ hỗ trợ cập nhật ba trường:

- `username`
- `email`
- `status`

Không hỗ trợ cập nhật Role, Permission hoặc Password.

Các API quản lý Role sẽ được thiết kế riêng:

- `PUT /api/v1/users/{id}/roles`: Thay thế danh sách Role.
- `POST /api/v1/users/{id}/roles`: Gán thêm Role.
- `DELETE /api/v1/users/{id}/roles/{roleId}`: Gỡ một Role.

Password được xử lý thông qua Change Password hoặc Reset Password API.

---

## 2. Authentication & Authorization

### 2.1. Authentication

- Bắt buộc Bearer Access Token.
- Access Token phải hợp lệ, chưa hết hạn.
- User ID của người thực hiện lấy từ JWT claim `sub`.
- Không nhận thông tin người thực hiện từ Request Body.

### 2.2. Authorization

Chỉ User có permission `user:update` mới được gọi API.

Theo RBAC baseline, ADMIN được cấp permission này.

Backend bắt buộc kiểm tra Permission. Không được chỉ dựa vào việc ẩn/hiện chức năng trên Frontend.

### 2.3. Self-update policy

API này phục vụ ADMIN cập nhật User khác, không phải API tự cập nhật tài khoản.

Nếu `{id}` trùng với User ID trong JWT `sub`, trả về:

- HTTP: `403 Forbidden`
- Error: `SELF_UPDATE_NOT_ALLOWED`

---

## 3. Request Contract

### 3.1. Request URL

```http
PATCH /api/v1/users/{id}
Authorization: Bearer <access-token>
Content-Type: application/json
```

Trong đó:

- `id`: UUID của User cần cập nhật.
- Không nhận `userId` của người thực hiện trong Request Body.

### 3.2. Request Body

```json
{
  "username": "customer01_updated",
  "email": "newemail@example.com",
  "status": "ACTIVE"
}
```

API hỗ trợ cập nhật một hoặc nhiều trường.

**Ví dụ 1 – Chỉ cập nhật Email**

```json
{
  "email": "newemail@example.com"
}
```

**Ví dụ 2 – Chỉ cập nhật Status**

```json
{
  "status": "LOCKED"
}
```

**Ví dụ 3 – Cập nhật Username và Email**

```json
{
  "username": "customer01_new",
  "email": "newemail@example.com"
}
```

### 3.3. Field Specification

| Field | Type | Required | Validation |
|---|---|---|---|
| `username` | String | No | 4–50 ký tự, đúng regex, unique |
| `email` | String | No | Email hợp lệ, tối đa 255 ký tự, unique |
| `status` | String | No | ACTIVE, LOCKED, DISABLED |

#### Username

| Tiêu chí | Quy tắc |
|---|---|
| Minimum length | 4 |
| Maximum length | 50 |
| Trim | Có, chỉ đầu/cuối |
| Khoảng trắng bên trong | Không cho phép |
| Ký tự hợp lệ | A-Z, a-z, 0-9, `_`, `.` |
| Case sensitivity | Không phân biệt hoa/thường |
| Uniqueness | Bắt buộc |
| Username của User soft-delete | Không được tái sử dụng |

Regex:

```regex
^[A-Za-z0-9_.]{4,50}$
```

Ví dụ hợp lệ:

```json
{
  "username": "customer_01"
}
```

Ví dụ không hợp lệ:

```json
{
  "username": "cus"
}
```

```json
{
  "username": "customer 01"
}
```

```json
{
  "username": "customer@01"
}
```

#### Email

| Tiêu chí | Quy tắc |
|---|---|
| Type | String |
| Format | Email hợp lệ |
| Maximum length | 255 |
| Trim | Có, chỉ đầu/cuối |
| Case sensitivity | Không phân biệt hoa/thường |
| Uniqueness | Bắt buộc |
| Email của User soft-delete | Không được tái sử dụng |
| OTP verification | Không yêu cầu trong MVP |

Ví dụ:

```json
{
  "email": "newemail@example.com"
}
```

#### Status

Chỉ chấp nhận ba giá trị:

```text
ACTIVE
LOCKED
DISABLED
```

Không cho phép cập nhật trực tiếp:

- `DELETED`
- `deleted_at`

Soft Delete sẽ được thiết kế thành chức năng riêng.

### 3.4. PATCH Semantics

| Trường hợp | Ví dụ | Xử lý |
|---|---|---|
| Không gửi field | Chỉ gửi email | Giữ nguyên field còn lại |
| Gửi null | `"email": null` | Reject |
| Chuỗi rỗng | `"email": ""` | Reject |
| Toàn khoảng trắng | `"email": "   "` | Trim thành rỗng, reject |
| Giá trị giống hiện tại | Gửi lại email hiện tại | No-op |
| Empty Object | `{}` | Reject |
| Empty Body | Không có body | Reject |
| JSON Array | `[]` | Reject |
| Field không hỗ trợ | `"roles": ["ADMIN"]` | Reject |

Nguyên tắc:

- Omitted field: giữ nguyên giá trị hiện tại.
- Null: không có nghĩa là xóa dữ liệu, phải reject.
- Empty string: reject.
- Unknown field: reject toàn bộ request.
- Không được âm thầm bỏ qua field không hỗ trợ.

### 3.5. Unsupported Fields

Các field không được phép cập nhật:

| Field | Lý do |
|---|---|
| `roles` | Có API quản lý Role riêng |
| `permissions` | Quản lý thông qua Role/Permission |
| `password` | Change Password / Reset Password |
| `passwordHash` | Dữ liệu nội bộ |
| `id` | Không được thay đổi định danh |
| `createdAt` | Dữ liệu hệ thống |
| `deletedAt` | Soft Delete riêng |
| `failedLoginAttempts` | Dữ liệu bảo mật |
| `lockedUntil` | Dữ liệu bảo mật |
| `version` | Dữ liệu concurrency nội bộ |

Nếu Request chứa field không được hỗ trợ, trả về:

`400 UNSUPPORTED_FIELD`

### 3.6. Atomic Validation

Toàn bộ Request phải được validate trước khi thực hiện cập nhật.

Ví dụ:

```json
{
  "username": "new_username",
  "email": "invalid-email",
  "status": "ACTIVE"
}
```

Vì Email không hợp lệ nên toàn bộ request bị từ chối.

Không được cập nhật riêng Username hoặc Status.

### 3.7. No-op Update

Nếu giá trị sau khi chuẩn hóa giống giá trị hiện tại:

- Không cập nhật field.
- Không ghi Audit Event tương ứng.
- Không thay đổi `updated_at`.

Nếu toàn bộ field đều không thay đổi:

- Trả `200 OK`.
- Trả User Detail hiện tại.
- Không ghi Audit Event.
- Giữ nguyên `updatedAt`.

---

## 4. Business Rules

### 4.1. Username và Email

- Username và Email phải unique, không phân biệt hoa/thường.
- Không cho phép tái sử dụng Username hoặc Email của User đã soft-delete.
- Kiểm tra uniqueness phải loại trừ chính User đang cập nhật.
- Database Unique Index là lớp bảo vệ cuối cùng.
- Nếu phát hiện trùng, trả HTTP 409.

### 4.2. Email Update

Trong MVP:

- ADMIN được phép cập nhật Email trực tiếp.
- Không yêu cầu OTP xác minh Email.
- Phải ghi Audit Event khi Email thực sự thay đổi.

### 4.3. Status Update

ADMIN được phép chuyển đổi giữa:

```text
ACTIVE
LOCKED
DISABLED
```

Quy tắc khi thay đổi trạng thái:

| Transition | Xử lý |
|---|---|
| ACTIVE → LOCKED | Thu hồi toàn bộ Refresh Sessions đang ACTIVE |
| ACTIVE → DISABLED | Thu hồi toàn bộ Refresh Sessions đang ACTIVE |
| LOCKED → ACTIVE | Reset `failed_login_attempts = 0`, `locked_until = NULL` |
| DISABLED → ACTIVE | Reset `failed_login_attempts = 0`, `locked_until = NULL` |
| LOCKED → DISABLED | Thu hồi Refresh Sessions đang ACTIVE nếu còn |
| DISABLED → LOCKED | Không cho phép tự động mở khóa theo thời gian |

Các trạng thái khác nhau nhưng cùng giá trị hiện tại được xem là No-op.

**Lưu ý về Manual Lock:**

Khi ADMIN chủ động chuyển User sang `LOCKED`, cần phân biệt với việc hệ thống tự động khóa sau 5 lần đăng nhập sai:

- Manual Lock: `locked_until = NULL`, không tự động mở khóa.
- Automatic Lock: `locked_until` có thời điểm hết hạn, theo chính sách Login đã thống nhất.

Login Service chỉ được tự động mở khóa khi `locked_until IS NOT NULL` và đã hết hạn.

### 4.4. ADMIN Protection

Không được:

- Khóa ADMIN cuối cùng còn ACTIVE.
- Disable ADMIN cuối cùng còn ACTIVE.
- Xóa mềm ADMIN cuối cùng còn ACTIVE.
- Tự khóa hoặc tự disable tài khoản ADMIN thông qua API này.

Định nghĩa Active ADMIN:

- User có `status = ACTIVE`.
- User chưa soft-delete.
- Có liên kết User–Role đang hoạt động với Role ADMIN.
- Role ADMIN chưa soft-delete.

Nếu thao tác làm số lượng Active ADMIN giảm xuống 0:

```http
409 Conflict
```

```text
LAST_ACTIVE_ADMIN_PROTECTED
```

Phải kiểm tra trong transaction và sử dụng cơ chế locking phù hợp để chống race condition.

### 4.5. Access Token và Refresh Session

Khi User chuyển sang `LOCKED` hoặc `DISABLED`:

- Thu hồi tất cả Refresh Sessions đang ACTIVE.
- Không thể dùng Refresh Token để cấp Access Token mới.
- Access Token JWT đã phát hành vẫn có thể sử dụng đến khi hết hạn, tối đa 15 phút, theo trade-off MVP đã chấp nhận.

---

## 5. Response Contract

### 5.1. HTTP Status

```http
200 OK
```

### 5.2. Response Body

Tái sử dụng cấu trúc User Detail Response của:

`GET /api/v1/users/{id}`

```json
{
  "success": true,
  "data": {
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "username": "customer01_updated",
    "email": "newemail@example.com",
    "status": "ACTIVE",
    "roles": [
      "CUSTOMER"
    ],
    "createdAt": "2026-12-20T08:30:00Z",
    "updatedAt": "2026-12-28T09:30:00Z",
    "lastLoginAt": "2026-12-28T08:30:00Z",
    "passwordChangedAt": "2026-12-25T08:30:00Z"
  },
  "timestamp": "2026-12-28T09:30:00Z"
}
```

### 5.3. Response Fields

| Field | Type | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | User ID |
| `username` | String | No | Username hiện tại |
| `email` | String | No | Email hiện tại |
| `status` | String | No | User Status |
| `roles` | String[] | No | Danh sách Role |
| `createdAt` | DateTime | No | Thời điểm tạo |
| `updatedAt` | DateTime | No | Thời điểm cập nhật |
| `lastLoginAt` | DateTime | Yes | Lần đăng nhập gần nhất |
| `passwordChangedAt` | DateTime | Yes | Lần đổi mật khẩu gần nhất |
| `timestamp` | DateTime | No | Thời điểm tạo Response |

Quy tắc:

- `roles` lấy từ Database.
- Chỉ lấy User–Role association đang hoạt động và Role chưa soft-delete.
- Không có Role trả về `[]`.
- `lastLoginAt` và `passwordChangedAt` có thể là `null`.
- Tất cả DateTime sử dụng UTC, ISO-8601.
- Không trả dữ liệu nhạy cảm.

### 5.4. UpdatedAt

| Trường hợp | Xử lý |
|---|---|
| Username thay đổi | Cập nhật |
| Email thay đổi | Cập nhật |
| Status thay đổi | Cập nhật |
| Không có thay đổi thực tế | Giữ nguyên |
| Request không hợp lệ | Không cập nhật |

### 5.5. Security Headers

```http
Cache-Control: no-store
Content-Type: application/json
```

Không trả về:

- `passwordHash`
- `failedLoginAttempts`
- `lockedUntil`
- `deletedAt`
- `version`
- Access Token / Refresh Token
- Audit metadata nội bộ

### 5.6. Transaction Consistency

Chỉ trả Response thành công sau khi:

1. Cập nhật User thành công.
2. Thu hồi Refresh Sessions thành công nếu cần.
3. Ghi Audit Event thành công.
4. Transaction commit thành công.

Nếu một bước thất bại, toàn bộ transaction rollback.

---

## 6. Error Contract

### 6.1. Error Response Format

```json
{
  "success": false,
  "error": {
    "code": "USERNAME_ALREADY_EXISTS",
    "message": "Username already exists."
  },
  "timestamp": "2026-12-28T10:00:00Z"
}
```

Với lỗi validation nhiều field, có thể bổ sung `details`:

```json
{
  "success": false,
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "One or more fields are invalid.",
    "details": [
      {
        "field": "username",
        "code": "INVALID_FORMAT",
        "message": "Username must contain 4 to 50 valid characters."
      },
      {
        "field": "status",
        "code": "INVALID_VALUE",
        "message": "Status must be ACTIVE, LOCKED or DISABLED."
      }
    ]
  },
  "timestamp": "2026-12-28T10:00:00Z"
}
```

### 6.2. Request Validation Errors

| HTTP | Error Code | Điều kiện |
|---|---|---|
| 400 | `INVALID_UUID` | Path ID không đúng UUID |
| 400 | `INVALID_REQUEST` | JSON malformed hoặc request không hợp lệ |
| 400 | `VALIDATION_ERROR` | Username, Email hoặc Status không hợp lệ |
| 400 | `EMPTY_UPDATE_REQUEST` | Body rỗng hoặc không có field được hỗ trợ |
| 400 | `UNSUPPORTED_FIELD` | Request chứa field không được hỗ trợ |

### 6.3. Authentication & Authorization Errors

| HTTP | Error Code | Điều kiện |
|---|---|---|
| 401 | `MISSING_ACCESS_TOKEN` | Không gửi Access Token |
| 401 | `INVALID_ACCESS_TOKEN` | Token không hợp lệ |
| 401 | `ACCESS_TOKEN_EXPIRED` | Token hết hạn |
| 401 | `UNSUPPORTED_TOKEN_TYPE` | Token không đúng loại |
| 403 | `FORBIDDEN` | Không có permission `user:update` |
| 403 | `SELF_UPDATE_NOT_ALLOWED` | ADMIN cập nhật chính mình |

### 6.4. User & Uniqueness Errors

| HTTP | Error Code | Điều kiện |
|---|---|---|
| 404 | `USER_NOT_FOUND` | User không tồn tại hoặc đã soft-delete |
| 409 | `USERNAME_ALREADY_EXISTS` | Username đã được User khác sử dụng |
| 409 | `EMAIL_ALREADY_EXISTS` | Email đã được User khác sử dụng |

Uniqueness phải bao gồm cả User đã soft-delete.

### 6.5. Business Rule Errors

| HTTP | Error Code | Điều kiện |
|---|---|---|
| 409 | `LAST_ACTIVE_ADMIN_PROTECTED` | Không được khóa hoặc disable ADMIN cuối cùng |
| 409 | `INVALID_STATUS_TRANSITION` | Vi phạm quy tắc chuyển trạng thái |
| 429 | `TOO_MANY_REQUESTS` | Vượt Rate Limit |

Trong MVP, các trạng thái ACTIVE, LOCKED, DISABLED có thể chuyển đổi theo quyền ADMIN, ngoại trừ các invariant bảo vệ ADMIN và chính sách không tự khóa/disable tài khoản ADMIN.

### 6.6. System Errors

| HTTP | Error Code | Điều kiện |
|---|---|---|
| 500 | `INTERNAL_SERVER_ERROR` | Lỗi xử lý nội bộ |
| 503 | `SERVICE_UNAVAILABLE` | Database hoặc dependency không khả dụng |

Không trả SQL, stack trace, tên bảng hoặc thông tin cấu hình nội bộ.

---

## 7. Processing Flow

### 7.1. Tổng quan

1. Nhận PATCH Request.
2. Spring Security xác thực JWT.
3. Kiểm tra permission `user:update`.
4. Validate UUID trong Path.
5. Kiểm tra target User tồn tại và chưa soft-delete.
6. Kiểm tra self-update.
7. Parse và validate toàn bộ Request Body.
8. Chuẩn hóa Username và Email.
9. Kiểm tra uniqueness.
10. Kiểm tra business rules.
11. Bắt đầu transaction cập nhật.
12. Lock dữ liệu cần thiết và kiểm tra lại invariant.
13. Cập nhật User.
14. Thu hồi Refresh Sessions nếu cần.
15. Ghi Audit Events.
16. Commit transaction.
17. Trả User Detail Response.

### 7.2. Authentication và Authorization

- JWT Filter kiểm tra chữ ký, issuer, audience, expiry và token type.
- User ID lấy từ claim `sub`.
- Kiểm tra permission `user:update`.
- Nếu không có quyền, trả `403 FORBIDDEN` trước khi truy vấn target User.

### 7.3. User Lookup

- Tìm User theo Path ID.
- Chỉ lấy User chưa soft-delete.
- Nếu không tồn tại, trả `404 USER_NOT_FOUND`.

### 7.4. Request Validation

Validate toàn bộ request trước khi ghi Database.

Kiểm tra:

- Field có được hỗ trợ không.
- Field có null không.
- Username có đúng format không.
- Email có đúng format không.
- Status có thuộc enum không.
- Request có ít nhất một field không.

### 7.5. Uniqueness Validation

Kiểm tra Username và Email không trùng với User khác.

Phải tính đến:

- Không phân biệt hoa/thường.
- Bao gồm User đã soft-delete.
- Loại trừ chính User đang cập nhật.

Database unique index là lớp bảo vệ cuối cùng để tránh race condition.

Nếu xảy ra unique constraint violation, map về `409 USERNAME_ALREADY_EXISTS` hoặc `409 EMAIL_ALREADY_EXISTS`.

### 7.6. Transaction

Các thao tác sau phải nằm trong cùng transaction:

- Update User.
- Revoke Refresh Sessions nếu status chuyển sang LOCKED hoặc DISABLED.
- Reset Lockout metadata khi chuyển sang ACTIVE.
- Insert Audit Events.

Nếu bất kỳ thao tác nào thất bại, rollback toàn bộ.

### 7.7. Concurrency và Last ADMIN Protection

Không chỉ kiểm tra số lượng ADMIN ACTIVE ở tầng Java.

Cần sử dụng transaction và locking phù hợp, ví dụ:

- PostgreSQL advisory transaction lock.
- Hoặc shared row `SELECT ... FOR UPDATE`.

Sau khi lock:

1. Đọc lại trạng thái User.
2. Đọc lại Role ADMIN và User–Role association.
3. Đếm Active ADMIN.
4. Kiểm tra thao tác có làm số Active ADMIN về 0 không.
5. Chỉ cho phép update khi invariant vẫn được bảo đảm.

Các API gán/gỡ ADMIN Role và Soft Delete User trong tương lai cũng phải tuân thủ cùng invariant này.

---

## 8. Audit Events

Bảng sử dụng:

`identity.user_security_events`

Các Event cần ghi khi có thay đổi thực tế:

| Event Type | Điều kiện |
|---|---|
| `USERNAME_CHANGED` | Username thay đổi |
| `EMAIL_CHANGED` | Email thay đổi |
| `ACCOUNT_LOCKED` | User chuyển sang LOCKED |
| `ACCOUNT_DISABLED` | User chuyển sang DISABLED |
| `ACCOUNT_ACTIVATED` | User chuyển sang ACTIVE |

Đối với `ACCOUNT_LOCKED`, metadata cần phân biệt:

- `source = ADMIN_MANUAL`
- `source = LOGIN_FAILURE`

Audit metadata có thể ghi nhận giá trị trước/sau của các trường thay đổi, actor User ID và lý do thao tác nếu có.

Không lưu:

- Password.
- Access Token.
- Refresh Token.
- CAPTCHA answer.
- Secret.

Audit Event là append-only, không được cập nhật hoặc xóa.

Nếu không có thay đổi thực tế thì không ghi Audit Event.

---

## 9. Database Considerations

### 9.1. Users

Các trường liên quan:

- `id`
- `username`
- `email`
- `password_hash`
- `status`
- `failed_login_attempts`
- `locked_until`
- `password_changed_at`
- `last_login_at`
- `created_at`
- `updated_at`
- `deleted_at`

### 9.2. Username và Email Unique Index

Do Username và Email không được tái sử dụng kể cả sau soft-delete:

```sql
CREATE UNIQUE INDEX uq_users_username_lower
ON identity.users (LOWER(username));

CREATE UNIQUE INDEX uq_users_email_lower
ON identity.users (LOWER(email));
```

Không sử dụng partial unique index chỉ áp dụng cho User chưa soft-delete.

### 9.3. Refresh Sessions

Dự kiến sử dụng bảng:

`identity.refresh_sessions`

Khi User bị LOCKED hoặc DISABLED:

```sql
UPDATE identity.refresh_sessions
SET status = 'REVOKED',
    revoked_at = CURRENT_TIMESTAMP,
    revocation_reason = 'USER_STATUS_CHANGED',
    updated_at = CURRENT_TIMESTAMP
WHERE user_id = :userId
  AND status = 'ACTIVE'
  AND revoked_at IS NULL;
```

Chỉ đếm những Session thực sự chuyển từ ACTIVE sang REVOKED.

Chi tiết schema Refresh Sessions sẽ được thiết kế khi triển khai Refresh Token API.

### 9.4. Cross-schema Rules

- Không truy cập Repository hoặc bảng của module khác.
- Identity & Access chỉ quản lý dữ liệu thuộc Identity & Access.
- Không tạo Cross-schema Foreign Key.
- Sử dụng logical IDs và module contracts.

---

## 10. Acceptance Criteria

### Authentication & Authorization

- [ ] Không có Access Token → 401.
- [ ] Access Token không hợp lệ → 401.
- [ ] Access Token hết hạn → 401.
- [ ] Không có `user:update` → 403.
- [ ] ADMIN cập nhật chính mình → 403 `SELF_UPDATE_NOT_ALLOWED`.

### Request Validation

- [ ] UUID hợp lệ.
- [ ] Username đúng độ dài và format.
- [ ] Email đúng format.
- [ ] Status thuộc ACTIVE, LOCKED, DISABLED.
- [ ] Omitted field giữ nguyên.
- [ ] Null bị từ chối.
- [ ] Empty string bị từ chối.
- [ ] Empty body bị từ chối.
- [ ] `{}` bị từ chối.
- [ ] Field không hỗ trợ bị từ chối.
- [ ] Request nhiều field có một field sai phải rollback toàn bộ.

### User & Uniqueness

- [ ] User không tồn tại → 404.
- [ ] User soft-delete → 404.
- [ ] Username trùng → 409.
- [ ] Email trùng → 409.
- [ ] Username uniqueness không phân biệt hoa/thường.
- [ ] Email uniqueness không phân biệt hoa/thường.
- [ ] Không tái sử dụng Username/Email của User soft-delete.

### Business Rules

- [ ] ACTIVE → LOCKED thu hồi Refresh Sessions.
- [ ] ACTIVE → DISABLED thu hồi Refresh Sessions.
- [ ] LOCKED → ACTIVE reset Lockout metadata.
- [ ] DISABLED → ACTIVE reset Lockout metadata.
- [ ] ADMIN cuối cùng không thể bị LOCKED.
- [ ] ADMIN cuối cùng không thể bị DISABLED.
- [ ] Không thể tự khóa hoặc tự disable ADMIN.
- [ ] Manual Lock không tự động mở khóa sau 15 phút.
- [ ] Access Token cũ có thể còn hiệu lực tối đa 15 phút theo MVP policy.

### Response

- [ ] Trả 200 với User Detail Response.
- [ ] Roles lấy từ Database.
- [ ] Không trả thông tin nhạy cảm.
- [ ] DateTime UTC ISO-8601.
- [ ] No-op trả 200 và giữ nguyên `updatedAt`.
- [ ] Không có Audit Event khi không thay đổi.
- [ ] Chỉ trả thành công sau transaction commit.

### Transaction & Audit

- [ ] Update User và Revoke Session cùng transaction.
- [ ] Update User và Audit cùng transaction.
- [ ] Lỗi bất kỳ bước nào phải rollback.
- [ ] Audit không chứa Password hoặc Token.
- [ ] Last ADMIN invariant được bảo vệ trước race condition.

---

## 11. Implementation Checklist

### Backend

- [ ] Tạo `UpdateUserRequest`.
- [ ] Tạo validation cho Username, Email, Status.
- [ ] Xử lý unknown JSON fields.
- [ ] Tạo `PATCH /api/v1/users/{id}` Controller.
- [ ] Implement permission check `user:update`.
- [ ] Implement self-update check.
- [ ] Implement User lookup.
- [ ] Implement uniqueness validation.
- [ ] Implement Last ADMIN protection.
- [ ] Implement User update transaction.
- [ ] Implement Refresh Session revocation.
- [ ] Implement Lockout metadata reset.
- [ ] Implement Audit Event.
- [ ] Mapping Entity sang User Detail Response.
- [ ] Mapping exceptions sang Error Contract.

### Testing

- [ ] Unit Test validation.
- [ ] Unit Test business rules.
- [ ] Integration Test Controller.
- [ ] Integration Test Database transaction.
- [ ] Test uniqueness race condition.
- [ ] Test concurrent Last ADMIN protection.
- [ ] Test Refresh Session revocation.
- [ ] Test Audit rollback.
- [ ] Test no-op update.
- [ ] Test response không chứa dữ liệu nhạy cảm.

---

## 12. Final Design Decisions

| STT | Quyết định | Trạng thái |
|---|---|---|
| 1 | Sử dụng PATCH thay vì PUT | Confirmed |
| 2 | Chỉ cập nhật Username, Email, Status | Confirmed |
| 3 | Role/Permission có API riêng | Confirmed |
| 4 | ADMIN có permission `user:update` | Confirmed |
| 5 | Không cho phép tự cập nhật qua API này | Confirmed |
| 6 | Không cập nhật User soft-delete | Confirmed |
| 7 | Username/Email unique không phân biệt hoa thường | Confirmed |
| 8 | Không tái sử dụng Username/Email soft-delete | Confirmed |
| 9 | Email update không cần OTP trong MVP | Confirmed |
| 10 | LOCKED/DISABLED thu hồi Refresh Sessions | Confirmed |
| 11 | ACTIVE reset Lockout metadata | Confirmed |
| 12 | Bảo vệ ADMIN cuối cùng | Confirmed |
| 13 | PATCH omitted giữ nguyên | Confirmed |
| 14 | PATCH null bị từ chối | Confirmed |
| 15 | Empty body và `{}` bị từ chối | Confirmed |
| 16 | Unknown fields bị từ chối | Confirmed |
| 17 | Atomic validation và update | Confirmed |
| 18 | No-op không ghi Audit | Confirmed |
| 19 | Response tái sử dụng User Detail | Confirmed |
| 20 | Response thành công sau transaction commit | Confirmed |
| 21 | Error Contract thống nhất | Confirmed |

---

**Kết luận:** API Update User đã hoàn thành thiết kế Request Contract, Response Contract và Error Contract. Các nội dung về transaction, audit, session revocation và bảo vệ ADMIN được đưa vào baseline thiết kế để làm cơ sở triển khai và kiểm thử.