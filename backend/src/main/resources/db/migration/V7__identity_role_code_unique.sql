-- Module identity (ADR 0030 điểm 1, ticket 0044): mã vai trò (roles.code) không phân biệt hoa/thường và KHÔNG BAO GIỜ được
-- tái dùng, kể cả sau khi xóa mềm. V2 chỉ có ux_roles_code ON roles(code) WHERE deleted_at IS NULL (phân biệt hoa/thường, bỏ qua
-- bản đã xóa mềm) nên được thay bằng uq_roles_code ON roles(UPPER(code)) không điều kiện WHERE. V1 đến V6 đã commit nên không
-- sửa; thay đổi nằm trọn ở migration này. Không đổi bảng/cột khác, không thêm quyền.
--
-- AN TOÀN VỚI DỮ LIỆU ĐÃ CÓ: ba vai trò seed (ADMIN, STAFF, CUSTOMER) đã viết hoa nên không xung đột. Nếu dữ liệu đang có hai mã
-- chỉ khác hoa/thường (kể cả bản đã xóa mềm) thì migration thất bại với thông báo rõ ràng và KHÔNG tự sửa dữ liệu; khi đó xử lý
-- tay các dòng trùng rồi chạy lại. Kiểm tra trước:
--   SELECT upper(code), count(*) FROM identity.roles GROUP BY 1 HAVING count(*) > 1;
-- Chạy lại an toàn (IF NOT EXISTS / IF EXISTS); chỉ mục mới được tạo trước khi bỏ chỉ mục cũ.

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM identity.roles GROUP BY upper(code) HAVING count(*) > 1) THEN
        RAISE EXCEPTION 'V7: identity.roles co hai code chi khac hoa/thuong (ke ca role da xoa mem); xu ly thu cong truoc khi migrate';
    END IF;
END
$$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_roles_code ON identity.roles (upper(code));

DROP INDEX IF EXISTS identity.ux_roles_code;
