# SHOPSPHERE – UPDATE USER API DESIGN

**Version:** 2.0  
**API:** `PATCH /api/v1/users/{id}`  
**Module:** Identity & Access  
**Status:** Consolidated Design

---

## 1. Mục tiêu

API cho phép ADMIN cập nhật thông tin cơ bản và trạng thái tài khoản của User.

Các trường được phép cập nhật:

- `username`: Tên đăng nhập.
- `email`: Địa chỉ email.
- `status`: Trạng thái tài khoản.

API sử dụng PATCH để chỉ cập nhật những trường được gửi lên. Các trường không được gửi sẽ giữ nguyên giá trị hiện tại.

Không sử dụng API riêng cho chức năng khóa/mở khóa User.

## 2. Endpoint

```http
PATCH /api/v1/users/{id}
```

**Authentication:**
- Bearer Access Token bắt buộc.
- Chỉ ADMIN có quyền `user:update`.
- Không cho phép User tự cập nhật thông qua API quản trị này.

**Path Parameter:**

| Parameter | Type | Required | Description |
|---|---|---|---|
| id | UUID | Yes | ID của User cần cập nhật |

User mục tiêu phải tồn tại và chưa bị soft-delete.

## 3. Request Contract

### 3.1. Request Body

```json
{
  "username": "customer_new",
  "email": "new@example.com",
  "status": "LOCKED"
}
```

### 3.2. Field Specification

| Field | Type | Required | Description |
|---|---|---|---|
| username | String | No | Username mới |
| email | String | No | Email mới |
| status | String | No | Trạng thái tài khoản mới |

### 3.3. Username Rules

- Độ dài từ 4–50 ký tự.
- Loại bỏ khoảng trắng đầu và cuối.
- Không cho phép khoảng trắng bên trong.
- Chỉ chấp nhận chữ cái, chữ số, dấu gạch dưới `_` và dấu chấm `.`.
- Không phân biệt chữ hoa và chữ thường khi kiểm tra trùng lặp.
- Không được trùng với username của User khác.
- Username thuộc User đã soft-delete vẫn không được phép sử dụng lại.

Nếu username sau khi chuẩn hóa giống username hiện tại thì không thực hiện cập nhật.

### 3.4. Email Rules

- Bắt buộc đúng định dạng email.
- Độ dài tối đa 255 ký tự.
- Loại bỏ khoảng trắng đầu và cuối.
- Không phân biệt chữ hoa và chữ thường khi kiểm tra trùng lặp.
- Không được trùng với email của User khác.
- Email thuộc User đã soft-delete vẫn không được phép sử dụng lại.
- MVP không yêu cầu OTP xác minh email khi ADMIN cập nhật.

Nếu email sau khi chuẩn hóa giống email hiện tại thì không thực hiện cập nhật.

### 3.5. Status Rules

Các giá trị hợp lệ:

| Status | Description |
|---|---|
| ACTIVE | Tài khoản hoạt động |
| LOCKED | Tài khoản bị khóa |
| DISABLED | Tài khoản bị vô hiệu hóa |

Quy tắc:

- Chỉ chấp nhận chính xác các giá trị enum trên.
- Không phân biệt trạng thái bằng chữ thường hoặc các giá trị tự do.
- Không truyền `null`.
- Không truyền chuỗi rỗng.
- Nếu không truyền `status`, giữ nguyên trạng thái hiện tại.

### 3.6. PATCH Semantics

| Trường hợp | Xử lý |
|---|---|
| Không gửi field | Giữ nguyên giá trị |
| Gửi field có giá trị hợp lệ | Cập nhật field |
| Gửi field bằng null | Từ chối |
| Gửi body rỗng `{}` | Từ chối |
| Gửi body rỗng hoàn toàn | Từ chối |
| Gửi field không hỗ trợ | Từ chối |
| Gửi `userId` | Từ chối |
| Gửi `roles` hoặc `permissions` | Từ chối |
| Gửi `password` hoặc `passwordHash` | Từ chối |
| Gửi `failedLoginAttempts` | Từ chối |
| Gửi `lockedUntil` | Từ chối |
| Có ít nhất một field không hợp lệ | Từ chối toàn bộ request |

Không cho phép client cập nhật các trường nội bộ hoặc thông tin bảo mật.

## 4. Business Rules

### 4.1. Update Username

- Kiểm tra định dạng.
- Chuẩn hóa username.
- Kiểm tra trùng lặp.
- Nếu không thay đổi giá trị thì không cập nhật DB.
- Nếu thay đổi thì cập nhật `updated_at`.
- Ghi Audit Event `USERNAME_CHANGED`.

### 4.2. Update Email

- Kiểm tra định dạng.
- Chuẩn hóa email.
- Kiểm tra trùng lặp.
- Nếu không thay đổi giá trị thì không cập nhật DB.
- Nếu thay đổi thì cập nhật `updated_at`.
- Ghi Audit Event `EMAIL_CHANGED`.

### 4.3. Update Status

ADMIN có thể chuyển đổi giữa ba trạng thái `ACTIVE`, `LOCKED`, `DISABLED`, với các quy tắc sau:

| Current Status | New Status | Business Rule |
|---|---|---|
| ACTIVE | LOCKED | Khóa thủ công |
| ACTIVE | DISABLED | Vô hiệu hóa tài khoản |
| LOCKED | ACTIVE | Mở khóa tài khoản |
| DISABLED | ACTIVE | Kích hoạt lại tài khoản |
| LOCKED | DISABLED | Vô hiệu hóa tài khoản |
| DISABLED | LOCKED | Khóa thủ công |

#### Khi chuyển sang LOCKED

- Đây là thao tác khóa thủ công bởi ADMIN.
- `locked_until = NULL`.
- Không tự động mở khóa sau 15 phút.
- Phân biệt với cơ chế tự khóa do đăng nhập sai.
- Thu hồi toàn bộ Refresh Sessions đang ACTIVE.

#### Khi chuyển sang DISABLED

- User không được phép đăng nhập.
- Thu hồi toàn bộ Refresh Sessions đang ACTIVE.
- Tài khoản chỉ hoạt động trở lại khi ADMIN chuyển về ACTIVE.

#### Khi chuyển sang ACTIVE

- `failed_login_attempts = 0`.
- `locked_until = NULL`.
- User có thể đăng nhập lại nếu đáp ứng các điều kiện bảo mật khác.

#### Automatic Account Locking

Cơ chế tự động khóa tài khoản khi đăng nhập sai vẫn thuộc Login Service:

- Sau 5 lần đăng nhập sai liên tiếp: chuyển sang LOCKED.
- Thời gian khóa: 15 phút.
- `locked_until` được thiết lập bằng thời điểm hết hạn khóa.
- Sau khi hết hạn, Login Service tự động mở khóa và reset bộ đếm.

API cập nhật User không thay đổi cơ chế tự động khóa này.

### 4.4. Refresh Session Management

Khi User chuyển sang `LOCKED` hoặc `DISABLED`:

- Thu hồi tất cả Refresh Sessions đang ACTIVE.
- Không cấp lại Access Token hoặc Refresh Token.
- Thực hiện thu hồi session trong cùng transaction với cập nhật User và ghi Audit.

Số lượng session được thu hồi sẽ được trả về trong `revokedSessions`.

Access Token JWT đã phát hành vẫn có thể hợp lệ đến khi hết hạn, tối đa 15 phút. Đây là trade-off được chấp nhận trong MVP.

### 4.5. No-op Rules

Nếu giá trị gửi lên giống giá trị hiện tại sau khi chuẩn hóa:

- Không cập nhật giá trị tương ứng.
- Không ghi Audit Event tương ứng.
- Không thay đổi `updated_at` nếu toàn bộ request không có thay đổi thực tế.

Nếu toàn bộ request không làm thay đổi dữ liệu:

- Trả về `200 OK`.
- Không cập nhật Database.
- Không ghi Audit Event.
- Không thu hồi lại Refresh Sessions.
- `revokedSessions = 0`.

Nếu username/email không thay đổi nhưng status có thay đổi thì chỉ xử lý status và ngược lại.

## 5. ADMIN Security Rules

### 5.1. Self-update Protection

- ADMIN không được tự cập nhật tài khoản của chính mình thông qua API này.
- Nếu `actorUserId = targetUserId`, trả về `403 SELF_UPDATE_NOT_ALLOWED`.

### 5.2. Last Active ADMIN Protection

Không cho phép khóa hoặc vô hiệu hóa ADMIN cuối cùng đang ACTIVE.

Điều kiện xác định ADMIN:

- User có trạng thái ACTIVE.
- User chưa bị soft-delete.
- Có liên kết `user_roles` đang hoạt động với Role ADMIN chưa bị soft-delete.

Nếu thao tác làm mất ADMIN cuối cùng đang ACTIVE:

```text
409 LAST_ACTIVE_ADMIN_PROTECTED
```

Việc kiểm tra phải được thực hiện trong transaction và có cơ chế locking để tránh race condition khi nhiều ADMIN thực hiện thao tác đồng thời.

Các API quản lý Role và soft-delete User cũng phải tuân thủ nguyên tắc bảo vệ ADMIN cuối cùng.

## 6. Audit Log

Các Event Type:

| Event Type | Trigger |
|---|---|
| USERNAME_CHANGED | Username thay đổi |
| EMAIL_CHANGED | Email thay đổi |
| ACCOUNT_LOCKED | Status chuyển sang LOCKED |
| ACCOUNT_DISABLED | Status chuyển sang DISABLED |
| ACCOUNT_ACTIVATED | Status chuyển sang ACTIVE |

Metadata mẫu:

```json
{
  "source": "ADMIN_MANUAL",
  "oldStatus": "ACTIVE",
  "newStatus": "LOCKED"
}
```

Audit phải ghi nhận:

- `user_id`: User được cập nhật.
- `actor_user_id`: ADMIN thực hiện.
- `event_type`: Loại sự kiện.
- `result`: SUCCESS.
- `metadata`: Thông tin thay đổi cần thiết.
- `created_at`: Thời điểm phát sinh.

Không ghi Audit nếu request không tạo ra thay đổi thực tế.

Không lưu Password, Access Token, Refresh Token hoặc thông tin bí mật trong Audit Log.

## 7. Response Contract

### 7.1. Success Response

HTTP Status: `200 OK`

```json
{
  "success": true,
  "data": {
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "username": "customer_new",
    "email": "new@example.com",
    "status": "LOCKED",
    "updatedAt": "2026-12-28T09:30:00Z",
    "revokedSessions": 2
  },
  "timestamp": "2026-12-28T09:30:00Z"
}
```

### 7.2. Response Fields

| Field | Type | Description |
|---|---|---|
| id | UUID | ID của User |
| username | String | Username hiện tại sau cập nhật |
| email | String | Email hiện tại sau cập nhật |
| status | String | Trạng thái hiện tại sau cập nhật |
| updatedAt | DateTime | Thời điểm cập nhật User |
| revokedSessions | Integer | Số Refresh Sessions được thu hồi |
| timestamp | DateTime | Thời điểm tạo Response |

Quy tắc `revokedSessions`:

- Bằng số session chuyển từ ACTIVE sang REVOKED trong request hiện tại.
- Bằng `0` nếu không có session cần thu hồi.
- Bằng `0` nếu request chỉ cập nhật username/email.
- Bằng `0` nếu request là no-op.

Nếu request là no-op, `updatedAt` giữ nguyên giá trị cũ.

## 8. Error Contract

| HTTP Status | Error Code | Description |
|---|---|---|
| 400 | INVALID_UUID | ID không đúng định dạng UUID |
| 400 | INVALID_REQUEST | Request không hợp lệ |
| 400 | VALIDATION_ERROR | Dữ liệu không hợp lệ |
| 400 | UNSUPPORTED_FIELD | Có field không được hỗ trợ |
| 401 | MISSING_ACCESS_TOKEN | Thiếu Access Token |
| 401 | INVALID_ACCESS_TOKEN | Access Token không hợp lệ |
| 401 | ACCESS_TOKEN_EXPIRED | Access Token hết hạn |
| 401 | UNSUPPORTED_TOKEN_TYPE | Sai loại Token |
| 403 | FORBIDDEN | Không có quyền thực hiện |
| 403 | SELF_UPDATE_NOT_ALLOWED | Không được tự cập nhật qua API quản trị |
| 404 | USER_NOT_FOUND | User không tồn tại hoặc đã soft-delete |
| 409 | USERNAME_ALREADY_EXISTS | Username đã tồn tại |
| 409 | EMAIL_ALREADY_EXISTS | Email đã tồn tại |
| 409 | LAST_ACTIVE_ADMIN_PROTECTED | Không thể khóa/vô hiệu hóa ADMIN cuối cùng |
| 429 | TOO_MANY_REQUESTS | Vượt giới hạn request |
| 500 | INTERNAL_SERVER_ERROR | Lỗi hệ thống |
| 503 | SERVICE_UNAVAILABLE | Dịch vụ tạm thời không khả dụng |

Error Response Format:

```json
{
  "success": false,
  "error": {
    "code": "LAST_ACTIVE_ADMIN_PROTECTED",
    "message": "Cannot lock or disable the last active administrator."
  },
  "timestamp": "2026-12-28T09:30:00Z"
}
```

## 9. Transaction & Processing Flow

Toàn bộ thao tác cập nhật User, thu hồi Refresh Sessions và ghi Audit phải nằm trong một transaction.

Thứ tự xử lý đề xuất:

1. Xác thực Bearer Access Token.
2. Kiểm tra quyền ADMIN và permission `user:update`.
3. Kiểm tra định dạng UUID.
4. Kiểm tra User mục tiêu tồn tại và chưa soft-delete.
5. Kiểm tra không phải cập nhật chính mình.
6. Validate Request Body và các field được hỗ trợ.
7. Bắt đầu transaction.
8. Lock User record để tránh cập nhật đồng thời.
9. Kiểm tra username/email có hợp lệ và không trùng lặp.
10. Kiểm tra quy tắc bảo vệ ADMIN cuối cùng nếu status thay đổi.
11. Xác định các field thực sự thay đổi.
12. Nếu không có thay đổi: trả về dữ liệu hiện tại, không ghi DB/Audit.
13. Cập nhật username/email/status.
14. Nếu status chuyển sang LOCKED hoặc DISABLED: thu hồi Refresh Sessions ACTIVE.
15. Ghi Audit Events tương ứng với từng thay đổi.
16. Commit transaction.
17. Trả về Success Response.

Nếu bất kỳ bước nào thất bại, rollback toàn bộ transaction.

Đối với kiểm tra ADMIN cuối cùng, cần sử dụng cơ chế locking chung để bảo vệ invariant trước các thao tác đồng thời từ những API quản trị khác.

## 10. Security & Technical Considerations

- Backend là nơi thực hiện toàn bộ validation và authorization.
- Không tin tưởng dữ liệu phân quyền từ Frontend.
- Không trả về Entity trực tiếp.
- Chỉ sử dụng Repository thuộc Identity & Access Module.
- Không truy cập trực tiếp Repository của module khác.
- Không log Access Token, Refresh Token hoặc dữ liệu nhạy cảm.
- Sử dụng parameterized queries.
- Kiểm soát race condition khi cập nhật username/email và status.
- Database unique index là lớp bảo vệ cuối cùng đối với username/email.
- Sử dụng `Cache-Control: no-store` cho response chứa thông tin tài khoản.
- Rate limit API theo User ID và IP.

## 11. Acceptance Criteria

- [ ] ADMIN cập nhật username thành công.
- [ ] ADMIN cập nhật email thành công.
- [ ] ADMIN chuyển User sang LOCKED thành công.
- [ ] ADMIN chuyển User sang DISABLED thành công.
- [ ] ADMIN chuyển User từ LOCKED sang ACTIVE thành công.
- [ ] ADMIN chuyển User từ DISABLED sang ACTIVE thành công.
- [ ] Có thể cập nhật username, email và status trong cùng request.
- [ ] Username/email không được trùng lặp.
- [ ] Username/email của User đã soft-delete không được tái sử dụng.
- [ ] Không cho phép cập nhật User đã soft-delete.
- [ ] Không cho phép ADMIN tự cập nhật qua API này.
- [ ] Không cho phép khóa/vô hiệu hóa ADMIN cuối cùng.
- [ ] Khi LOCKED/DISABLED, tất cả Refresh Sessions ACTIVE bị thu hồi.
- [ ] Khi chuyển ACTIVE, failed_login_attempts được reset về 0 và locked_until được xóa.
- [ ] Khóa thủ công không tự động mở sau 15 phút.
- [ ] No-op không cập nhật DB, không ghi Audit, không revoke session.
- [ ] Nếu một field không hợp lệ, toàn bộ request bị từ chối.
- [ ] Cập nhật User, revoke session và ghi Audit có tính nguyên tử.
- [ ] Response trả về đúng thông tin và `revokedSessions`.

---

## 12. Final Design Summary

API duy nhất:

`PATCH /api/v1/users/{id}`

Các chức năng:

1. Cập nhật Username.
2. Cập nhật Email.
3. Khóa User.
4. Mở khóa User.
5. Vô hiệu hóa User.
6. Kích hoạt lại User.

Các chức năng không thuộc API này:

- Gán hoặc thu hồi Role.
- Thay đổi Permission.
- Đổi mật khẩu.
- Xóa User (soft delete).
- Cơ chế tự động khóa do đăng nhập sai.

**Architectural Decision:** Không tách API riêng cho khóa/mở khóa User trong MVP. Toàn bộ thay đổi thông tin cơ bản và trạng thái tài khoản được quản lý bởi `PATCH /api/v1/users/{id}`.