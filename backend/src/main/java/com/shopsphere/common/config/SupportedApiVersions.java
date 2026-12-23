package com.shopsphere.common.config;

import java.util.List;

/**
 * Danh sách phiên bản API mà {@code ApiPrefixConfig} đăng ký tiền tố. Production KHÔNG khai báo bean này, nên dùng
 * {@code ApiVersion.SUPPORTED_VERSIONS}; test có thể khai báo bean để mở rộng danh sách cho riêng test (ticket 0029).
 *
 * @param values các phiên bản được đăng ký
 */
public record SupportedApiVersions(List<Integer> values) {

    /** Sao chép bất biến để không bị đổi từ bên ngoài. */
    public SupportedApiVersions {
        values = List.copyOf(values);
    }
}
