package com.shopsphere.common.logging;

/**
 * Các hằng số của cơ chế mã tương quan request (ADR 0018), gom một chỗ: tên header HTTP, khóa MDC và tên thuộc tính
 * request. Header là hợp đồng chung của mọi endpoint; khóa MDC phải khớp mẫu trong {@code log4j2-spring.xml}.
 */
public final class CorrelationKeys {

    /** Header phản hồi chứa UUID do server sinh cho mỗi request; header cùng tên từ client bị bỏ qua. */
    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    /** Header do client sinh, bắt buộc với {@code /api/**} (trừ {@code OPTIONS}); được echo lại khi hợp lệ; dùng để tra log. */
    public static final String CLIENT_MESSAGE_ID_HEADER = "X-Client-Message-Id";

    /** Tiền tố của mã tạm {@code invalid-<requestId>} ghi trên log của request bị từ chối vì mã sai; chỉ để dòng log không trống, không dùng tra cứu theo người dùng. */
    public static final String INVALID_ID_PREFIX = "invalid-";

    /** Giá trị {@code clientMessageId} dùng khi không có request nào (mặc định của mẫu log; dự phòng khi ngữ cảnh không có mã). */
    public static final String SYSTEM_CLIENT_MESSAGE_ID = "system";

    /** Khóa MDC của {@code requestId}; khớp {@code %X{requestId}} trong {@code log4j2-spring.xml}. */
    public static final String MDC_REQUEST_ID = "requestId";

    /** Khóa MDC của {@code clientMessageId}; khớp {@code %X{clientMessageId}} trong {@code log4j2-spring.xml}. */
    public static final String MDC_CLIENT_MESSAGE_ID = "clientMessageId";

    /**
     * Khóa MDC của {@code userId} (id người dùng đã xác thực, ADR 0019 điểm 10). Khác hai khóa trên, nó do controller
     * đặt <b>sau</b> khi xác thực thành công và dọn trong {@code finally}; khớp {@code %X{userId}} trong {@code log4j2-spring.xml}.
     */
    public static final String MDC_USER_ID = "userId";

    /** Thuộc tính request chứa {@code clientMessageId} hiệu lực (chỉ được đặt khi mã hợp lệ; request {@code /api/**} tới được controller thì luôn có) để controller đọc. */
    public static final String CLIENT_MESSAGE_ID_ATTRIBUTE = CorrelationKeys.class.getName() + ".clientMessageId";

    /** Thuộc tính request chứa {@code requestId} do server sinh. */
    public static final String REQUEST_ID_ATTRIBUTE = CorrelationKeys.class.getName() + ".requestId";

    private CorrelationKeys() {
    }
}
