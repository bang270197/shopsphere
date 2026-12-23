# ADR 0012: Tạo ADMIN đầu tiên bằng command bootstrap (theo Bootstrap ADMIN Design v1.0)

**Status:** Accepted
**Date:** 2026-12-22
**Owner:** <the Owner>
**Thay thế:** đề xuất "biến môi trường `ADMIN_BOOTSTRAP_EMAIL`/`ADMIN_BOOTSTRAP_PASSWORD` đọc lúc ứng dụng khởi động" của PM trong `CANDIDATES.md`.

## Context

Sau migration `V2` chưa có tài khoản `ADMIN` nào nên chưa ai quản trị được. Owner chọn phương án trong [`ShopSphere_Bootstrap_ADMIN_Design_v1.0.md`](ShopSphere_Bootstrap_ADMIN_Design_v1.0.md): một command bootstrap chạy có chủ đích, tách khỏi API đăng ký công khai và khỏi việc khởi động ứng dụng.

## Decision

Theo đúng tài liệu bootstrap: command (CLI) chạy một lần sau khi Flyway và seed Role/Permission xong; kiểm tra Role `ADMIN` tồn tại và chưa có ADMIN hoạt động; hash mật khẩu bằng BCrypt; tạo `users` và `user_roles` trong **một transaction**; ghi sự kiện bảo mật; bí mật chỉ lấy từ biến môi trường hoặc Secret Manager; API đăng ký chỉ tạo `CUSTOMER`; không tự tạo ADMIN mỗi lần khởi động; khi mất hết ADMIN dùng quy trình break-glass riêng.

### Các điểm tài liệu để mở, PM chọn mặc định (Owner có thể đổi)

| # | Điểm | Mặc định |
|---|---|---|
| 1 | **Biến môi trường** | Ba biến của tài liệu `SHOPSPHERE_BOOTSTRAP_ADMIN_USERNAME`, `..._EMAIL`, `..._PASSWORD`, **thêm hai biến** vì `users.full_name` và `users.phone` là `NOT NULL` (ADR 0011): `SHOPSPHERE_BOOTSTRAP_ADMIN_FULL_NAME` (tùy chọn, mặc định `Quản trị viên`) và `SHOPSPHERE_BOOTSTRAP_ADMIN_PHONE` (bắt buộc, 10 số bắt đầu bằng 0) |
| 2 | **Hình thức command** | Chạy cùng ứng dụng Spring Boot với một đối số/profile riêng (`bootstrap-admin`), không mở web server, chạy một lần rồi thoát với exit code (0 thành công, khác 0 thất bại); không bao giờ chạy ở khởi động bình thường. Cơ chế chính xác chọn khi triển khai |
| 3 | **"ADMIN đang hoạt động" là gì** | `users` chưa xóa mềm **và** `status = ACTIVE` **và** có `user_roles` hiệu lực tới `roles` `ADMIN` chưa xóa mềm. Khóa tạm (`locked_until`) không làm mất tư cách "đang hoạt động" |
| 4 | **Khóa tuần tự** | `pg_advisory_xact_lock` với một khóa chung cho mọi thao tác có thể thay đổi sự tồn tại của ADMIN (bootstrap, thu hồi vai trò ADMIN, vô hiệu hóa/khóa/xóa mềm tài khoản ADMIN); sau khi lấy khóa phải kiểm tra lại số ADMIN rồi mới ghi (tài liệu mục 5.1). Chọn giá trị khóa khi triển khai |
| 5 | **Loại sự kiện** | Thêm `ADMIN_BOOTSTRAPPED` vào `SecurityEventType` (12 giá trị; không đổi schema vì DB không check `event_type`). `actor_user_id` rỗng, `result` thể hiện kết quả, `metadata` không chứa bí mật; thất bại cũng ghi sự kiện khi có thể |
| 6 | **Chính sách mật khẩu và bắt buộc đổi mật khẩu lần đầu** | Dùng chính sách mật khẩu của lát đăng ký; **chưa thêm** cột `must_change_password` (tài liệu bootstrap mục 11 để mở); ghi vào danh sách việc, quyết khi làm đổi mật khẩu |
| 7 | **Quyền `user:manage_roles`** (tài liệu bootstrap mục 6 nêu ví dụ, seed hiện tại không có) | Chưa thêm. Lát quản trị người dùng quyết nên dùng `user:manage_roles` mới hay `role:manage`/`user:update` sẵn có; nếu thêm thì bằng migration `V3` và gán cho `ADMIN` |
| 8 | **Break-glass** | Chưa làm; phải được thiết kế và thử trước khi lên production |

## Alternatives considered

- **Tạo ADMIN lúc ứng dụng khởi động từ biến môi trường:** đơn giản nhưng một cấu hình bật nhầm có thể tạo tài khoản đặc quyền ở mỗi lần deploy hoặc nhiều instance (đã bỏ).
- **Seed ADMIN trong migration Flyway:** nhét mật khẩu vào Git hoặc migration (vi phạm mục tiêu bảo mật).
- **API công khai để tạo ADMIN đầu tiên:** mở bề mặt tấn công đặc quyền.

## Consequences

- Lát bootstrap dùng lại `PasswordEncoder` (BCrypt), `ErrorCode`, mẫu service và validator của lát đăng ký, nên **làm ngay sau lát đăng ký** (xem bảng epic: lát 2b).
- Lát đăng ký phải gán `CUSTOMER` ở phía server và **không bao giờ nhận vai trò từ request**; có test chứng minh.
- Bộ kiểm tra "không làm mất ADMIN cuối cùng" trong lát quản trị người dùng và command bootstrap dùng chung một cơ chế khóa (điểm 4).
- Cần thêm repository `existsActiveUserWithRole(...)` và factory tạo sự kiện bootstrap khi triển khai; cần cập nhật `02-identity-data-model.md` (loại sự kiện thứ 12).
- Triển khai thật (docker-compose/CI) phải truyền bí mật bằng cơ chế Secret của nền tảng và không để lại trong image, log hay output (checklist mục 10 của tài liệu bootstrap là tiêu chí nghiệm thu của lát 2b).
