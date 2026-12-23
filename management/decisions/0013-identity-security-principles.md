# ADR 0013: Sáu nguyên tắc bảo mật Identity, chiến lược JWT (access 15 phút + refresh token) và soft delete an toàn mặc định

**Status:** Accepted
**Date:** 2026-12-22
**Owner:** <the Owner>
**Thay một phần:** [ADR 0007](0007-rbac-standard-model.md) (token chỉ chứa `userId`, quyền nạp từ DB mỗi request) và [ADR 0009](0009-adopt-identity-access-design-v1.md) (bỏ `refresh_tokens`). Đảo một quy ước của `coding-conventions.md` ("soft delete chỉ lọc tường minh, không giấu trong cấu hình").

## Context

Trước khi làm các API auth, Owner đặt sáu nguyên tắc cần giữ nhất quán và hai câu hỏi cần chốt: chiến lược JWT khi quyền thay đổi lúc token còn hiệu lực (nguyên tắc 3) và cách đảm bảo soft delete nhất quán (nguyên tắc 5). Owner đã chọn (2026-12-22): token chứa vai trò và quyền với TTL 15 phút; `@SQLRestriction` làm lớp an toàn kèm lọc tường minh ở truy vấn bảo mật.

## Decision

### Sáu nguyên tắc (luật cho mọi lát identity)

| # | Nguyên tắc | Cơ chế bắt buộc |
|---|---|---|
| 1 | Chỉ ADMIN quản lý Role và Permission; không tin dữ liệu Role từ client | Request DTO **không bao giờ có trường vai trò/quyền** ngoại trừ endpoint quản trị nhận **id** đã tra lại trong DB (`is_assignable`, chưa xóa). Các quyền quản trị vai trò/quyền (`role:manage`, `permission:manage`, và quyền gán vai trò cho user sau này) là **quyền chỉ-ADMIN**: service từ chối gán chúng cho bất kỳ role nào khác `ADMIN` (`PermissionCode` có cờ `adminOnly`). Mọi thao tác quản trị **kiểm lại actor từ DB** (còn hoạt động, chưa xóa mềm, vẫn có quyền), không chỉ tin token |
| 2 | Không mất ADMIN cuối cùng | Trong transaction, dưới khóa `pg_advisory_xact_lock` dùng chung (ADR 0012, điểm 4), kiểm tra lại số ADMIN rồi mới ghi, cho mọi đường: thu hồi vai trò ADMIN, vô hiệu hóa, khóa, xóa mềm tài khoản ADMIN. **Thêm:** cấm thu hồi bất kỳ quyền nào khỏi role `ADMIN`, cấm xóa mềm hay đổi mã role `ADMIN`, ADMIN không tự thu hồi ADMIN của chính mình |
| 3 | JWT chỉ chứa thông tin cần thiết; có chiến lược cập nhật quyền | Xem mục "Chiến lược JWT" bên dưới |
| 4 | User không tự đổi Role | Cập nhật hồ sơ (`PUT /me`) dùng DTO riêng không có vai trò, đặt tách khỏi nhóm endpoint quản trị (`/admin/...`) bằng controller và quyền riêng |
| 5 | Soft delete nhất quán | `@SQLRestriction("deleted_at IS NULL")` trên `User`, `Role`, `Permission`, `UserRole`, `RolePermission` (mặc định mọi truy vấn kể cả `findById`/`findAll` bỏ qua bản ghi đã xóa); truy vấn bảo mật (quyền hiệu lực, kiểm ADMIN) **vẫn lọc tường minh**; xem bản ghi đã xóa phải dùng truy vấn native có chủ đích và comment lý do. Có test chứng minh bản ghi đã xóa không lọt ra |
| 6 | Mọi thao tác bảo mật quan trọng đều audit | Ghi `user_security_events` **cùng transaction** với hành động (hành động lùi thì sự kiện lùi); riêng `LOGIN_FAILED` và `ACCESS_DENIED` ghi bằng transaction độc lập (`REQUIRES_NEW`) để không mất khi request bị từ chối. Sự kiện cho cả thành công lẫn thất bại. Bộ loại sự kiện mở rộng ở dưới. Không ghi mật khẩu, hash, token, secret vào sự kiện hay log |

### Chiến lược JWT (nguyên tắc 3, Owner chọn)

- **Access token (JWT) sống 15 phút**, chứa: `sub` = `userId`, `jti`, `iat`, `exp`, danh sách **mã vai trò** và **mã quyền** hiệu lực (claim `roles`, `perms`). Không chứa email, họ tên, SĐT hay trạng thái nào khác. Ký bằng `JWT_SECRET` (đã có trong `.env.example`; bắt buộc đổi khỏi `CHANGE_ME_LOCAL_ONLY` ở prod).
- **Refresh token là chuỗi ngẫu nhiên không đọc được** (không phải JWT), sống nhiều ngày (cấu hình; đề xuất 7), **chỉ lưu bản băm SHA-256** trong bảng mới `identity.refresh_tokens`, **xoay vòng mỗi lần dùng**: dùng token cũ thì cấp cặp mới và đánh dấu token cũ đã thay thế. Mỗi chuỗi xoay vòng có `family_id`; **dùng lại một refresh token đã bị thay thế bị coi là bị đánh cắp**: thu hồi cả chuỗi, ghi sự kiện `TOKEN_REUSE_DETECTED`.
- **Khi làm mới token (`refresh`) quyền và vai trò được nạp lại từ DB**, đồng thời kiểm tài khoản còn hoạt động (chưa xóa mềm, `status = ACTIVE`, không khóa tạm); token mới phản ánh quyền hiện tại.
- **Độ trễ chấp nhận được:** quyền đổi hay tài khoản bị vô hiệu hóa có hiệu lực trên các access token đã phát hành **tối đa 15 phút**. Để thu hẹp rủi ro: (a) đổi vai trò, đổi quyền của role, vô hiệu hóa, khóa, xóa mềm, đổi mật khẩu đều **thu hồi mọi refresh token** của user (hoặc của mọi user thuộc role), nên sau tối đa 15 phút người đó mất quyền truy cập; (b) mọi thao tác quản trị và thao tác nhạy cảm (đổi mật khẩu, đổi vai trò, quản trị role/permission) **đọc lại actor từ DB** theo nguyên tắc 1.
- Đăng xuất thu hồi refresh token hiện tại (và cả chuỗi); access token còn hiệu lực đến hết 15 phút (không có danh sách đen).

### Bộ loại sự kiện bảo mật mở rộng (nguyên tắc 6)

Từ 10 loại của Design v1.0 lên **22 loại**: thêm `REGISTERED`, `ADMIN_BOOTSTRAPPED`, `ACCOUNT_ACTIVATED`, `ACCOUNT_DELETED`, `ROLE_CREATED`, `ROLE_UPDATED`, `ROLE_DELETED`, `ROLE_PERMISSION_GRANTED`, `ROLE_PERMISSION_REVOKED`, `ACCESS_DENIED`, `TOKEN_REFRESHED`, `TOKEN_REUSE_DETECTED`. DB không check `event_type` nên không đổi schema.

### Bảng `identity.refresh_tokens` (migration `V3`)

`id uuid` PK; `user_id uuid NOT NULL` FK → `users(id)` (FK nội bộ schema, Design v1.0 mục 7 cho phép); `family_id uuid NOT NULL`; `token_hash varchar(64) NOT NULL UNIQUE`; `expires_at`, `revoked_at`, `replaced_by uuid` (tham chiếu logic), `ip_address varchar(45)`, `user_agent varchar(500)`, `created_at`; check `expires_at > created_at`; chỉ mục `user_id`, `family_id`. Thu hồi bằng `revoked_at`, **không soft delete** và không `@SQLRestriction`. Số FK nội bộ từ 4 lên 5.

## Alternatives considered

- **Token chỉ có `userId`, quyền nạp từ DB mỗi request (phương án cũ của PM):** hiệu lực ngay lập tức và không cần refresh token, nhưng thêm 1–2 truy vấn mỗi request; Owner chọn token chứa quyền.
- **Token + `token_version` trên `users`:** vẫn phải truy vấn DB mỗi request và thêm cột, lợi ích hơn phương án 1 không rõ.
- **Chỉ lọc tường minh + ArchUnit cấm method kế thừa:** rõ ràng nhưng phụ thuộc một test bắt lỗi; Owner chọn lớp an toàn tự động.

## Consequences

- **Lệch Design v1.0 (có chủ ý):** thêm bảng `refresh_tokens` (mục 1.2 của tài liệu cho phép "khi thực sự cần"), thêm loại sự kiện. Ghi chú trong `02-identity-data-model.md`.
- `V2` đã commit nên bảng mới dùng **`V3`** (không sửa `V2` nữa). Tài khoản vẫn chưa lên môi trường chung nên chưa có dữ liệu cần di chuyển.
- `@SQLRestriction` làm mọi truy vấn mặc định bỏ qua bản ghi đã xóa: lịch sử `user_roles`/`role_permissions` đã thu hồi không còn thấy qua JPA thường (xem bằng `user_security_events` hoặc truy vấn native); các test dùng `findById` để kiểm bản ghi đã xóa cần đổi sang truy vấn native.
- `.env.example`: đổi `JWT_EXPIRATION_MINUTES` từ 60 xuống 15 và thêm biến thời hạn refresh token (làm ở lát đăng nhập, theo hợp đồng "đổi tên biến phải báo"). Lát "làm mới token và đăng xuất" (lát 6) **được kích hoạt lại**; lát đăng nhập (lát 3) phát hành cả cặp access và refresh.
- Mỗi lần đổi quyền của một role phải thu hồi refresh token của mọi user có role đó; chi phí tăng theo số user, chấp nhận ở quy mô hiện tại.
- Access token chứa danh sách quyền nên kích thước tăng theo số quyền; theo dõi khi số quyền lớn.
