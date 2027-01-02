-- Module identity (ADR 0031 điểm 1, ticket 0045): khóa lạc quan cho PATCH /api/v1/roles/{id}. Thêm cột version vào identity.roles;
-- JPA @Version tăng cột này mỗi lần ghi thật, bên thua trong hai transaction chồng nhau nhận 409 ROLE_UPDATE_CONFLICT.
-- V1 đến V7 đã commit nên không sửa; thay đổi nằm trọn ở migration này. Không đổi bảng/cột khác, không thêm quyền.
--
-- AN TOÀN VỚI DỮ LIỆU ĐÃ CÓ: NOT NULL DEFAULT 0 nên mọi dòng sẵn có (kể cả đã xóa mềm) nhận version = 0, không cần backfill.
-- Chạy lại an toàn (IF NOT EXISTS), không đổi dữ liệu.

ALTER TABLE identity.roles ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;
