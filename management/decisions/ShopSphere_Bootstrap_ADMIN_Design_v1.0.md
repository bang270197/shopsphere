# ShopSphere – Bootstrap ADMIN Account

- **Tài liệu:** Identity & Access – Bootstrap ADMIN
- **Phiên bản:** 1.0
- **Trạng thái:** Proposed baseline
- **Phạm vi:** Khởi tạo tài khoản quản trị đầu tiên cho ShopSphere MVP

---

## 1. Mục tiêu

Khi ShopSphere mới được triển khai, database chưa có tài khoản nào có quyền quản trị. Vì vậy, không thể dựa vào một ADMIN hiện hữu để tạo ADMIN đầu tiên.

Giải pháp được chọn là **Bootstrap ADMIN**: một quy trình khởi tạo đặc quyền được thực hiện có chủ đích bởi người triển khai hệ thống, tách biệt khỏi API đăng ký công khai.

Mục tiêu bảo mật:

- Người dùng tự đăng ký thông thường không thể nhận Role `ADMIN`.
- Không hard-code thông tin đăng nhập quản trị trong source code.
- Không tự động tạo lại ADMIN ngoài ý muốn khi ứng dụng restart.
- Có thể kiểm soát, audit và phục hồi quyền quản trị theo quy trình riêng.

## 2. Quyết định thiết kế

| Hạng mục | Quyết định |
|---|---|
| Cách tạo ADMIN đầu tiên | Bootstrap bằng command/CLI chạy có chủ đích |
| Thời điểm | Sau khi schema và dữ liệu Role/Permission đã sẵn sàng |
| Role mặc định | `ADMIN` |
| Quan hệ gán Role | Ghi vào `identity.user_roles` |
| Quyền của ADMIN | Gán qua `identity.role_permissions` |
| Hash mật khẩu | BCrypt |
| Nguồn cấu hình bí mật | Environment Variables hoặc Secret Manager |
| API đăng ký công khai | Chỉ tạo tài khoản `CUSTOMER` |
| Tự tạo ADMIN mỗi lần ứng dụng khởi động | Không |
| Audit | Ghi sự kiện bootstrap và các thay đổi đặc quyền |
| Phục hồi khi mất toàn bộ ADMIN | Quy trình break-glass riêng, có kiểm soát |

> Khuyến nghị: dùng command/CLI riêng, ví dụ `bootstrap-admin`, thay vì tự động tạo ADMIN mỗi lần Spring Boot khởi động. Điều này tránh việc một cấu hình bootstrap còn bật vô tình tạo tài khoản đặc quyền khi deploy nhiều instance.

## 3. Điều kiện tiên quyết

Trước khi chạy bootstrap:

1. PostgreSQL đã sẵn sàng.
2. Flyway đã chạy thành công và tạo các bảng Identity.
3. Role hệ thống `ADMIN` đã tồn tại.
4. Các Permission mặc định đã được seed.
5. Role `ADMIN` đã được gán đầy đủ Permission cần thiết trong `role_permissions`.
6. Người triển khai được phép truy cập môi trường và secret bootstrap.

Bootstrap không nên tự tạo Role hoặc Permission tùy tiện. Các dữ liệu định nghĩa quyền hệ thống nên được quản lý bằng migration/seed có version.

## 4. Trình tự khởi tạo

```mermaid
flowchart TD
    A[Deploy PostgreSQL và ShopSphere] --> B[Chạy Flyway migrations]
    B --> C[Seed Roles và Permissions]
    C --> D[Kiểm tra Role ADMIN và quyền]
    D --> E[Operator chạy bootstrap-admin]
    E --> F{Đã có ADMIN hoạt động?}
    F -- Có --> G[Dừng và báo lỗi, không tạo thêm]
    F -- Chưa --> H[Validate input và chính sách mật khẩu]
    H --> I[Hash password bằng BCrypt]
    I --> J[Transaction: tạo User và gán ADMIN]
    J --> K[Ghi Security Event / Audit]
    K --> L[Hoàn tất, xóa secret khỏi môi trường chạy]
    L --> M[ADMIN đăng nhập và đổi mật khẩu nếu chính sách yêu cầu]
```

### 4.1. Cấu hình đầu vào

Ví dụ các biến môi trường (tên biến chỉ là đề xuất, có thể chuẩn hóa theo convention của repository):

```dotenv
SHOPSPHERE_BOOTSTRAP_ADMIN_USERNAME=admin
SHOPSPHERE_BOOTSTRAP_ADMIN_EMAIL=admin@example.com
SHOPSPHERE_BOOTSTRAP_ADMIN_PASSWORD=<strong-one-time-secret>
```

Nguyên tắc:

- Không commit giá trị thật vào Git.
- Không đặt secret trong Dockerfile, image layer, log hoặc tài liệu.
- Production nên lấy secret từ Secret Manager hoặc cơ chế quản lý secret của nền tảng triển khai.
- Chỉ truyền password trong thời gian chạy command.
- Không in password ra console; không lưu password plaintext sau khi hoàn tất.
- Nên dùng secret dùng một lần và thay/đổi mật khẩu ngay sau lần đăng nhập đầu tiên theo chính sách vận hành.

Không nên bật một biến `BOOTSTRAP_ADMIN_ENABLED=true` lâu dài trong cấu hình production. Nếu cần cờ kích hoạt, chỉ bật trong đúng phiên chạy command và tắt ngay sau đó.

### 4.2. Xử lý trong ứng dụng

Command bootstrap thực hiện các bước sau:

1. Xác thực môi trường và quyền chạy command.
2. Validate username, email và password.
3. Đọc Role có `code = 'ADMIN'`; nếu không tồn tại thì dừng.
4. Kiểm tra tài khoản ADMIN đang hoạt động.
5. Nếu đã có ADMIN hoạt động, dừng và không tạo thêm.
6. Kiểm tra username/email chưa được sử dụng theo quy tắc unique của hệ thống.
7. Tạo User với password đã hash BCrypt và trạng thái phù hợp, ví dụ `ACTIVE`.
8. Gán Role ADMIN bằng bản ghi trong `user_roles`.
9. Ghi Security Event/Audit tương ứng.
10. Commit transaction; nếu bất kỳ bước bắt buộc nào thất bại thì rollback toàn bộ.

Tất cả thao tác ghi phải nằm trong một transaction. Nếu có khả năng nhiều operator chạy command đồng thời, cần thêm cơ chế khóa/serialization ở database và constraint phù hợp để ngăn tạo bootstrap cạnh tranh.

### 4.3. Pseudocode

```java
@Transactional
public void bootstrapAdmin(BootstrapAdminCommand command) {
    validate(command);

    // Serialize bootstrap attempts, e.g. database advisory lock.
    acquireBootstrapLock();

    Role adminRole = roleRepository.findActiveByCode("ADMIN")
        .orElseThrow(() -> new IllegalStateException("ADMIN role is missing"));

    if (userRepository.existsActiveUserWithRole("ADMIN")) {
        throw new IllegalStateException("An active ADMIN already exists");
    }

    ensureUsernameAndEmailAvailable(command);

    User admin = User.create(
        command.username(),
        command.email(),
        passwordEncoder.encode(command.password())
    );

    userRepository.save(admin);
    userRoleRepository.assign(admin.getId(), adminRole.getId(), null);

    securityEventRepository.append(
        SecurityEvent.adminBootstrapped(admin.getId())
    );
}
```

Pseudocode chỉ mô tả luồng và invariant; tên method, locking strategy và cách biểu diễn actor cần được chốt khi triển khai thực tế.

## 5. Bảo vệ Role ADMIN

Role `ADMIN` là Role hệ thống có đặc quyền cao nhất. Cần áp dụng các quy tắc:

- Không cho phép xóa vật lý Role `ADMIN`.
- Không cho phép soft delete Role `ADMIN`.
- Không cho phép đổi `code` của Role `ADMIN`.
- Chỉ ADMIN được phép quản lý Role/Permission và gán/thu hồi Role cho User khác.
- Không cho phép User tự đăng ký hoặc tự cấp Role `ADMIN`.
- Không cho phép thu hồi Role ADMIN, vô hiệu hóa hoặc soft delete tài khoản ADMIN cuối cùng.
- Các thay đổi đặc quyền phải ghi lại actor, đối tượng bị tác động, hành động, thời điểm và kết quả.

### 5.1. Bảo vệ ADMIN cuối cùng

Không chỉ kiểm tra số ADMIN ở tầng Java rồi cập nhật riêng lẻ, vì hai request đồng thời có thể cùng vượt qua kiểm tra.

Cần bảo vệ thao tác trong transaction bằng một chiến lược serialization/locking phù hợp, ví dụ:

- Khóa hàng dữ liệu quản trị dùng chung bằng `SELECT ... FOR UPDATE`, hoặc
- PostgreSQL advisory transaction lock cho thao tác thay đổi đặc quyền ADMIN.

Sau khi lấy khóa, kiểm tra lại số tài khoản ADMIN đang hoạt động rồi mới thực hiện thay đổi. Các đường thao tác có thể làm mất quyền ADMIN cuối cùng phải dùng cùng một cơ chế bảo vệ.

## 6. Seed Roles và Permissions

Dùng Flyway migration để tạo dữ liệu quyền hệ thống.

Ví dụ Role:

| code | name | is_system | Ghi chú |
|---|---|---:|---|
| `ADMIN` | Administrator | true | Role đặc quyền cao nhất |
| `STAFF` | Staff | true | Nhân viên vận hành |
| `CUSTOMER` | Customer | true | Khách hàng |

Ví dụ Permission:

| code | Ý nghĩa |
|---|---|
| `user:read` | Xem User |
| `user:update` | Cập nhật User |
| `user:manage_roles` | Gán/thu hồi Role của User |
| `role:manage` | Quản lý Role |
| `permission:manage` | Quản lý Permission |
| `product:manage` | Quản lý sản phẩm |
| `order:manage` | Quản lý đơn hàng |
| `inventory:manage` | Quản lý tồn kho |

Gán các Permission cần thiết cho Role `ADMIN` qua `role_permissions`. Không nên chỉ dựa vào điều kiện hard-code `role == ADMIN` trong mọi authorization check. Backend kiểm tra Permission tương ứng với chức năng; các invariant bảo vệ ADMIN vẫn được áp dụng riêng.

Seed nên có tính ổn định và an toàn khi triển khai theo version migration. Không tạo trùng Role/Permission khi chạy lại quy trình deploy.

## 7. Audit và dữ liệu nhạy cảm

Sử dụng bảng `identity.user_security_events` đã thống nhất.

Có thể ghi nhận event như:

- `ADMIN_BOOTSTRAPPED`
- `ROLE_ASSIGNED`
- `ROLE_REVOKED`
- `ACCOUNT_LOCKED`
- `ACCOUNT_UNLOCKED`
- `ACCOUNT_DISABLED`
- `PASSWORD_CHANGED`

Với bootstrap:

- `user_id`: tài khoản ADMIN được tạo.
- `actor_user_id`: có thể để `NULL` nếu chưa có actor là User trong hệ thống; thông tin operator/deployment identity có thể ghi trong metadata an toàn nếu cần.
- `event_type`: `ADMIN_BOOTSTRAPPED`.
- `result`: kết quả thực hiện.
- `created_at`: thời điểm sự kiện.

Không bao giờ ghi vào log/audit:

- Password plaintext.
- Password hash nếu không có nhu cầu vận hành đặc biệt.
- Access token/refresh token.
- Secret hoặc credential dùng để bootstrap.

Nhật ký bảo mật là append-only: ứng dụng thông thường chỉ được thêm bản ghi, không sửa hoặc xóa lịch sử.

## 8. Sau khi bootstrap thành công

1. Xác nhận tài khoản ADMIN đăng nhập được.
2. Xác nhận tài khoản có các Permission mong đợi.
3. Đổi mật khẩu bootstrap theo chính sách bảo mật.
4. Xóa secret bootstrap khỏi môi trường chạy/secret tạm.
5. Không chạy lại command trong quy trình deploy thường xuyên.
6. Tạo và kiểm thử quy trình phục hồi đặc quyền riêng trước khi đưa hệ thống vào production.

Không tự động tạo ADMIN mới chỉ vì tài khoản ADMIN hiện hữu bị khóa, soft delete hoặc mất Role. Những tình huống đó cần quy trình phục hồi có xác thực ngoài luồng thông thường, được audit và chỉ thực hiện bởi operator được ủy quyền.

## 9. Phục hồi đặc quyền (Break-glass)

Nếu không còn ADMIN hoạt động, không mở một API public để tạo ADMIN mới.

Thiết kế một quy trình vận hành riêng:

- Chỉ operator được ủy quyền mới có thể thực hiện.
- Truy cập thông qua môi trường quản trị tin cậy (ví dụ SSH/SSM hoặc pipeline triển khai được bảo vệ).
- Xác minh danh tính và ghi nhận lý do/ticket phê duyệt.
- Chạy command phục hồi có kiểm tra trạng thái và transaction.
- Ghi audit đầy đủ; bảo vệ log khỏi bị sửa bởi tài khoản ứng dụng.
- Thu hồi quyền truy cập tạm thời và xoay vòng secret sau khi hoàn tất.

Chi tiết quy trình break-glass sẽ được thiết kế và kiểm thử riêng trước production.

## 10. Checklist nghiệm thu

- [ ] Flyway tạo đầy đủ schema/bảng Identity.
- [ ] Role `ADMIN`, `STAFF`, `CUSTOMER` được seed.
- [ ] Permissions mặc định được seed.
- [ ] `ADMIN` có đầy đủ Permission dự kiến.
- [ ] Command bootstrap tạo được ADMIN đầu tiên.
- [ ] Password được hash bằng BCrypt.
- [ ] User và `user_roles` được tạo trong cùng transaction.
- [ ] Bootstrap thất bại giữa chừng thì rollback.
- [ ] Chạy lại command khi đã có ADMIN thì không tạo thêm.
- [ ] Hai lần chạy đồng thời không tạo bootstrap ngoài ý muốn.
- [ ] API Register không thể tạo hoặc nhận Role ADMIN.
- [ ] Không thể xóa/đổi mã Role ADMIN.
- [ ] Không thể làm mất ADMIN cuối cùng qua các API quản trị.
- [ ] Các thao tác đặc quyền được audit.
- [ ] Secret không xuất hiện trong Git, image, log hoặc output command.
- [ ] Quy trình break-glass được tài liệu hóa và kiểm thử.

## 11. Phạm vi chưa triển khai trong tài liệu này

Tài liệu này chốt cách khởi tạo ADMIN đầu tiên ở mức thiết kế. Chưa phải implementation cụ thể.

Các nội dung sẽ được quyết định khi triển khai:

- Tên và cấu trúc command Spring Boot.
- Cơ chế database lock chính xác.
- Chính sách độ mạnh mật khẩu và bắt buộc đổi mật khẩu lần đầu.
- Cách lấy secret theo từng môi trường local/staging/production.
- Cách lưu actor/operator ngoài hệ thống User khi bootstrap.
- Quy trình break-glass hoàn chỉnh.

---

**Kết luận:** ShopSphere tạo ADMIN đầu tiên bằng một command bootstrap chạy có chủ đích sau khi Flyway và seed Role/Permission hoàn tất. API đăng ký công khai chỉ tạo CUSTOMER. Không tự động tạo lại ADMIN khi ứng dụng khởi động; mọi thao tác đặc quyền và phục hồi quản trị phải được kiểm soát và audit.
