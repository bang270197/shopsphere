# ShopSphere – Logout API Design

**Version:** 1.0  
**Module:** Identity & Access  
**Feature:** Logout All Devices  
**HTTP Method:** POST  
**Endpoint:** `/api/v1/auth/logout`  
**Status:** Design Baseline

---

## 1. Overview

### 1.1. Mục tiêu

Chức năng Logout cho phép người dùng đăng xuất khỏi toàn bộ thiết bị và trình duyệt đang đăng nhập vào ShopSphere.

Khi thực hiện Logout thành công, hệ thống phải:

- Thu hồi tất cả Refresh Token/session đang hoạt động của User.
- Ngăn không cho các Refresh Token đã bị thu hồi tiếp tục sử dụng.
- Xóa Refresh Token Cookie trên trình duyệt đang thực hiện Logout.
- Ghi nhận sự kiện Logout vào Security Audit Log.
- Không phụ thuộc vào việc Client có gửi Refresh Token Cookie hay không.

### 1.2. Phạm vi

ShopSphere lựa chọn chính sách **Logout All Devices**.

Ví dụ:

Một User đang đăng nhập trên ba thiết bị:

| Device | Session | Status |
|---|---|---|
| Windows Chrome | Session A | ACTIVE |
| iPhone Safari | Session B | ACTIVE |
| Mac Chrome | Session C | ACTIVE |

Khi User thực hiện Logout trên Windows Chrome:

- Session A chuyển thành REVOKED.
- Session B chuyển thành REVOKED.
- Session C chuyển thành REVOKED.
- Refresh Token thuộc cả ba session không thể sử dụng để refresh.
- Access Token đã phát hành trước đó vẫn có thể hợp lệ cho đến khi hết hạn.

### 1.3. Out of Scope

Không thuộc phạm vi API này:

- Logout một thiết bị cụ thể.
- Quản lý danh sách thiết bị đăng nhập.
- Thu hồi Access Token ngay lập tức.
- Quản lý hoặc xóa tài khoản User.
- Đăng xuất khỏi các hệ thống bên thứ ba.

---

## 2. API Specification

### 2.1. Endpoint

| Property | Value |
|---|---|
| Method | `POST` |
| URL | `/api/v1/auth/logout` |
| Authentication | Bearer Access Token |
| Content-Type | Không yêu cầu Request Body |
| Request Body | None |
| Success Status | `200 OK` |
| Scope | All Devices |

### 2.2. Request Headers

```http
POST /api/v1/auth/logout HTTP/1.1
Host: localhost:8080
Authorization: Bearer <access-token>
Cookie: refresh_token=<opaque-token>
```

`refresh_token` Cookie là optional. Request vẫn hợp lệ nếu Client không gửi Cookie.

### 2.3. Request Body

Không có Request Body.

Không cần truyền:

- `userId`: Backend lấy từ JWT claim `sub`.
- `refreshToken`: Nếu có, được gửi qua HttpOnly Cookie.
- `deviceId`: Không cần thiết vì Logout áp dụng cho tất cả thiết bị.
- `scope`: Phạm vi đã được cố định là ALL_DEVICES.

### 2.4. Request Contract

| Field | Required | Source | Description |
|---|---|---|---|
| Authorization | Yes | HTTP Header | Bearer Access Token |
| refresh_token | No | HttpOnly Cookie | Refresh Token hiện tại |

### 2.5. User Identity Resolution

Backend lấy User ID từ JWT claim:

```json
{
  "sub": "550e8400-e29b-41d4-a716-446655440000"
}
```

Không nhận `userId` từ Request Body hoặc Query Parameter.

Mục đích: Ngăn Client tự ý truyền User ID của tài khoản khác để thực hiện Logout.

---

## 3. Response Contract

### 3.1. Success Response

**HTTP Status:** `200 OK`

```http
HTTP/1.1 200 OK
Content-Type: application/json
Set-Cookie: refresh_token=; HttpOnly; Path=/api/v1/auth; SameSite=Lax; Max-Age=0
Cache-Control: no-store
```

Response Body:

```json
{
  "success": true,
  "data": {
    "message": "Logged out successfully.",
    "revokedSessions": 3
  },
  "timestamp": "2026-12-25T02:00:00Z"
}
```

### 3.2. Response Fields

| Field | Type | Description |
|---|---|---|
| `success` | Boolean | Kết quả xử lý |
| `data.message` | String | Thông báo Logout |
| `data.revokedSessions` | Integer | Số session thực sự được thu hồi |
| `timestamp` | String | Thời điểm xử lý theo UTC |

### 3.3. revokedSessions Definition

`revokedSessions` là số session thực sự chuyển từ trạng thái ACTIVE sang REVOKED trong lần gọi API hiện tại.

Ví dụ:

| Scenario | revokedSessions |
|---|---:|
| Có 3 session ACTIVE | 3 |
| Có 1 session ACTIVE | 1 |
| Không có session ACTIVE | 0 |
| Tất cả session đã REVOKED | 0 |
| Gọi Logout lần thứ hai | 0 |

Không tính số Refresh Token đã từng được phát hành hoặc số session đã hết hạn.

### 3.4. Cookie Clearing

Backend phải gửi lệnh xóa Refresh Token Cookie trên trình duyệt đang thực hiện Logout.

```http
Set-Cookie: refresh_token=; HttpOnly; Path=/api/v1/auth; SameSite=Lax; Max-Age=0
```

Quy tắc:

- Phải đồng nhất Cookie name, Path và Domain (nếu có) với Cookie khi Login.
- Giữ `HttpOnly`.
- Thiết lập `Secure` phù hợp với môi trường.
- Thiết lập `SameSite` phù hợp với kiến trúc Frontend/Backend.
- Không trả Refresh Token trong Response Body.

Cookie clearing chỉ xóa Cookie ở Client. Nó không thay thế việc thu hồi Refresh Token ở Server.

---

## 4. Error Contract

### 4.1. Error Response Format

Sử dụng Unified Error Response Envelope thống nhất với các Authentication API khác.

```json
{
  "success": false,
  "error": {
    "code": "INVALID_ACCESS_TOKEN",
    "message": "Access token is invalid or expired."
  },
  "timestamp": "2026-12-25T02:30:00Z"
}
```

### 4.2. Error Codes

| HTTP Status | Error Code | Description |
|---|---|---|
| 400 | `INVALID_REQUEST` | Request không hợp lệ |
| 401 | `MISSING_ACCESS_TOKEN` | Không gửi Access Token |
| 401 | `INVALID_ACCESS_TOKEN` | JWT không hợp lệ |
| 401 | `ACCESS_TOKEN_EXPIRED` | Access Token đã hết hạn |
| 401 | `UNSUPPORTED_TOKEN_TYPE` | Token không phải Access Token |
| 403 | `FORBIDDEN` | Không đủ quyền nếu có chính sách Authorization bổ sung |
| 429 | `TOO_MANY_REQUESTS` | Request vượt quá Rate Limit |
| 500 | `INTERNAL_SERVER_ERROR` | Lỗi xử lý nội bộ |
| 503 | `SERVICE_UNAVAILABLE` | Dịch vụ phụ thuộc tạm thời không khả dụng |

### 4.3. Error Details

**401 – MISSING_ACCESS_TOKEN**

Client không gửi Authorization Header hoặc không có Bearer Token.

**401 – INVALID_ACCESS_TOKEN**

Có thể xảy ra khi:

- JWT sai chữ ký.
- JWT bị chỉnh sửa.
- Issuer không hợp lệ.
- Audience không hợp lệ.
- JWT không đúng định dạng.
- JWT thiếu claim bắt buộc.

**401 – ACCESS_TOKEN_EXPIRED**

Access Token đã hết hạn.

Client cần đăng nhập hoặc sử dụng Refresh API để lấy Access Token mới trước khi Logout.

**401 – UNSUPPORTED_TOKEN_TYPE**

Client gửi nhầm loại token, ví dụ Refresh Token vào Bearer Authorization Header.

### 4.4. Những trường hợp không được xem là lỗi

Các trường hợp sau vẫn trả về `200 OK`:

| Scenario | Expected Result |
|---|---|
| Không có Refresh Token Cookie | Logout thành công |
| Refresh Token Cookie hết hạn | Logout thành công |
| Refresh Token hiện tại đã bị revoke | Logout thành công |
| User không có session ACTIVE | Logout thành công |
| User đã Logout trước đó | Logout thành công |
| User có trạng thái DISABLED | Logout thành công nếu Access Token hợp lệ |
| User đã soft-delete | Logout thành công nếu Access Token hợp lệ |

Lý do: Backend sử dụng User ID lấy từ JWT để thu hồi toàn bộ session, không phụ thuộc vào Refresh Token Cookie.

### 4.5. Idempotency

Logout-all phải có tính idempotent.

Gọi API nhiều lần với Access Token hợp lệ vẫn trả về `200 OK`.

Ví dụ:

- Lần đầu: `revokedSessions = 3`.
- Lần thứ hai: `revokedSessions = 0`.
- Lần thứ ba: `revokedSessions = 0`.

---

## 5. Business Flow

### 5.1. End-to-End Flow

```mermaid
sequenceDiagram
    autonumber
    participant FE as Next.js
    participant SF as Spring Security Filter
    participant API as AuthController
    participant SVC as AuthService
    participant DB as PostgreSQL

    FE->>SF: POST /api/v1/auth/logout<br/>Bearer Access Token
    SF->>SF: Validate JWT
    SF->>API: Authenticated request + userId
    API->>SVC: logoutAll(userId)
    SVC->>DB: BEGIN TRANSACTION
    SVC->>DB: Revoke all ACTIVE sessions
    DB-->>SVC: revokedSessions count
    SVC->>DB: Insert LOGOUT audit event
    SVC->>DB: COMMIT
    SVC-->>API: revokedSessions
    API-->>FE: 200 OK + Clear Cookie
    FE->>FE: Clear local authentication state
```

### 5.2. Detailed Processing Steps

| Step | Component | Processing |
|---|---|---|
| 1 | Frontend | Gửi POST Logout |
| 2 | Security Filter | Kiểm tra Bearer Access Token |
| 3 | JWT Validator | Kiểm tra chữ ký và JWT Claims |
| 4 | Security Context | Lấy User ID từ claim `sub` |
| 5 | AuthController | Gọi AuthService |
| 6 | AuthService | Mở Database Transaction |
| 7 | RefreshSessionRepository | Thu hồi toàn bộ session ACTIVE |
| 8 | UserSecurityEventRepository | Ghi audit `LOGOUT` |
| 9 | Database | Commit Transaction |
| 10 | AuthController | Trả Response và xóa Cookie |
| 11 | Frontend | Xóa Access Token khỏi bộ nhớ ứng dụng và cập nhật trạng thái đăng nhập |

### 5.3. Business Rules

- Logout áp dụng cho tất cả thiết bị của User.
- Backend không sử dụng User ID do Client truyền lên.
- Refresh Token Cookie không bắt buộc.
- Không yêu cầu User phải có trạng thái ACTIVE.
- Không yêu cầu Role hoặc Permission đặc biệt.
- Không có session ACTIVE vẫn trả về thành công.
- Không được tạo session mới từ Refresh Token đã bị revoke.
- Chỉ trả thành công sau khi Database Transaction commit.

---

## 6. Database Design Rules

### 6.1. Refresh Session Model

Định hướng sử dụng bảng:

`identity.refresh_sessions`

Một record đại diện cho một phiên đăng nhập trên một thiết bị hoặc trình duyệt.

Ví dụ:

| Session ID | User ID | Device | Status |
|---|---|---|---|
| S001 | U001 | Windows Chrome | ACTIVE |
| S002 | U001 | iPhone Safari | ACTIVE |
| S003 | U001 | Mac Chrome | ACTIVE |
| S004 | U002 | Windows Edge | ACTIVE |

Refresh Token rotation được thực hiện bên trong cùng một session.

Không tạo một session mới mỗi lần Refresh Token được rotation.

Chỉ lưu hash của Refresh Token, không lưu token nguyên bản.

**Lưu ý:** Đây là định hướng kiến trúc. Schema chi tiết của `refresh_sessions` sẽ được thiết kế riêng khi triển khai Refresh Token API.

### 6.2. Session Revocation SQL

SQL minh họa:

```sql
UPDATE identity.refresh_sessions
SET
    status = 'REVOKED',
    revoked_at = CURRENT_TIMESTAMP,
    revocation_reason = 'LOGOUT_ALL',
    updated_at = CURRENT_TIMESTAMP
WHERE user_id = :userId
  AND status = 'ACTIVE'
  AND revoked_at IS NULL;
```

Số record được cập nhật chính là `revokedSessions`.

Các session đã REVOKED hoặc EXPIRED không bị cập nhật lại.

### 6.3. Audit Event

Sau khi thu hồi session, ghi nhận Security Audit Event:

```json
{
  "userId": "550e8400-e29b-41d4-a716-446655440000",
  "eventType": "LOGOUT",
  "result": "SUCCESS",
  "description": "User logged out from all devices",
  "metadata": {
    "scope": "ALL_DEVICES",
    "revokedSessions": 3
  }
}
```

Các trường dữ liệu:

| Field | Value |
|---|---|
| `user_id` | User ID từ JWT |
| `actor_user_id` | User ID từ JWT |
| `event_type` | LOGOUT |
| `result` | SUCCESS |
| `ip_address` | IP của Request nếu có |
| `user_agent` | User-Agent nếu có |
| `metadata.scope` | ALL_DEVICES |
| `metadata.revokedSessions` | Số session bị thu hồi |
| `created_at` | UTC timestamp |

Quy tắc:

- Không ghi Access Token vào Audit.
- Không ghi Refresh Token vào Audit.
- Không ghi Password hoặc thông tin xác thực nhạy cảm.
- Audit Log là append-only.
- Không cập nhật hoặc xóa Security Audit Event đã tạo.

---

## 7. Transaction Management

### 7.1. Transaction Boundary

Hai thao tác sau phải nằm trong cùng một Database Transaction:

1. Thu hồi tất cả Refresh Session ACTIVE.
2. Ghi Security Audit Event `LOGOUT`.

Ví dụ:

```java
@Transactional
public int logoutAll(UUID userId) {
    int revokedSessions =
        refreshSessionRepository.revokeAllActiveSessions(
            userId,
            "LOGOUT_ALL"
        );

    userSecurityEventRepository.save(
        UserSecurityEvent.logout(
            userId,
            revokedSessions
        )
    );

    return revokedSessions;
}
```

Đây là code minh họa cho Transaction Boundary, chưa phải implementation cuối cùng.

### 7.2. Transaction Rules

| Scenario | Expected Behavior |
|---|---|
| Revoke thành công, Audit thành công | Commit |
| Revoke thất bại | Rollback |
| Audit thất bại | Rollback |
| Commit thất bại | Không trả Success |
| Không có session ACTIVE | Commit Audit với revokedSessions = 0 |

Chỉ trả `200 OK` sau khi Transaction commit thành công.

### 7.3. Cookie Clearing khi xảy ra lỗi

Cookie clearing là thao tác phía HTTP Response, độc lập với Database Transaction.

- Khi thành công: luôn gửi lệnh xóa Cookie.
- Khi lỗi xử lý sau khi đã xác thực: có thể gửi lệnh xóa Cookie.
- Khi lỗi xác thực tại Security Filter: có thể cấu hình AuthenticationEntryPoint để xóa Cookie.

Không được hiểu việc xóa Cookie là bằng chứng rằng Refresh Token đã bị thu hồi ở Server.

Nếu Database Transaction rollback, Refresh Token vẫn có thể còn hiệu lực ở Server.

---

## 8. Security Rules

### 8.1. Authentication Rules

| Rule | Policy |
|---|---|
| Authentication | Required |
| JWT Signature | Must be valid |
| JWT Issuer (`iss`) | Must match configuration |
| JWT Audience (`aud`) | Must match configuration |
| JWT Expiration (`exp`) | Must not be expired |
| JWT Subject (`sub`) | Must contain valid User ID |
| Token Type | Access Token |
| Refresh Cookie | Optional |

### 8.2. Account Status Rules

Logout là thao tác thu hồi thông tin xác thực, không phải nghiệp vụ yêu cầu tài khoản đang ACTIVE.

Do đó:

| User Status | Logout |
|---|---|
| ACTIVE | Allowed |
| LOCKED | Allowed |
| DISABLED | Allowed |
| Soft-deleted | Allowed |

Điều kiện: Access Token vẫn hợp lệ theo chính sách JWT validation.

**Spring Security implementation requirement:**

Không để một kiểm tra `user.status = ACTIVE` ở tầng Authentication Filter chặn Logout.

Có thể phân chia:

- JWT Filter: Xác thực chữ ký và các JWT Claims.
- Authorization: Yêu cầu request đã authenticated.
- Account Status Policy: Áp dụng cho các API nghiệp vụ cần User ACTIVE.
- Logout: Không yêu cầu User ACTIVE.

Điều này không có nghĩa User DISABLED được tiếp tục sử dụng các API nghiệp vụ.

### 8.3. Authorization Rules

Không yêu cầu Role đặc biệt.

Không yêu cầu Permission như:

- `user:manage_roles`
- `role:manage`
- `permission:manage`

User chỉ được Logout các session thuộc chính tài khoản của mình.

### 8.4. Refresh Token Security

Sau Logout-all:

1. Tất cả session ACTIVE chuyển sang REVOKED.
2. Refresh Token thuộc các session bị revoke không được sử dụng tiếp.
3. Refresh API phải kiểm tra session vẫn ACTIVE trước khi rotation.
4. Không được tạo session mới từ Refresh Token đã bị revoke.
5. Khi phát hiện Refresh Token bị revoke được sử dụng lại, áp dụng chính sách Reuse Detection đã thiết kế cho Refresh Token.

### 8.5. Access Token Security

JWT Access Token hiện tại có thời hạn 15 phút và được xác thực theo cơ chế stateless.

Do đó, Logout-all không tự động vô hiệu hóa những Access Token đã phát hành.

Ví dụ:

- User đăng nhập trên thiết bị A, B, C.
- User Logout-all trên thiết bị A.
- Refresh Token của cả ba thiết bị bị revoke.
- Access Token của B và C vẫn có thể gọi API đến khi hết hạn.

Thời gian truy cập còn lại tối đa bằng thời gian sống còn lại của Access Token, không vượt quá 15 phút kể từ thời điểm phát hành.

Đây là trade-off được chấp nhận ở MVP.

Các giải pháp mở rộng:

- Redis JWT Denylist theo `jti`.
- User Token Version.
- Session Version.
- Kiểm tra trạng thái tài khoản hoặc session ở mỗi request.

Chưa triển khai các giải pháp này trong MVP.

### 8.6. CSRF, CORS và Cookie Security

Vì Logout yêu cầu Bearer Access Token trong Authorization Header, Cookie không được sử dụng làm căn cứ xác thực hoặc cấp quyền cho endpoint.

Chính sách:

- Không cho phép CORS wildcard khi sử dụng credentials.
- Chỉ cho phép Origin của Frontend đã cấu hình.
- Frontend sử dụng `credentials: include` để trình duyệt xử lý Cookie.
- Không dựa vào Cookie để xác thực Logout.
- Cookie phải có `HttpOnly`.
- Cookie phải có `Secure` phù hợp với môi trường.
- Cookie phải có `SameSite` phù hợp với kiến trúc Frontend/Backend.
- Có thể kiểm tra Origin cho các request từ trình duyệt như một lớp bảo vệ bổ sung.

CORS không thay thế CSRF Protection cho các endpoint khác sử dụng Cookie làm cơ chế xác thực.

### 8.7. Rate Limiting

Đề xuất áp dụng Rate Limiting theo:

- IP Address.
- User ID.

Mục đích:

- Hạn chế request bất thường.
- Giảm nguy cơ abuse endpoint.
- Bảo vệ tài nguyên Database.

Khi vượt giới hạn:

```http
HTTP/1.1 429 Too Many Requests
```

```json
{
  "success": false,
  "error": {
    "code": "TOO_MANY_REQUESTS",
    "message": "Too many requests. Please try again later."
  },
  "timestamp": "2026-12-25T02:30:00Z"
}
```

### 8.8. Logging Rules

Không ghi các thông tin sau vào Application Log:

- Authorization Header.
- Access Token.
- Refresh Token.
- Password.
- Cookie Value.

Có thể ghi:

- User ID.
- Request ID / Correlation ID.
- IP Address nếu có.
- User-Agent nếu có.
- Processing Time.
- revokedSessions.
- Result.
- Error Code.

Chỉ tin cậy `X-Forwarded-For` khi Request đến từ Reverse Proxy đã được cấu hình tin cậy.

---

## 9. Concurrency Handling

### 9.1. Logout và Refresh xảy ra đồng thời

Tình huống:

- Request A: Refresh Token trên thiết bị B.
- Request B: Logout-all trên thiết bị A.

Nếu không kiểm soát concurrency, Refresh có thể cập nhật hoặc rotation token trong khi Logout-all đang thu hồi session.

Quy tắc:

- Refresh phải kiểm tra session vẫn ACTIVE.
- Refresh phải sử dụng conditional update hoặc row-level locking.
- Logout-all phải thu hồi tất cả session ACTIVE trong Transaction.
- Sau khi Logout-all commit, Refresh Token thuộc các session bị thu hồi không được sử dụng thành công.

Có thể sử dụng PostgreSQL:

- `SELECT ... FOR UPDATE`.
- Conditional UPDATE.
- Transaction Isolation phù hợp.

Chi tiết cơ chế locking sẽ được thiết kế khi triển khai Refresh API.

### 9.2. Consistency Requirement

Hệ thống phải bảo đảm:

Sau khi Logout-all commit thành công, không có Refresh Token thuộc những session đã bị thu hồi nào được phép tiếp tục tạo Access Token mới.

Đây là invariant quan trọng của Identity Module.

---

## 10. Frontend Integration

### 10.1. Request

Frontend gửi:

```typescript
await fetch(
  `${API_BASE_URL}/api/v1/auth/logout`,
  {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`
    },
    credentials: "include"
  }
);
```

### 10.2. Success Handling

Khi nhận `200 OK`:

1. Xóa Access Token khỏi bộ nhớ ứng dụng.
2. Xóa thông tin User hiện tại khỏi Authentication State.
3. Cập nhật trạng thái đăng nhập.
4. Chuyển người dùng về trang Login.
5. Hiển thị thông báo Logout thành công.

Access Token nên được giữ trong bộ nhớ ứng dụng thay vì LocalStorage/SessionStorage theo chính sách bảo mật đã lựa chọn.

### 10.3. Error Handling

| HTTP Status | Frontend Behavior |
|---|---|
| 200 | Xóa Authentication State và chuyển về Login |
| 401 | Token không hợp lệ hoặc hết hạn; xóa Authentication State |
| 429 | Hiển thị thông báo thử lại sau |
| 500 | Thông báo lỗi; không được mặc định rằng Server đã revoke session |

Nếu Logout gặp lỗi Database, Frontend không được giả định rằng toàn bộ thiết bị đã đăng xuất.

---

## 11. Acceptance Criteria

Các tiêu chí nghiệm thu chức năng:

| ID | Test Case | Expected Result |
|---|---|---|
| LOGOUT-01 | User có 3 session ACTIVE | 200, revokedSessions = 3 |
| LOGOUT-02 | User có 1 session ACTIVE | 200, revokedSessions = 1 |
| LOGOUT-03 | User không có session ACTIVE | 200, revokedSessions = 0 |
| LOGOUT-04 | Gọi Logout lần thứ hai | 200, revokedSessions = 0 |
| LOGOUT-05 | Không gửi Refresh Cookie | Logout thành công |
| LOGOUT-06 | Access Token thiếu | 401 |
| LOGOUT-07 | Access Token hết hạn | 401 |
| LOGOUT-08 | JWT sai chữ ký | 401 |
| LOGOUT-09 | JWT sai Issuer | 401 |
| LOGOUT-10 | JWT sai Audience | 401 |
| LOGOUT-11 | User DISABLED, JWT hợp lệ | Logout thành công |
| LOGOUT-12 | User soft-delete, JWT hợp lệ | Logout thành công |
| LOGOUT-13 | Database lỗi khi revoke | Rollback, 500 |
| LOGOUT-14 | Audit insert thất bại | Rollback, 500 |
| LOGOUT-15 | Dùng Refresh Token cũ sau Logout | Refresh thất bại |
| LOGOUT-16 | Refresh và Logout đồng thời | Không thể Refresh thành công sau khi Logout commit |
| LOGOUT-17 | Response thành công | Có Set-Cookie xóa Refresh Token |
| LOGOUT-18 | Audit thành công | Có event LOGOUT |
| LOGOUT-19 | Kiểm tra Application Log | Không có Token hoặc Cookie Value |
| LOGOUT-20 | User không có Role đặc biệt | Vẫn Logout thành công |

---

## 12. Final Design Decisions

| No. | Design Item | Approved Decision |
|---:|---|---|
| 1 | Logout Scope | All Devices |
| 2 | HTTP Method | POST |
| 3 | Endpoint | `/api/v1/auth/logout` |
| 4 | Authentication | Access Token bắt buộc |
| 5 | Request Body | None |
| 6 | Refresh Token Cookie | Optional |
| 7 | User ID | JWT `sub` |
| 8 | User Status | Không yêu cầu ACTIVE |
| 9 | Soft-delete User | Vẫn được Logout |
| 10 | Success Status | 200 OK |
| 11 | Response Field | `message`, `revokedSessions` |
| 12 | Error Format | Unified Error Envelope |
| 13 | Session Revocation | Revoke tất cả session ACTIVE |
| 14 | Audit Event | LOGOUT |
| 15 | Transaction | Revoke + Audit cùng Transaction |
| 16 | Idempotency | Có |
| 17 | Cookie Clearing | Luôn xóa Cookie khi Logout thành công |
| 18 | Access Token Revocation | Không immediate revoke ở MVP |
| 19 | Access Token Remaining Lifetime | Tối đa 15 phút |
| 20 | Rate Limiting | Theo IP và User ID |

---

## 13. Implementation Checklist

Các công việc sẽ thực hiện khi chuyển sang giai đoạn code:

- [ ] Thiết kế schema `identity.refresh_sessions`.
- [ ] Thiết kế Refresh Token rotation và reuse detection.
- [ ] Implement `RefreshSessionRepository`.
- [ ] Implement phương thức revoke tất cả session ACTIVE.
- [ ] Implement `AuthService.logoutAll(userId)`.
- [ ] Implement ghi Audit Event `LOGOUT`.
- [ ] Implement `AuthController.logout()`.
- [ ] Cấu hình Spring Security cho Logout endpoint.
- [ ] Xử lý Cookie clearing.
- [ ] Cấu hình CORS và credentials.
- [ ] Implement Rate Limiting.
- [ ] Viết Unit Tests.
- [ ] Viết Integration Tests với PostgreSQL.
- [ ] Kiểm thử concurrency giữa Refresh và Logout.
- [ ] Kiểm thử toàn bộ Acceptance Criteria.

**Implementation principle:** Hoàn thiện API Contract và thiết kế trước, sau đó mới triển khai code. Không đưa Redis, Kafka hoặc Microservices vào Logout MVP chỉ để giải quyết vấn đề mà PostgreSQL và Spring Security hiện tại đã đáp ứng được.

---

**Document:** ShopSphere – Logout API Design  
**Version:** 1.0  
**Module:** Identity & Access  
**Status:** Design Baseline  
**Next Step:** Review Identity Authentication APIs và thiết kế Refresh Token API.