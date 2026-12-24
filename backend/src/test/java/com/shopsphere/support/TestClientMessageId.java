package com.shopsphere.support;

import com.shopsphere.common.logging.CorrelationKeys;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Trợ giúp dùng chung cho test (ticket 0030, Phase 3): {@code X-Client-Message-Id} là bắt buộc với {@code /api/**} nên
 * mọi test gọi API phải gửi một mã hợp lệ {@code <tiền tố>-<yyyyMMddHHmmssSSS UTC>}. Lớp này sinh mã đó và dựng sẵn
 * request MockMvc có header (chỉ cho đường dẫn {@code /api/...}, các đường dẫn khác như {@code /actuator} không thêm).
 * Test cần gửi request <b>không</b> có header hoặc có giá trị sai phải dùng thẳng {@link MockMvcRequestBuilders} hoặc
 * {@link RealHttp#sendExact}.
 */
public final class TestClientMessageId {

    /** Tên header, lấy từ hằng số của mã chính. */
    public static final String HEADER = CorrelationKeys.CLIENT_MESSAGE_ID_HEADER;

    /** Tiền tố mặc định của mã do test sinh. */
    public static final String DEFAULT_PREFIX = "testuser";

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS")
            .withZone(ZoneOffset.UTC);

    /** Lớp tiện ích chỉ có hàm tĩnh, không tạo đối tượng. */
    private TestClientMessageId() {
    }

    /** Mã hợp lệ mới với tiền tố {@code testuser} và thời điểm UTC hiện tại. */
    public static String next() {
        return next(DEFAULT_PREFIX);
    }

    /** Mã hợp lệ mới với tiền tố cho trước (phải khớp {@code [A-Za-z0-9_.]{1,50}}) và thời điểm UTC hiện tại. */
    public static String next(String prefix) {
        return prefix + "-" + TIME.format(Clock.systemUTC().instant());
    }

    /** {@code GET} MockMvc; thêm header mã hợp lệ nếu {@code path} nằm dưới {@code /api/}. */
    public static MockHttpServletRequestBuilder get(String path, Object... vars) {
        return withHeader(MockMvcRequestBuilders.get(path, vars), path);
    }

    /** {@code POST} MockMvc; thêm header mã hợp lệ nếu {@code path} nằm dưới {@code /api/}. */
    public static MockHttpServletRequestBuilder post(String path, Object... vars) {
        return withHeader(MockMvcRequestBuilders.post(path, vars), path);
    }

    /** Thêm header mã hợp lệ vào request đã dựng khi đường dẫn thuộc {@code /api/}. */
    public static MockHttpServletRequestBuilder withHeader(MockHttpServletRequestBuilder builder, String path) {
        return path.startsWith("/api/") ? builder.header(HEADER, next()) : builder;
    }
}
