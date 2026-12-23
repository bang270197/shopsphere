-- Module identity: bảng refresh_tokens theo ADR 0013 (access token 15 phút + refresh token xoay vòng).
-- Chỉ lưu bản băm SHA-256 của refresh token (token_hash), không bao giờ lưu token gốc. Thu hồi bằng revoked_at,
-- không xóa mềm. family_id gom các token cùng một chuỗi xoay vòng để thu hồi cả chuỗi khi phát hiện dùng lại.
-- user_id là khóa ngoại thứ 5 của schema identity (nội bộ schema, Design v1.0 mục 7 cho phép); replaced_by là tham
-- chiếu logic tới refresh_tokens.id (không FK). Tài liệu: documents/architecture/02-identity-data-model.md.
CREATE TABLE identity.refresh_tokens (
    id          uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid         NOT NULL REFERENCES identity.users (id),
    family_id   uuid         NOT NULL,
    token_hash  varchar(64)  NOT NULL,
    expires_at  timestamptz  NOT NULL,
    revoked_at  timestamptz  NULL,
    replaced_by uuid         NULL,
    ip_address  varchar(45)  NULL,
    user_agent  varchar(500) NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_refresh_tokens_expiry CHECK (expires_at > created_at)
);
CREATE UNIQUE INDEX ux_refresh_tokens_token_hash ON identity.refresh_tokens (token_hash);
CREATE INDEX ix_refresh_tokens_user_id ON identity.refresh_tokens (user_id);
CREATE INDEX ix_refresh_tokens_family_id ON identity.refresh_tokens (family_id);
