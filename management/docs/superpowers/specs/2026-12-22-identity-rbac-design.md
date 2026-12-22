# Thiết kế: module `identity` với RBAC

> **Cập nhật 2026-12-22:** phần dữ liệu (mục 5), quyết định 3–5, 8 và thứ tự làm (mục 7) đã được thay bởi [ADR 0009](../../../decisions/0009-adopt-identity-access-design-v1.md) và tài liệu `decisions/ShopSphere_Identity_Access_Database_Design_v1.0.md`. File này giữ làm lịch sử của bản đầu.

**Ngày:** 2026-12-22 · **Trạng thái:** chờ Owner duyệt · **Surface:** `java-api` (`backend/`)

## 1. Mục đích

Dựng module `identity` thật cho backend: đăng ký, đăng nhập, JWT và phân quyền theo RBAC. Đây là module đầu tiên trong thứ tự `identity → catalog → inventory → cart → order → payment`, vì mọi module sau đều cần biết "ai đang gọi" và "được làm gì".

Dự án mang tính **học tập**. Vì vậy mỗi chức năng và mỗi API được làm tuần tự, từng cái một. Owner đọc và hiểu xong mới sang cái kế tiếp. Code phải sạch, dễ đọc, có comment tiếng Việt ngắn gọn (xem mục 6).

## 2. Mục tiêu, không mục tiêu, phản mục tiêu

**Mục tiêu**
- RBAC chuẩn với 4 bảng lõi `users`, `roles`, `permissions`, `role_permissions`, cộng bảng nối `user_roles`.
- Bảng `user_security_events` ghi nhật ký đăng nhập và các hoạt động bảo mật của tài khoản.
- Đăng ký, đăng nhập, làm mới token, đăng xuất, xem/sửa hồ sơ, đổi mật khẩu.
- Quản trị: xem và tìm người dùng, gán/thu hồi vai trò, kích hoạt/vô hiệu hóa, xem và sửa quyền của vai trò, xem nhật ký bảo mật.
- Mỗi API có test và tài liệu use-case + API design theo quy trình của repo.

**Không mục tiêu**
- Xác thực email, quên mật khẩu qua email, đăng nhập mạng xã hội, 2FA.
- Sổ địa chỉ của khách (đưa vào ticket riêng sau, vẫn thuộc `identity`).
- Nối frontend với backend thật (frontend vẫn chạy mock cho đến khi có ticket riêng).
- Tách microservice.

**Phản mục tiêu** (làm xong về kỹ thuật nhưng vẫn coi là thất bại)
- Code đúng nhưng Owner đọc không hiểu vì sao viết như vậy.
- Quyền chỉ kiểm tra ở frontend, backend không kiểm tra.
- Lộ entity JPA hoặc `password_hash` ra response.

## 3. Ràng buộc

- Tuân thủ ADR 0003 (Modular Monolith): `identity` chỉ lộ ra ngoài qua package `api`. Module khác tham chiếu người dùng bằng `userId`, không có FK chéo schema.
- Tuân thủ `backend/documents/coding-conventions.md`, trừ quy tắc comment (sẽ sửa theo mục 6).
- Schema đổi qua Flyway, `ddl-auto=validate`. Bảng nằm trong schema `identity` đã có từ V1.
- Lỗi trả về theo `{ code, message, details }`; 401 và 403 dùng cùng dạng body.
- Hợp đồng DTO, mã trạng thái, quyền và schema là hợp đồng: thay đổi phải qua PM và Owner.

## 4. Các hướng đã cân nhắc (RBAC)

| Hướng | Nội dung | Kết quả |
|---|---|---|
| **A. RBAC chuẩn** | Quyền gắn vào vai trò, người dùng chỉ được gán vai trò (qua `user_roles`). Quyền hiệu lực = hợp quyền của các vai trò. | **Owner chọn** |
| B. RBAC + quyền riêng từng người | Thêm bảng `user_permissions`. Khớp frontend hiện tại nhưng có hai cơ chế chồng nhau. | Bỏ |
| C. Vai trò/quyền trong code | Đơn giản nhưng đổi quyền phải deploy lại, không còn là RBAC để học. | Bỏ |

**Hệ quả của A.** Frontend ticket 0023 hiện cho chỉnh quyền riêng từng nhân viên. Với A, màn đó phải đổi thành "đổi vai trò của nhân viên" và "quản lý vai trò". Đây là thay đổi hợp đồng phía frontend. Ghi lại trong ADR, **chưa sửa frontend** trong đợt này.

## 5. Mô hình dữ liệu (schema `identity`)

Dưới đây là phần Owner đã quyết (bảng và mục đích). Chi tiết cột là lựa chọn của mình, ghi ở mục 8.

```mermaid
erDiagram
    users ||--o{ user_roles : "có"
    roles ||--o{ user_roles : "gán cho"
    roles ||--o{ role_permissions : "chứa"
    permissions ||--o{ role_permissions : "thuộc"
    users ||--o{ user_security_events : "phát sinh"
    users ||--o{ refresh_tokens : "sở hữu"
```

| Bảng | Vai trò |
|---|---|
| `users` | Tài khoản dùng chung cho khách và nhân viên: email (duy nhất), `password_hash`, họ tên, số điện thoại, giới tính, ngày sinh, `active`, đếm đăng nhập sai, `locked_until`, `last_login_at`, `created_at`. |
| `roles` | `code` (duy nhất), mô tả. Seed 3 vai trò: `CUSTOMER`, `STAFF`, `ADMIN`. |
| `permissions` | `code` (duy nhất), mô tả. Seed 11 quyền trùng danh sách frontend (`dashboard.view`, `products.view`, `products.manage`, `categories.manage`, `inventory.view`, `inventory.adjust`, `orders.view`, `orders.manage`, `fulfilment.manage`, `staff.view`, `staff.manage`). |
| `role_permissions` | Nối vai trò và quyền. Seed theo mặc định của frontend: `ADMIN` có tất cả, `STAFF` có `dashboard.view`, `products.view`, `inventory.view`, `orders.view`, `orders.manage`, `fulfilment.manage`, `CUSTOMER` không có quyền quản trị nào. |
| `user_roles` | Nối người dùng và vai trò, ghi thêm ai gán và khi nào. |
| `user_security_events` | Nhật ký chỉ ghi thêm (append-only): loại sự kiện, `user_id` (có thể rỗng khi đăng nhập sai với email không tồn tại), IP, user-agent, người thực hiện, chi tiết JSON, thời điểm. |
| `refresh_tokens` | Lưu bản băm của refresh token để đăng xuất và thu hồi được (xem mục 8, quyết định 4). |

**Loại sự kiện bảo mật:** `REGISTERED`, `LOGIN_SUCCESS`, `LOGIN_FAILED`, `ACCOUNT_LOCKED`, `TOKEN_REFRESHED`, `LOGOUT`, `PASSWORD_CHANGED`, `ROLE_ASSIGNED`, `ROLE_REVOKED`, `ACCOUNT_DEACTIVATED`, `ACCOUNT_ACTIVATED`.

### Tài liệu mô tả bảng và sơ đồ quan hệ (Owner yêu cầu)

Có một tài liệu riêng cho mô hình dữ liệu của `identity`, đặt ở `backend/documents/architecture/02-identity-data-model.md`. Mình chọn chỗ này vì `documents/` là nơi lưu tài liệu luật của backend và agent `java-api` đọc trước khi làm việc. Nội dung:
- **Sơ đồ quan hệ (ER, Mermaid)** của cả 7 bảng, thể hiện khóa chính, khóa ngoại và bản số quan hệ.
- **Mỗi bảng một mục**, gồm: mục đích bằng tiếng Việt, bảng cột (tên, kiểu, bắt buộc hay không, ràng buộc, ý nghĩa), khóa và chỉ mục, và ví dụ một dòng dữ liệu.
- **Dữ liệu seed:** danh sách vai trò, danh sách quyền và ma trận vai trò × quyền.
- **Các sự kiện bảo mật:** bảng loại sự kiện kèm khi nào phát sinh và trường `detail` chứa gì.
- **Quy tắc nghiệp vụ gắn với dữ liệu** (ví dụ: luôn còn ít nhất một `ADMIN` hoạt động, nhật ký chỉ ghi thêm).

Quy tắc giữ tài liệu đúng: tài liệu được viết từ migration thật ở lát cắt 1, và **mọi migration sau đó đổi bảng của `identity` phải cập nhật tài liệu trong cùng thay đổi** (kèm dòng "Cập nhật lần cuối", như `01-overview.md`). Ticket không đóng được nếu tài liệu lệch với migration.

## 6. Quy ước comment (sẽ thành ADR và sửa `coding-conventions.md`)

Owner đã chốt:
- Mỗi **class và method** có Javadoc **tiếng Việt, ngắn gọn**, nêu vai trò và lý do.
- **Comment inline** chỉ đặt ở chỗ khó (JWT, transaction, validation, chỗ kiểm tra quyền).
- Tên class, method, biến giữ tiếng Anh.
- Quy tắc cũ "explain why, not what" được thay bằng quy tắc trên. Không kể lại lịch sử ticket trong code.

## 7. Thứ tự làm (mỗi dòng là một lát cắt, làm xong đọc hiểu rồi mới sang lát sau)

1. **Nền RBAC:** migration `V2` (7 bảng + seed vai trò/quyền), entity, repository, **và tài liệu mô hình dữ liệu `02-identity-data-model.md`** (sơ đồ ER + mô tả từng bảng). Chưa có endpoint.
2. **Đăng ký** `POST /auth/register`: tạo tài khoản với vai trò `CUSTOMER`, băm mật khẩu bằng BCrypt.
3. **Đăng nhập** `POST /auth/login`: cấp access token JWT (+ refresh token), khóa tạm sau nhiều lần sai, ghi sự kiện.
4. **Xác thực mỗi request:** filter đọc JWT, nạp quyền, gắn `@PreAuthorize` theo quyền. Mở khóa `SecurityConfig` từ "chặn hết" sang "chặn theo quyền".
5. **Hồ sơ của tôi** `GET/PUT /me`.
6. **Làm mới token** `POST /auth/refresh` và **đăng xuất** `POST /auth/logout`.
7. **Đổi mật khẩu** `POST /me/password`.
8. **Quản trị người dùng:** danh sách/tìm kiếm, chi tiết, tạo nhân viên, gán/thu hồi vai trò, kích hoạt/vô hiệu hóa.
9. **Quản trị vai trò:** xem vai trò và quyền, sửa quyền của vai trò.
10. **Xem nhật ký bảo mật:** của chính mình và (quyền quản trị) của người khác.

Quy tắc an toàn giữ từ frontend, backend là nơi quyết định cuối cùng: không tự vô hiệu hóa mình, không tự đổi vai trò mình, luôn còn ít nhất một `ADMIN` đang hoạt động.

Mỗi lát cắt là một ticket (hoặc một nhóm API nhỏ trong một ticket) với tài liệu use-case + API design và báo cáo qa PASS.

## 8. Các quyết định của mình (Owner có thể sửa)

1. **Một bảng `users` cho cả khách và nhân viên**, phân biệt bằng vai trò. Khách không có quyền quản trị nào nên không vào được khu admin dù dùng cùng endpoint đăng nhập.
2. **Một endpoint đăng nhập chung** `POST /auth/login`. Frontend vẫn có thể giữ hai trang đăng nhập.
3. **Token chỉ chứa `userId` và các vai trò. Quyền được nạp từ DB mỗi request** (một truy vấn). Nhờ đó vô hiệu hóa tài khoản hay đổi vai trò có hiệu lực ngay, khớp hành vi frontend. Đổi lại là thêm một truy vấn mỗi request; chấp nhận được ở quy mô này.
4. **Access token 60 phút** (đúng `JWT_EXPIRATION_MINUTES` đã có) **+ refresh token băm lưu trong `refresh_tokens`, xoay vòng mỗi lần dùng.** Nếu Owner muốn bớt phạm vi, có thể bỏ refresh token và chỉ dùng access token; bảng này khi đó bỏ đi.
5. **Quan hệ "manage kéo theo view"** được ghi sẵn trong dữ liệu seed của `role_permissions`, không viết logic suy diễn lúc chạy.
6. **Khóa tài khoản:** 5 lần đăng nhập sai liên tiếp thì khóa 15 phút (hai cột trong `users`). Con số có thể chỉnh trong cấu hình.
7. **Mật khẩu:** BCrypt, tối thiểu 8 ký tự. Không bao giờ trả `password_hash` ra ngoài, không ghi vào log hay sự kiện bảo mật.
8. **Sự kiện bảo mật** ghi cùng transaction với hành động nghiệp vụ. Riêng `LOGIN_FAILED` phải ghi được ngay cả khi yêu cầu bị từ chối.
9. **Ghi chú tài liệu:** `01-overview.md` đang ghi vai trò `CUSTOMER`/`ADMIN`; sẽ cập nhật thành 3 vai trò + quyền. Đường dẫn `../projects/shopsphere/backend` trong `agents/java-api.md` đang lệch với thư mục thật `backend/`; sẽ sửa ở nguồn rồi chạy `node scripts/sync-agents.mjs`.

## 9. Việc kèm theo (trước ticket đầu tiên)

- ADR 0006: quy ước comment tiếng Việt.
- ADR 0007: chọn RBAC chuẩn (A) và hệ quả với frontend 0023.
- Sửa `coding-conventions.md` (thêm quy tắc "đổi bảng thì cập nhật tài liệu mô hình dữ liệu"), `01-overview.md` (trỏ tới `02-identity-data-model.md`), đường dẫn trong `agents/java-api.md`.
- Mở ticket cho lát cắt 1 (nền RBAC) theo `ticket-new`.
