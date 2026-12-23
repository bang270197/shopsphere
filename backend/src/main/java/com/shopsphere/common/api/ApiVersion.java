package com.shopsphere.common.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;

/**
 * Phiên bản API của một controller (ADR 0017), đặt trên lớp. {@code ApiPrefixConfig} gắn tiền tố {@code /api/v<value>};
 * controller không có annotation này là phiên bản {@value #DEFAULT_VERSION}. Controller không bao giờ viết số phiên
 * bản vào {@code @RequestMapping}. Đơn vị phiên bản là cả controller, nên các endpoint tiến hóa độc lập phải ở
 * controller riêng.
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiVersion {

    /** Phiên bản dùng khi controller không có {@link ApiVersion}. */
    int DEFAULT_VERSION = 1;

    /**
     * Hằng số DUY NHẤT liệt kê các phiên bản được hỗ trợ; ArchUnit và {@code ApiPrefixConfig} cùng đọc từ đây. Thêm
     * phiên bản mới = thêm số vào đây, rồi mở tường minh các đường dẫn công khai tương ứng trong {@code SecurityConfig}.
     */
    List<Integer> SUPPORTED_VERSIONS = List.of(1);

    /** Số phiên bản, phải thuộc {@link #SUPPORTED_VERSIONS}. */
    int value();
}
