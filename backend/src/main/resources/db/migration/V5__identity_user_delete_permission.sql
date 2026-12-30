-- Module identity (ADR 0028 điểm 1, ticket 0042): thêm quyền user:delete cho API xóa mềm user DELETE /api/v1/users/{id}
-- và cấp cho vai trò ADMIN. V1 đến V4 đã commit nên không sửa; thay đổi nằm trọn ở migration này.
--
-- AN TOÀN VỚI DỮ LIỆU ĐÃ CÓ: chỉ thêm tối đa một dòng vào permissions và một dòng vào role_permissions; không sửa, không xóa
-- dòng nào, không đụng quyền hay vai trò khác (STAFF, CUSTOMER không được cấp). Mỗi INSERT có NOT EXISTS nên chạy được cả khi
-- vận hành đã chèn tay quyền hoặc việc cấp quyền (không vi phạm ux_permissions_code / ux_role_permissions_active); bản
-- user:delete đã xóa mềm (deleted_at khác NULL) không chặn việc thêm bản hiệu lực mới.
-- Access token ADMIN cấp trước migration chưa có user:delete trong claim perms cho tới khi đăng nhập lại (tối đa 15 phút).

INSERT INTO identity.permissions (code, name, resource, action, description)
SELECT 'user:delete', 'Xóa người dùng', 'user', 'delete', 'Xóa mềm tài khoản người dùng'
WHERE NOT EXISTS (
    SELECT 1 FROM identity.permissions WHERE code = 'user:delete' AND deleted_at IS NULL
);

INSERT INTO identity.role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM identity.roles r
JOIN identity.permissions p ON p.code = 'user:delete' AND p.deleted_at IS NULL
WHERE r.code = 'ADMIN' AND r.deleted_at IS NULL
  AND NOT EXISTS (
      SELECT 1 FROM identity.role_permissions rp
      WHERE rp.role_id = r.id AND rp.permission_id = p.id AND rp.deleted_at IS NULL
  );
