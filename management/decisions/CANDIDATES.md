# Candidate decisions

Decisions that are *on the table* but not yet made. When one is resolved, promote it to a numbered ADR (`NNNN-slug.md`) and add it to the [index](README.md); when one is dropped, delete it with a one-line note in the relevant ticket.

Keep entries short — a candidate is a question, not a spec.

## Open questions

- *(example)* **When do we graduate from the file board to a shared database?** Trigger: a second (especially non-technical) teammate, or parallel agents colliding on `STATUS.md`. See pm-playbook → "Graduate to a team board". → *resolve to an ADR when the trigger fires.*

- **Đổi frontend 0023 theo RBAC chuẩn (thay đổi hợp đồng).** Từ "chỉnh quyền từng nhân viên" sang "đổi vai trò nhân viên + quản lý vai trò". Trigger: khi mở ticket nối frontend với backend thật. Xem ADR 0007.
- *(Đã chốt 2026-12-22, ADR 0012: tạo ADMIN đầu tiên bằng command bootstrap theo `ShopSphere_Bootstrap_ADMIN_Design_v1.0.md`.)*
- **Thiết kế break-glass** (khôi phục khi mất hết ADMIN): phải có và được thử trước khi lên production (ADR 0012, điểm 8).
- **Có thêm quyền `user:manage_roles` không?** Quyết ở lát quản trị người dùng; thêm bằng migration `V3` (ADR 0012, điểm 7).
- **Bắt buộc đổi mật khẩu lần đầu cho ADMIN bootstrap?** Cần cột hoặc cờ mới nếu có; quyết khi làm lát đổi mật khẩu (ADR 0012, điểm 6).
- **Lệch tài liệu bố cục repo:** ADR 0002/0005 nói `projects/shopsphere/` và `management/` không lên GitHub, nhưng thực tế monorepo nằm ở thư mục `shopsphere/` cùng cấp với `management/` và `management/` đã được commit. Cần Owner xác nhận bố cục hiện tại rồi supersede ADR cũ.
- **Xác nhận chính sách tái sử dụng username/email sau soft delete** (ADR 0009, điểm 2): đang áp dụng mặc định "cho phép tái dùng" theo partial unique index; Owner xác nhận khi làm lát đăng ký. (Ngưỡng khóa tài khoản đã chốt: 5 lần / 15 phút, ADR 0009.)
- *(Đã chốt 2026-12-22, ADR 0011: hồ sơ khách ở lại `users`, username do người dùng nhập, thêm `REGISTERED`.)*
