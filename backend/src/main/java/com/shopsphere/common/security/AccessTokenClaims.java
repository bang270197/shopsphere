package com.shopsphere.common.security;

import java.util.Set;
import java.util.UUID;

/**
 * Kết quả kiểm một access token hợp lệ (ticket 0038, ADR 0024 điểm 1): danh tính ({@code sub}) và các quyền trong
 * claim {@code perms}. Chỉ là dữ liệu đã ký lúc phát token, không tra DB nên có thể cũ tối đa bằng thời hạn token.
 *
 * @param userId      id người dùng (claim {@code sub})
 * @param permissions mã quyền {@code resource:action}; không null, không trùng lặp
 */
public record AccessTokenClaims(UUID userId, Set<String> permissions) {

    /** Sao chép bất biến để bộ lọc và test không sửa nhầm tập quyền. */
    public AccessTokenClaims {
        permissions = Set.copyOf(permissions);
    }
}
