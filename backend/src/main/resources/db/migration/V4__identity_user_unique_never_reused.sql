-- Module identity (ADR 0015, ticket 0027): username và email của users KHÔNG bao giờ được tái dùng, kể cả sau khi
-- xóa mềm, nên hai unique index trên lower(...) bị tạo lại CÙNG TÊN nhưng không còn điều kiện WHERE deleted_at IS NULL.
-- username đổi từ varchar(100) sang varchar(50). V2 và V3 đã commit nên không sửa; thay đổi nằm trọn ở migration này.
-- Các unique có điều kiện của roles.code, permissions.code, user_roles, role_permissions giữ nguyên.
--
-- AN TOÀN VỚI DỮ LIỆU: lúc viết migration này bảng identity.users còn rỗng nên hai CREATE UNIQUE INDEX và việc rút
-- ngắn cột không thể lỗi. Nếu chạy trên DB đã có dữ liệu, kiểm tra TRƯỚC (cả bản ghi đã xóa mềm) rằng kết quả các câu
-- sau đều rỗng, nếu không migration sẽ thất bại:
--   SELECT lower(username), count(*) FROM identity.users GROUP BY 1 HAVING count(*) > 1;
--   SELECT lower(email),    count(*) FROM identity.users GROUP BY 1 HAVING count(*) > 1;
--   SELECT id, username     FROM identity.users WHERE length(username) > 50;

DROP INDEX identity.ux_users_username_lower;
DROP INDEX identity.ux_users_email_lower;

CREATE UNIQUE INDEX ux_users_username_lower ON identity.users (lower(username));
CREATE UNIQUE INDEX ux_users_email_lower ON identity.users (lower(email));

ALTER TABLE identity.users ALTER COLUMN username TYPE varchar(50);
