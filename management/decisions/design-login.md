

# ShopSphere – Login API Design

**Document:** Login API Design  
**Version:** 1.0  
**Module:** Identity & Access  
**API:** `POST /api/v1/auth/login`  
**Status:** Design Baseline

---

## 1. Overview

### 1.1. Mục tiêu

Thiết kế API đăng nhập cho ShopSphere, bảo đảm:

- Hỗ trợ đăng nhập bằng Username hoặc Email.
- Xác thực mật khẩu bằng BCrypt.
- Cấp JWT Access Token.
- Cấp Refresh Token qua HttpOnly Cookie.
- Quản lý Role trong JWT Claims.
- Bảo vệ tài khoản trước các cuộc tấn công Brute Force.
- Ghi nhận lịch sử đăng nhập và sự kiện bảo mật.
- Chuẩn hóa Error Response.

### 1.2. API Definition

| Thuộc tính | Giá trị |
|---|---|
| Method | POST |
| Endpoint | `/api/v1/auth/login` |
| Authentication | Public |
| Content-Type | `application/json` |
| Success Status | `200 OK` |

---

## 2. Login Request Contract

### 2.1. Request Body

```json
{
  "identifier": "customer01",
  "password": "StrongPass123"
}
```

### 2.2. Field Specification

| Field | Type | Required | Constraint |
|---|---|---|---|
| identifier | String | Yes | 1–255 ký tự |
| password | String | Yes | Tối thiểu 8 ký tự, tối đa 72 byte UTF-8 |

### 2.3. Identifier Rules

- Hỗ trợ Username hoặc Email trong cùng một trường `identifier`.
- Không phân biệt chữ hoa/chữ thường.
- Trim khoảng trắng ở đầu và cuối.
- Không chấp nhận identifier rỗng hoặc chỉ chứa khoảng trắng.
- Không bắt buộc định dạng email vì identifier cũng có thể là username.
- Giới hạn tối đa 255 ký tự.

### 2.4. Password Rules

- Bắt buộc.
- Tối thiểu 8 ký tự.
- Tối đa 72 byte UTF-8.
- Không trim.
- Không chuyển chữ hoa/thường.
- Không normalize password.
- Không âm thầm cắt password vượt quá giới hạn BCrypt.

Nếu password vượt 72 byte UTF-8, trả về `400 INVALID_PASSWORD_FORMAT`.

### 2.5. Client không được gửi

| Field | Lý do |
|---|---|
| userId | Backend tự xác định User |
| role | Lấy từ Database |
| permissions | Lấy từ hệ thống phân quyền |
| status | Backend tự kiểm tra |
| accessToken | Backend cấp sau xác thực |
| refreshToken | Backend cấp sau xác thực |

Không tin tưởng Role, Permission hoặc trạng thái tài khoản do Client truyền lên.

---

## 3. Identifier Lookup

Backend tìm User theo Username hoặc Email, không phân biệt chữ hoa/chữ thường.

```sql
SELECT *
FROM identity.users
WHERE (
    LOWER(username) = LOWER(:identifier)
    OR LOWER(email) = LOWER(:identifier)
)
AND deleted_at IS NULL;
```

Username và Email đã được thiết kế với unique expression index:

```sql
CREATE UNIQUE INDEX uq_users_username_lower
    ON identity.users (LOWER(username));

CREATE UNIQUE INDEX uq_users_email_lower
    ON identity.users (LOWER(email));
```

Do đó, mỗi identifier hợp lệ chỉ có thể xác định một User.

---

## 4. Login Response Contract

### 4.1. HTTP Status

`200 OK`

### 4.2. JSON Response

```json
{
  "success": true,
  "data": {
    "accessToken": "<jwt-access-token>",
    "tokenType": "Bearer",
    "expiresIn": 900,
    "user": {
      "id": "550e8400-e29b-41d4-a716-446655440000",
      "username": "customer01",
      "email": "customer01@example.com",
      "status": "ACTIVE",
      "roles": [
        "CUSTOMER"
      ]
    }
  },
  "timestamp": "2026-12-24T01:30:00Z"
}
```

### 4.3. Response Fields

| Field | Type | Description |
|---|---|---|
| success | Boolean | Kết quả xử lý |
| accessToken | String | JWT Access Token |
| tokenType | String | Bearer |
| expiresIn | Number | Thời gian hiệu lực tính bằng giây |
| user.id | UUID | User ID |
| user.username | String | Username |
| user.email | String | Email |
| user.status | String | Trạng thái tài khoản |
| user.roles | Array | Danh sách Role |
| timestamp | ISO-8601 | Thời điểm trả response UTC |

### 4.4. Không trả về

- password.
- password_hash.
- failed_login_attempts.
- locked_until.
- deleted_at.
- Thông tin audit nội bộ.
- Refresh Token trong JSON.
- Thông tin bảo mật không cần thiết.

---

## 5. JWT Access Token Design

### 5.1. Configuration

| Property | Value |
|---|---|
| Token Type | JWT |
| Expiration | 15 phút |
| Token Transport | Authorization Header |
| Token Scheme | Bearer |
| Role Claims | Enabled |

Thời hạn Access Token phải được cấu hình, không hardcode trong business logic.

### 5.2. JWT Payload Example

```json
{
  "sub": "550e8400-e29b-41d4-a716-446655440000",
  "iss": "shopsphere",
  "aud": "shopsphere-api",
  "iat": 1798075800,
  "exp": 1798076700,
  "jti": "unique-token-id",
  "roles": [
    "CUSTOMER"
  ]
}
```

### 5.3. JWT Claims

| Claim | Description |
|---|---|
| sub | User ID |
| iss | Token Issuer |
| aud | Token Audience |
| iat | Issued At |
| exp | Expiration Time |
| jti | JWT ID |
| roles | Danh sách Role |

### 5.4. Security Rules

- Không đưa password hoặc thông tin nhạy cảm vào JWT.
- JWT phải được ký bằng signing key được quản lý phía Backend.
- Backend phải kiểm tra chữ ký, issuer, audience và expiration.
- Role Claims được sử dụng để hỗ trợ authorization.
- Không coi JWT Payload là nguồn dữ liệu đáng tin cậy nếu chưa xác minh chữ ký.
- Khi Role thay đổi, Access Token cũ có thể tiếp tục chứa Role cũ cho đến khi hết hạn.

MVP chấp nhận thời gian tồn tại tối đa 15 phút của Role Claims cũ. Cơ chế thu hồi hoặc vô hiệu hóa token sẽ được xem xét trong giai đoạn nâng cao.

---

## 6. Refresh Token Strategy

### 6.1. Design Decision

Refresh Token được truyền qua HttpOnly Cookie, không nằm trong JSON Response.

| Property | Value |
|---|---|
| Token Type | Opaque Random Token |
| Expiration | 7 ngày (đề xuất ban đầu) |
| Transport | HttpOnly Cookie |
| Database Storage | Chỉ lưu Hash |
| Rotation | Enabled |
| Reuse Detection | Enabled |
| Logout | Revoke Refresh Token |

### 6.2. Set-Cookie Example

```http
HTTP/1.1 200 OK
Content-Type: application/json
Set-Cookie: refresh_token=<opaque-token>; HttpOnly; Path=/api/v1/auth; SameSite=Lax; Max-Age=604800
```

### 6.3. Cookie Security

- `HttpOnly=true`.
- `Secure=true` khi sử dụng HTTPS.
- `SameSite=Lax` theo cấu hình khởi đầu.
- `Path=/api/v1/auth`.
- Không lưu Refresh Token trong localStorage hoặc sessionStorage.
- Không cho phép JavaScript đọc Refresh Token.

Môi trường local HTTP cần cấu hình riêng. Không được giữ cấu hình cookie không an toàn khi triển khai HTTPS.

Nếu Frontend và Backend khác origin:

- Cấu hình CORS cho phép credentials.
- Client gửi request với `credentials: include`.
- Không sử dụng wildcard origin khi bật credentials.
- Có cơ chế CSRF phù hợp cho các endpoint sử dụng Cookie.

Nếu triển khai cross-site Cookie, cần xem xét `SameSite=None; Secure` và CSRF protection.

### 6.4. Refresh Token Lifecycle

1. Login thành công: cấp Access Token và Refresh Token.
2. Access Token hết hạn: Client gọi Refresh API.
3. Backend xác minh Refresh Token.
4. Backend kiểm tra hash, expiration, trạng thái và reuse.
5. Thu hồi Refresh Token cũ.
6. Cấp Access Token mới và Refresh Token mới.
7. Cập nhật Cookie.

Refresh Token phải được lưu dưới dạng hash trong Database, không lưu plaintext.

Bảng quản lý Refresh Token/Session sẽ được thiết kế riêng trong Database Design.

---

## 7. Login Error Response Contract

### 7.1. Error Response Format

```json
{
  "success": false,
  "error": {
    "code": "INVALID_CREDENTIALS",
    "message": "Invalid username/email or password."
  },
  "timestamp": "2026-12-24T02:00:00Z"
}
```

### 7.2. Error Fields

| Field | Type | Description |
|---|---|---|
| success | Boolean | Luôn false |
| error.code | String | Error Code |
| error.message | String | Thông báo lỗi |
| timestamp | ISO-8601 | Thời điểm xảy ra lỗi UTC |

Không trả stack trace, SQL error hoặc exception nội bộ cho Client.

### 7.3. Error Code Catalog

| HTTP Status | Error Code | Description |
|---|---|---|
| 400 | VALIDATION_ERROR | Thiếu field hoặc vi phạm validation |
| 400 | INVALID_IDENTIFIER | Identifier rỗng hoặc chỉ có khoảng trắng |
| 400 | INVALID_PASSWORD_FORMAT | Password không đáp ứng constraint |
| 400 | INVALID_REQUEST | JSON sai định dạng hoặc request không hợp lệ |
| 401 | INVALID_CREDENTIALS | Không tìm thấy User hoặc password sai |
| 423 | ACCOUNT_TEMPORARILY_LOCKED | Tài khoản đang bị khóa |
| 429 | TOO_MANY_REQUESTS | Vượt giới hạn request |
| 500 | INTERNAL_SERVER_ERROR | Lỗi xử lý nội bộ |
| 503 | SERVICE_UNAVAILABLE | Dependency tạm thời không khả dụng |

### 7.4. Authentication Error Rules

Các trường hợp trả `401 INVALID_CREDENTIALS`:

- Username không tồn tại.
- Email không tồn tại.
- Password không đúng.
- User đã soft-delete.
- User có trạng thái DISABLED.

Không trả lỗi riêng cho từng trường hợp trên để tránh User Enumeration.

Trường hợp tài khoản LOCKED:

- Nếu password sai: trả `401 INVALID_CREDENTIALS`.
- Nếu password đúng và vẫn đang trong thời gian khóa: trả `423 ACCOUNT_TEMPORARILY_LOCKED`.

Như vậy, trạng thái LOCKED chỉ được tiết lộ sau khi xác minh đúng password.

### 7.5. Account Locked Response

```json
{
  "success": false,
  "error": {
    "code": "ACCOUNT_TEMPORARILY_LOCKED",
    "message": "Your account is temporarily locked. Please try again later."
  },
  "timestamp": "2026-12-24T02:00:00Z"
}
```

Không trả `lockedUntil` trong Response.

### 7.6. Rate Limit Response

```json
{
  "success": false,
  "error": {
    "code": "TOO_MANY_REQUESTS",
    "message": "Too many login attempts. Please try again later."
  },
  "timestamp": "2026-12-24T02:00:00Z"
}
```

Có thể bổ sung:

```http
Retry-After: 60
```

---

## 8. Account Lockout Policy

### 8.1. Confirmed Policy

| Property | Value |
|---|---|
| Maximum Failed Attempts | 5 |
| Lock Duration | 15 phút |
| Unlock Strategy | Automatic |
| Counter Reset | Khi tự động mở khóa |
| Admin Intervention | Không cần |

### 8.2. Failed Login Sequence

| Attempt | failed_login_attempts | Result |
|---|---:|---|
| 1 | 1 | 401 |
| 2 | 2 | 401 |
| 3 | 3 | 401 |
| 4 | 4 | 401 |
| 5 | 5 | 401 + chuyển LOCKED |

Khi đạt lần sai thứ 5:

```text
status = LOCKED
failed_login_attempts = 5
locked_until = current_timestamp + 15 minutes
```

Ghi nhận:

- LOGIN_FAILED
- ACCOUNT_LOCKED

### 8.3. Automatic Unlock

Khi `locked_until <= current_timestamp`:

```text
status = ACTIVE
failed_login_attempts = 0
locked_until = NULL
```

Sau khi mở khóa, tiếp tục xác thực password của request hiện tại.

Nếu password sai, bộ đếm bắt đầu lại từ 1.

Không phụ thuộc vào Scheduled Job để mở khóa. Backend có thể thực hiện lazy unlock khi nhận Login Request.

### 8.4. Account State Handling

| User Status | Condition | Result |
|---|---|---|
| ACTIVE | Password đúng | Login thành công |
| ACTIVE | Password sai, chưa đủ 5 lần | 401 |
| ACTIVE | Password sai, đạt lần 5 | 401 và chuyển LOCKED |
| LOCKED | Chưa hết 15 phút, password đúng | 423 |
| LOCKED | Chưa hết 15 phút, password sai | 401 |
| LOCKED | Đã hết 15 phút | Tự động mở khóa, reset bộ đếm và tiếp tục xác thực |
| DISABLED | Bất kỳ password nào | 401 |
| Soft-deleted | Bất kỳ password nào | 401 |

Tài khoản DISABLED không tự động chuyển lại ACTIVE.

---

## 9. Security Audit Events

### 9.1. Event Catalog

| Event | Description |
|---|---|
| LOGIN_SUCCESS | Đăng nhập thành công |
| LOGIN_FAILED | Xác thực đăng nhập thất bại |
| ACCOUNT_LOCKED | Tài khoản bị khóa |
| ACCOUNT_UNLOCKED | Tài khoản được mở khóa tự động |

### 9.2. Audit Data

Sử dụng bảng:

`identity.user_security_events`

Các trường liên quan:

- `id`
- `user_id`
- `actor_user_id`
- `event_type`
- `result`
- `ip_address`
- `user_agent`
- `description`
- `metadata`
- `created_at`

### 9.3. Audit Rules

- Một lần sai password ghi một `LOGIN_FAILED`.
- Lần sai thứ 5 ghi thêm `ACCOUNT_LOCKED`.
- Một lần tự động mở khóa chỉ ghi một `ACCOUNT_UNLOCKED`.
- Đăng nhập thành công ghi `LOGIN_SUCCESS`.
- Không ghi password, Access Token hoặc Refresh Token.
- Nếu identifier không tồn tại, không có `user_id` để liên kết. Có thể ghi nhận bằng Security Application Log riêng với identifier đã được bảo vệ.

Security audit phải được ghi nhận nhất quán với thay đổi trạng thái tài khoản.

---

## 10. Rate Limiting Policy

Account Lockout và Rate Limiting là hai cơ chế độc lập.

| Mechanism | Purpose |
|---|---|
| Account Lockout | Bảo vệ từng tài khoản khỏi thử password liên tục |
| Rate Limiting | Bảo vệ hệ thống khỏi quá nhiều request |

Rate Limiting nên xem xét:

- IP-based limit.
- Identifier-based limit.
- Global endpoint limit.

Không chỉ sử dụng Account Lockout vì kẻ tấn công có thể cố tình khóa tài khoản của người khác.

Ở giai đoạn MVP có thể triển khai cơ chế đơn giản. Redis sẽ được xem xét khi mở rộng hệ thống.

---

## 11. Implementation Security Requirements

### 11.1. Atomic Failed Counter

Không thực hiện quy trình đọc bộ đếm rồi ghi đè một cách thiếu kiểm soát.

Cần sử dụng:

- Atomic SQL update.
- Optimistic locking.
- Hoặc Pessimistic locking phù hợp.

Mục tiêu là tránh mất lượt đăng nhập sai khi có nhiều request đồng thời.

### 11.2. Timing Attack Mitigation

Khi không tìm thấy User, nên thực hiện một thao tác BCrypt dummy verification có kiểm soát nhằm giảm chênh lệch thời gian phản hồi giữa:

- User tồn tại nhưng sai password.
- User không tồn tại.

### 11.3. Token Issuance

Chỉ cấp Token khi:

- User tồn tại.
- User chưa soft-delete.
- User có trạng thái ACTIVE.
- Password đúng.
- Không còn trạng thái LOCKED hợp lệ.

Mọi lỗi đăng nhập đều không được:

- Cấp Access Token.
- Cấp Refresh Token.
- Tạo Refresh Session.

### 11.4. Trusted Proxy

Chỉ tin tưởng `X-Forwarded-For` khi request đến từ Proxy đã được cấu hình tin cậy.

Không sử dụng trực tiếp header này từ mọi Client để xác định IP.

---

## 12. Database Impact

### 12.1. Existing Users Fields

Các trường cần có trong `identity.users`:

| Field | Purpose |
|---|---|
| failed_login_attempts | Số lần đăng nhập sai liên tiếp |
| locked_until | Thời điểm hết khóa |
| status | Trạng thái tài khoản |
| last_login_at | Thời điểm đăng nhập thành công |
| updated_at | Thời điểm cập nhật |

Không cần tạo thêm bảng riêng chỉ để lưu số lần đăng nhập sai trong MVP.

### 12.2. Security Events

Bảng `identity.user_security_events` được sử dụng để lưu lịch sử xác thực.

Không cần tạo bảng `login_attempts` riêng trong MVP.

### 12.3. Future Refresh Token Table

Cần thiết kế bảng quản lý Refresh Token/Session trong một bước Database Design riêng.

Yêu cầu:

- Lưu hash Refresh Token.
- Quản lý thời gian hết hạn.
- Quản lý trạng thái thu hồi.
- Hỗ trợ Token Rotation.
- Hỗ trợ Reuse Detection.
- Có thể mở rộng quản lý nhiều thiết bị.

---

## 13. Test Scenarios

### 13.1. Request Validation

| # | Test Case | Expected |
|---|---|---|
| 1 | Thiếu identifier | 400 |
| 2 | Thiếu password | 400 |
| 3 | Identifier rỗng | 400 |
| 4 | Identifier vượt 255 ký tự | 400 |
| 5 | Password dưới 8 ký tự | 400 |
| 6 | Password vượt 72 byte UTF-8 | 400 |
| 7 | JSON không hợp lệ | 400 |

### 13.2. Authentication

| # | Test Case | Expected |
|---|---|---|
| 1 | Login bằng username | 200 |
| 2 | Login bằng email | 200 |
| 3 | Username khác casing | 200 nếu đúng password |
| 4 | Email khác casing | 200 nếu đúng password |
| 5 | Sai password | 401 |
| 6 | User không tồn tại | 401 |
| 7 | User soft-deleted | 401 |
| 8 | User DISABLED | 401 |

### 13.3. Account Lockout

| # | Test Case | Expected |
|---|---|---|
| 1 | Sai password lần 1–4 | 401 |
| 2 | Sai password lần 5 | 401 + LOCKED |
| 3 | Login đúng khi chưa hết 15 phút | 423 |
| 4 | Login sai khi chưa hết 15 phút | 401 |
| 5 | Login sau khi hết 15 phút | Tự động unlock |
| 6 | Unlock | Counter reset về 0 |
| 7 | Sai password sau unlock | Counter bắt đầu từ 1 |
| 8 | User DISABLED | Không tự động unlock |

### 13.4. Token

| # | Test Case | Expected |
|---|---|---|
| 1 | Login thành công | Có Access Token |
| 2 | Login thành công | Có HttpOnly Refresh Cookie |
| 3 | Access Token expiration | 15 phút |
| 4 | Role Claims | Đúng Role từ Database |
| 5 | Login thất bại | Không có Token |
| 6 | Refresh Token | Không nằm trong JSON |
| 7 | Cookie | Có HttpOnly |

### 13.5. Audit and Concurrency

| # | Test Case | Expected |
|---|---|---|
| 1 | Login thành công | LOGIN_SUCCESS |
| 2 | Sai password | LOGIN_FAILED |
| 3 | Sai lần thứ 5 | LOGIN_FAILED + ACCOUNT_LOCKED |
| 4 | Tự động mở khóa | ACCOUNT_UNLOCKED |
| 5 | Nhiều request sai đồng thời | Counter không bị mất cập nhật |
| 6 | Nhiều request khi hết khóa | Chỉ thực hiện unlock logic nhất quán |

---

## 14. Acceptance Criteria

Login API được xem là hoàn thành khi đáp ứng:

- [ ] Đăng nhập bằng Username hoặc Email qua `identifier`.
- [ ] Username và Email không phân biệt chữ hoa/chữ thường.
- [ ] Password được xác thực bằng BCrypt.
- [ ] Password không trim hoặc normalize.
- [ ] Password tối đa 72 byte UTF-8.
- [ ] Access Token là JWT, hết hạn sau 15 phút.
- [ ] Refresh Token truyền qua HttpOnly Cookie.
- [ ] Role được đưa vào JWT Claims.
- [ ] Không trả Refresh Token trong JSON.
- [ ] Không tiết lộ User Enumeration.
- [ ] Sai 5 lần liên tiếp sẽ khóa tài khoản.
- [ ] Khóa tài khoản trong 15 phút.
- [ ] Tự động mở khóa và reset bộ đếm.
- [ ] Có Security Audit Events.
- [ ] Có Rate Limiting độc lập.
- [ ] Không cấp Token khi đăng nhập thất bại.
- [ ] Xử lý counter an toàn khi có request đồng thời.

---

## 15. Design Decisions Summary

| # | Decision | Confirmed Value |
|---|---|---|
| 1 | Login Identifier | Username hoặc Email |
| 2 | Request Field | `identifier` |
| 3 | Identifier Max Length | 255 ký tự |
| 4 | Password Minimum | 8 ký tự |
| 5 | Password Maximum | 72 byte UTF-8 |
| 6 | Password Hash | BCrypt |
| 7 | Access Token | JWT |
| 8 | Access Token Expiration | 15 phút |
| 9 | Refresh Token | HttpOnly Cookie |
| 10 | Refresh Token Expiration | 7 ngày – đề xuất ban đầu |
| 11 | Refresh Token Rotation | Enabled |
| 12 | Role Claims | Included in JWT |
| 13 | Failed Login Threshold | 5 lần |
| 14 | Account Lock Duration | 15 phút |
| 15 | Account Unlock | Automatic |
| 16 | Counter Reset | Khi tự động mở khóa |
| 17 | Error Format | Standard JSON |
| 18 | Security Audit | `user_security_events` |

---

## 16. Next Steps

Sau khi hoàn thiện Login API Contract, các bước tiếp theo:

1. **IDENTITY-02.4 – Authentication Flow & Business Rules**
   - Xác định thứ tự xử lý Login.
   - Transaction Boundary.
   - Concurrency Control.
   - Token Issuance.
   - Multi-device Login.

2. **IDENTITY-03 – Database Design & Flyway**
   - Hoàn thiện Identity Schema.
   - Thiết kế Refresh Token/Session Table.
   - Thiết kế Index và Constraint.
   - Viết Flyway Migration.

3. **IDENTITY-04 – Authentication Implementation**
   - Spring Security.
   - BCrypt.
   - JWT.
   - Refresh Token.
   - Login API.
   - Integration Tests.

**Nguyên tắc:** Hoàn thiện thiết kế và review trước khi triển khai code. Toàn bộ tính năng được phát triển và kiểm thử local trước khi quyết định triển khai lên môi trường thật.

---

**End of Document – ShopSphere Login API Design v1.0**
