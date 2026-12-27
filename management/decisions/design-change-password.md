# ShopSphere – Change Password API Design

**Version:** 1.0  
**Module:** Identity & Access  
**Endpoint:** `POST /api/v1/auth/change-password`  
**Status:** Design Approved  
**Architecture:** Modular Monolith – DDD / Hexagonal Architecture

---

# 1. Overview

## 1.1. Mục đích

API cho phép User đang đăng nhập chủ động thay đổi mật khẩu của chính mình.

Các trách nhiệm chính:

- Xác thực mật khẩu hiện tại.
- Kiểm tra tính hợp lệ của mật khẩu mới.
- Mã hóa mật khẩu mới bằng BCrypt.
- Cập nhật thông tin xác thực trong Database.
- Thu hồi toàn bộ Refresh Sessions hiện tại.
- Ghi nhận Security Audit Event.
- Buộc User đăng nhập lại bằng mật khẩu mới trên tất cả thiết bị.

## 1.2. Endpoint

| Property | Value |
|---|---|
| HTTP Method | POST |
| Endpoint | `/api/v1/auth/change-password` |
| Authentication | Required |
| Authorization | Authenticated User |
| Content-Type | `application/json` |
| Success Status | `200 OK` |

## 1.3. Scope

API chỉ cho phép User thay đổi mật khẩu của chính mình.

Không cho phép:

- Thay đổi mật khẩu của User khác.
- Truyền User ID từ Client.
- Thay đổi User Status.
- Thay đổi Roles.
- Cấp Access Token mới.
- Tự động đăng nhập lại sau khi đổi mật khẩu.

---

# 2. Business Rules

| # | Rule | Description |
|---|---|---|
| 1 | Authentication | Bắt buộc Bearer Access Token |
| 2 | User Identity | Lấy User ID từ JWT `sub` |
| 3 | User Status | Chỉ User ACTIVE được đổi mật khẩu |
| 4 | Soft Delete | User chưa bị soft-delete |
| 5 | Current Password | Bắt buộc xác thực mật khẩu hiện tại |
| 6 | New Password | Phải khác Current Password |
| 7 | Confirm Password | Phải trùng New Password |
| 8 | Password Length | Tối thiểu 8 ký tự |
| 9 | Password Byte Limit | Tối đa 72 bytes UTF-8 |
| 10 | Password Encoding | BCrypt |
| 11 | Session Revocation | Thu hồi toàn bộ Refresh Sessions |
| 12 | Audit | Ghi `PASSWORD_CHANGED` |
| 13 | Transaction | Update + Revoke + Audit cùng Transaction |

### 2.1. Account Status Policy

| User Status | Soft Delete | Access |
|---|---|---|
| ACTIVE | No | Allowed |
| LOCKED | No | Denied |
| DISABLED | No | Denied |
| Any status | Yes | Denied |

Nếu User không ACTIVE hoặc đã soft-delete:

- HTTP `403 Forbidden`
- Error Code `ACCOUNT_NOT_ACTIVE`

Nếu JWT hợp lệ nhưng không tìm thấy User trong Database:

- HTTP `401 Unauthorized`
- Error Code `INVALID_ACCESS_TOKEN`

### 2.2. Password Policy

Kế thừa chính sách Password đã thống nhất ở Register/Login:

- Tối thiểu 8 ký tự.
- Tối đa 72 bytes UTF-8.
- Không bắt buộc chữ hoa.
- Không bắt buộc chữ thường.
- Không bắt buộc chữ số.
- Không bắt buộc ký tự đặc biệt.
- Không trim.
- Không normalize.
- New Password không được giống Current Password.

Lưu ý: 72 bytes UTF-8 không đồng nghĩa với 72 ký tự.

---

# 3. Request Contract

## 3.1. HTTP Request

```http
POST /api/v1/auth/change-password HTTP/1.1
Host: localhost:8080
Authorization: Bearer <access-token>
Content-Type: application/json
```

## 3.2. Request Body

```json
{
  "currentPassword": "OldPassword123",
  "newPassword": "NewStrongPass456",
  "confirmNewPassword": "NewStrongPass456"
}
```

## 3.3. Request Field Definitions

| Field | Type | Required | Validation |
|---|---|---|---|
| `currentPassword` | String | Yes | Không được rỗng |
| `newPassword` | String | Yes | Tối thiểu 8 ký tự, tối đa 72 bytes UTF-8 |
| `confirmNewPassword` | String | Yes | Phải trùng chính xác New Password |

### Current Password

- Không trim hoặc normalize.
- So sánh với Password Hash bằng BCrypt `matches()`.
- Không trả Password Hash cho Client.

### New Password

- Không trim hoặc normalize.
- Phải khác Current Password.
- Backend mã hóa bằng BCrypt trước khi lưu.

### Confirm New Password

- Chỉ dùng để xác nhận.
- Không lưu Database.
- So sánh chính xác với `newPassword`.

## 3.4. Fields Not Allowed

| Field | Reason |
|---|---|
| `userId` | Lấy từ JWT `sub` |
| `passwordHash` | Backend tự mã hóa |
| `status` | Không cho Client thay đổi |
| `roles` | Không thuộc nghiệp vụ |
| `failedLoginAttempts` | Internal security data |
| `lockedUntil` | Internal security data |

---

# 4. Response Contract

## 4.1. Success Response

**HTTP Status:** `200 OK`

```json
{
  "success": true,
  "data": {
    "message": "Password changed successfully.",
    "passwordChangedAt": "2026-12-25T08:30:00Z",
    "revokedSessions": 3
  },
  "timestamp": "2026-12-25T08:30:00Z"
}
```

## 4.2. Response Field Definitions

| Field | Type | Description |
|---|---|---|
| `success` | Boolean | Kết quả xử lý |
| `data.message` | String | Thông báo đổi mật khẩu thành công |
| `data.passwordChangedAt` | ISO-8601 | Thời điểm đổi mật khẩu |
| `data.revokedSessions` | Integer | Số Refresh Sessions đã thu hồi |
| `timestamp` | ISO-8601 | Thời điểm tạo Response |

## 4.3. Response Rules

- `revokedSessions` đếm số Session chuyển từ ACTIVE sang REVOKED trong lần đổi mật khẩu hiện tại.
- Không có Session ACTIVE thì trả `0`.
- Thu hồi toàn bộ Refresh Sessions, bao gồm Session đang thực hiện đổi mật khẩu.
- Không cấp Access Token mới.
- Không trả Refresh Token mới.
- Xóa Refresh Token Cookie bằng `Set-Cookie` với `Max-Age=0`.
- Frontend xóa Access Token và chuyển User về Login.

### HTTP Response Headers

```http
HTTP/1.1 200 OK
Cache-Control: no-store
Set-Cookie: refresh_token=; HttpOnly; Path=/api/v1/auth; SameSite=Lax; Max-Age=0
Content-Type: application/json
```

Cookie phải được xóa với cấu hình phù hợp với Cookie ban đầu, bao gồm Name, Path, Domain nếu có, Secure và SameSite.

## 4.4. Access Token Limitation

Việc thu hồi Refresh Sessions không tự động vô hiệu hóa JWT Access Token đã cấp.

Với MVP hiện tại:

- Access Token cũ có thể còn sử dụng được tối đa 15 phút.
- Refresh Token cũ không thể sử dụng để cấp Access Token mới.
- Sau khi đổi mật khẩu, Frontend phải xóa Access Token và yêu cầu đăng nhập lại.

Đây là trade-off được chấp nhận trong MVP.

---

# 5. Error Response Contract

## 5.1. Unified Error Format

```json
{
  "success": false,
  "error": {
    "code": "INVALID_CURRENT_PASSWORD",
    "message": "Current password is incorrect."
  },
  "timestamp": "2026-12-25T09:00:00Z"
}
```

## 5.2. Error Codes

| HTTP | Error Code | Description |
|---|---|---|
| 400 | `INVALID_REQUEST` | Request Body không hợp lệ |
| 400 | `VALIDATION_ERROR` | Thiếu trường hoặc vi phạm validation |
| 400 | `PASSWORD_MISMATCH` | New Password và Confirm không trùng |
| 400 | `NEW_PASSWORD_SAME_AS_CURRENT` | New Password giống Current Password |
| 401 | `MISSING_ACCESS_TOKEN` | Không gửi Bearer Token |
| 401 | `INVALID_ACCESS_TOKEN` | JWT không hợp lệ |
| 401 | `ACCESS_TOKEN_EXPIRED` | Access Token hết hạn |
| 401 | `UNSUPPORTED_TOKEN_TYPE` | Token không phải Access Token |
| 401 | `INVALID_CURRENT_PASSWORD` | Current Password không chính xác |
| 403 | `ACCOUNT_NOT_ACTIVE` | User LOCKED, DISABLED hoặc soft-deleted |
| 429 | `TOO_MANY_REQUESTS` | Vượt giới hạn Request |
| 500 | `INTERNAL_SERVER_ERROR` | Lỗi xử lý nội bộ |
| 503 | `SERVICE_UNAVAILABLE` | Database hoặc dependency tạm thời không khả dụng |

## 5.3. Important Error Handling

### Invalid Current Password

```json
{
  "success": false,
  "error": {
    "code": "INVALID_CURRENT_PASSWORD",
    "message": "Current password is incorrect."
  },
  "timestamp": "2026-12-25T09:00:00Z"
}
```

- HTTP `401`.
- Không cập nhật Password.
- Không thu hồi Refresh Sessions.
- Không ghi `PASSWORD_CHANGED`.

### Password Mismatch

- HTTP `400`.
- Error Code `PASSWORD_MISMATCH`.

### New Password Same As Current

- HTTP `400`.
- Error Code `NEW_PASSWORD_SAME_AS_CURRENT`.

---

# 6. Brute-force Protection & Rate Limiting

Change Password và Login là hai nghiệp vụ xác thực khác nhau.

Đã thống nhất:

- Không áp dụng cơ chế khóa tài khoản sau 5 lần nhập sai Current Password.
- Không tăng `failed_login_attempts` khi nhập sai Current Password.
- Không thay đổi chính sách Account Lockout của Login API.
- Áp dụng Rate Limiting riêng cho Change Password theo User ID và IP.
- Vượt giới hạn trả `429 TOO_MANY_REQUESTS`.

Mục tiêu là tránh trường hợp kẻ tấn công cố tình gửi Current Password sai để khóa tài khoản người khác.

Giới hạn Request cụ thể sẽ được cấu hình khi triển khai Rate Limiting.

---

# 7. Request Processing Flow

## 7.1. High-Level Flow

```text
Frontend
   |
   | POST /api/v1/auth/change-password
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
Rate Limit Check
   |
   +---- Exceeded
   |        |
   |        +---- 429 TOO_MANY_REQUESTS
   |
   v
Validate Request Body
   |
   +---- Invalid
   |        |
   |        +---- 400 VALIDATION_ERROR
   |
   v
AuthService.changePassword(userId, request)
   |
   v
Load User from Database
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
Verify Current Password
   |
   +---- Incorrect
   |        |
   |        +---- 401 INVALID_CURRENT_PASSWORD
   |
   v
Validate New Password
   |
   +---- Same as Current
   |        |
   |        +---- 400 NEW_PASSWORD_SAME_AS_CURRENT
   |
   v
BCrypt Encode New Password
   |
   v
Update User Password
   |
   v
Revoke All ACTIVE Refresh Sessions
   |
   v
Insert PASSWORD_CHANGED Audit
   |
   v
Commit Transaction
   |
   v
Clear Refresh Token Cookie
   |
   v
200 OK
```

## 7.2. Detailed Processing Steps

1. Frontend gửi Request kèm Bearer Access Token.
2. Spring Security xác thực JWT.
3. Extract User ID từ JWT `sub`.
4. Kiểm tra Rate Limit theo User ID và IP.
5. Validate Request Body.
6. Load User từ Database.
7. Kiểm tra User tồn tại.
8. Kiểm tra User có trạng thái ACTIVE và chưa soft-delete.
9. Xác thực Current Password bằng BCrypt.
10. Kiểm tra New Password khác Current Password.
11. BCrypt Encode New Password.
12. Cập nhật `password_hash`.
13. Cập nhật `password_changed_at`.
14. Reset `failed_login_attempts = 0`.
15. Thu hồi toàn bộ Refresh Sessions ACTIVE.
16. Ghi Security Audit Event `PASSWORD_CHANGED`.
17. Commit Database Transaction.
18. Xóa Refresh Token Cookie.
19. Trả `200 OK`.
20. Frontend xóa Access Token và chuyển User về Login.

---

# 8. Database Transaction Design

## 8.1. Transaction Scope

Ba thao tác Database phải nằm trong cùng một Transaction:

1. Update User Password.
2. Revoke toàn bộ Refresh Sessions.
3. Insert Security Audit Event.

Nếu một thao tác thất bại, toàn bộ Transaction phải rollback.

## 8.2. Update User Password

```sql
UPDATE identity.users
SET password_hash = :newPasswordHash,
    password_changed_at = CURRENT_TIMESTAMP,
    failed_login_attempts = 0,
    updated_at = CURRENT_TIMESTAMP
WHERE id = :userId
  AND status = 'ACTIVE'
  AND deleted_at IS NULL;
```

Phải đảm bảo User vẫn ACTIVE tại thời điểm cập nhật.

## 8.3. Revoke Refresh Sessions

```sql
UPDATE identity.refresh_sessions
SET status = 'REVOKED',
    revoked_at = CURRENT_TIMESTAMP,
    revocation_reason = 'PASSWORD_CHANGED',
    updated_at = CURRENT_TIMESTAMP
WHERE user_id = :userId
  AND status = 'ACTIVE'
  AND revoked_at IS NULL;
```

Số bản ghi được cập nhật là giá trị `revokedSessions`.

## 8.4. Insert Security Audit

Event:

```text
event_type = PASSWORD_CHANGED
result = SUCCESS
user_id = <current-user-id>
actor_user_id = <current-user-id>
created_at = CURRENT_TIMESTAMP
```

Không lưu:

- Current Password.
- New Password.
- Password Hash.
- Access Token.
- Refresh Token.
- Cookie Value.

## 8.5. Transaction Failure

| Failure | Expected |
|---|---|
| Update Password thất bại | Rollback |
| Revoke Session thất bại | Rollback |
| Insert Audit thất bại | Rollback |
| Commit thất bại | Không trả Success |
| Transaction thành công | Trả 200 OK |

Không được trả Response thành công trước khi Transaction Commit hoàn tất.

---

# 9. Concurrency & Consistency

## 9.1. Concurrent Password Changes

Tình huống:

Hai Request đổi mật khẩu được gửi gần như đồng thời và cùng sử dụng một Current Password.

Để tránh hai Request cùng xác thực trên dữ liệu cũ rồi ghi đè lẫn nhau:

- Sử dụng Transaction.
- Lock User Row bằng `SELECT ... FOR UPDATE`.
- Xác thực Current Password sau khi đã lấy Lock.
- Thực hiện Update Password trong cùng Transaction.

Kết quả mong muốn:

- Request đầu tiên thành công.
- Request tiếp theo phải kiểm tra lại Current Password với Password Hash mới.
- Request tiếp theo thất bại nếu Current Password không còn chính xác.

## 9.2. Refresh vs Change Password

Cần đảm bảo Refresh API không thể cấp Access Token mới từ Refresh Session đã bị thu hồi.

Refresh API phải:

- Kiểm tra Session còn ACTIVE.
- Sử dụng Row Lock hoặc Conditional Update phù hợp.
- Thực hiện Rotation một cách atomic.
- Không cấp Access Token nếu Session đã REVOKED.

Trong trường hợp Refresh và Change Password xảy ra đồng thời, việc xử lý phải được tuần tự hóa hoặc sử dụng conditional update để đảm bảo không có Refresh thành công sau khi Session đã bị thu hồi.

---

# 10. Security Rules

| Category | Rule |
|---|---|
| Authentication | Bắt buộc JWT hợp lệ |
| JWT Identity | Lấy User ID từ `sub` |
| User Status | Chỉ ACTIVE |
| Soft Delete | `deleted_at IS NULL` |
| Password Verification | BCrypt `matches()` |
| Password Encoding | BCrypt |
| Password Length | Min 8, max 72 bytes UTF-8 |
| Password Normalization | Không trim, không normalize |
| Password Equality | New phải khác Current |
| Rate Limiting | Theo User ID và IP |
| Failed Login Counter | Không tăng khi sai Current Password |
| Session Revocation | Thu hồi toàn bộ Refresh Sessions |
| Audit | Bắt buộc `PASSWORD_CHANGED` |
| Transaction | Update + Revoke + Audit cùng Transaction |
| Cookie | Xóa Refresh Token Cookie sau thành công |
| Access Token | Không cấp Token mới |
| Logging | Không log Password hoặc Token |
| Cache | Response `Cache-Control: no-store` |

---

# 11. Frontend Integration

Sau khi nhận `200 OK`:

1. Xóa Access Token đang lưu trong bộ nhớ.
2. Xóa thông tin Authentication State.
3. Không tiếp tục sử dụng Refresh Token Cookie cũ.
4. Chuyển User về màn hình Login.
5. Yêu cầu đăng nhập bằng mật khẩu mới.

Nếu nhận `401 INVALID_CURRENT_PASSWORD`:

- Hiển thị lỗi tại trường Current Password.
- Không xóa trạng thái đăng nhập.

Nếu nhận `403 ACCOUNT_NOT_ACTIVE`:

- Xóa Authentication State.
- Không cho phép tiếp tục sử dụng các chức năng được bảo vệ.

Nếu nhận `401 ACCESS_TOKEN_EXPIRED`:

- Xử lý theo Authentication Flow.
- Tuy nhiên, nếu Refresh Session đã bị thu hồi, Refresh sẽ thất bại và User phải đăng nhập lại.

Nếu nhận `429 TOO_MANY_REQUESTS`:

- Hiển thị thông báo giới hạn Request.
- Không tự động gửi lại liên tục.

---

# 12. Acceptance Criteria

| # | Scenario | Expected Result |
|---|---|---|
| 1 | Đổi mật khẩu hợp lệ | 200 OK |
| 2 | Sai Current Password | 401 `INVALID_CURRENT_PASSWORD` |
| 3 | New Password không trùng Confirm | 400 `PASSWORD_MISMATCH` |
| 4 | New Password giống Current | 400 `NEW_PASSWORD_SAME_AS_CURRENT` |
| 5 | Thiếu trường bắt buộc | 400 |
| 6 | New Password dưới 8 ký tự | 400 |
| 7 | New Password vượt 72 bytes UTF-8 | 400 |
| 8 | Không có Access Token | 401 |
| 9 | JWT hết hạn | 401 |
| 10 | User LOCKED | 403 |
| 11 | User DISABLED | 403 |
| 12 | User soft-deleted | 403 |
| 13 | User không tồn tại | 401 `INVALID_ACCESS_TOKEN` |
| 14 | Không có Refresh Session ACTIVE | 200, `revokedSessions = 0` |
| 15 | Có 3 Refresh Sessions ACTIVE | 200, `revokedSessions = 3` |
| 16 | Vượt Rate Limit | 429 |
| 17 | Audit thất bại | Rollback Transaction |
| 18 | Revoke Session thất bại | Rollback Transaction |
| 19 | Password Update thất bại | Không Revoke Session |
| 20 | Refresh Token cũ được sử dụng sau đổi mật khẩu | Refresh bị từ chối |
| 21 | Hai Request đổi mật khẩu đồng thời | Được tuần tự hóa |
| 22 | Đổi mật khẩu thành công | `PASSWORD_CHANGED` Audit được ghi |
| 23 | Application Log | Không chứa Password hoặc Token |
| 24 | Frontend nhận Success | Xóa Access Token và chuyển về Login |

---

# 13. Implementation Checklist

## Backend

- [ ] Implement `POST /api/v1/auth/change-password`.
- [ ] Configure JWT Authentication.
- [ ] Extract User ID từ JWT `sub`.
- [ ] Implement Rate Limiting.
- [ ] Implement Request Validation.
- [ ] Load User và kiểm tra trạng thái.
- [ ] Implement BCrypt Password Verification.
- [ ] Implement BCrypt Password Encoding.
- [ ] Update Password Hash.
- [ ] Update `password_changed_at`.
- [ ] Reset `failed_login_attempts`.
- [ ] Revoke toàn bộ Refresh Sessions.
- [ ] Insert `PASSWORD_CHANGED` Audit.
- [ ] Implement Transaction.
- [ ] Implement Concurrency Control.
- [ ] Clear Refresh Token Cookie.
- [ ] Return Response DTO.
- [ ] Implement Error Handling.

## Testing

- [ ] Test Request Validation.
- [ ] Test Current Password.
- [ ] Test New Password Policy.
- [ ] Test BCrypt Encoding.
- [ ] Test User Status.
- [ ] Test Refresh Session Revocation.
- [ ] Test Transaction Rollback.
- [ ] Test Concurrent Password Changes.
- [ ] Test Refresh vs Change Password.
- [ ] Test Rate Limiting.
- [ ] Test Audit Event.
- [ ] Test Sensitive Data Exclusion.

## Frontend

- [ ] Build Change Password Form.
- [ ] Implement API Client.
- [ ] Validate New Password và Confirm.
- [ ] Hiển thị lỗi Current Password.
- [ ] Xử lý Rate Limit.
- [ ] Xóa Authentication State sau Success.
- [ ] Redirect về Login.

---

# 14. Final Design Summary

| Component | Status |
|---|---|
| Business Rules | Approved |
| Request Contract | Approved |
| Response Contract | Approved |
| Error Response Contract | Approved |
| Brute-force Protection | Approved |
| Processing Flow | Approved |
| Database Transaction Design | Approved |
| Security Rules | Approved |
| Concurrency Design | Approved |
| Acceptance Criteria | Approved |

## Final Decision

`POST /api/v1/auth/change-password` cho phép User ACTIVE đang đăng nhập thay đổi mật khẩu của chính mình sau khi xác thực Current Password.

Sau khi thành công, hệ thống cập nhật Password Hash, cập nhật thời gian đổi mật khẩu, reset bộ đếm đăng nhập sai, thu hồi toàn bộ Refresh Sessions và ghi Security Audit Event trong cùng một Database Transaction.

Frontend xóa Access Token hiện tại và yêu cầu User đăng nhập lại bằng mật khẩu mới.

**End of Specification – v1.0**