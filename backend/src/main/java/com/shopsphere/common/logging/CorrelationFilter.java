package com.shopsphere.common.logging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.api.ApiResponseFactory;
import com.shopsphere.common.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.extern.log4j.Log4j2;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Bộ lọc mã tương quan và log truy cập (ADR 0018, ticket 0030 Phase 3). Chạy <b>trước</b> Spring Security
 * ({@code HIGHEST_PRECEDENCE}) nên mọi phản hồi, kể cả 400 do mã sai và 401/403 của chuỗi bảo mật, đều có header và
 * dòng log truy cập.
 * <ul>
 *   <li>Sinh {@code requestId} (UUID) cho mọi request; header {@code X-Request-Id} của client bị bỏ qua.</li>
 *   <li>{@code X-Client-Message-Id} do <b>client sinh và bắt buộc</b> với mọi request vào {@code /api/**} (trừ
 *       {@code OPTIONS}). Hợp lệ khi có <b>đúng một</b> header khớp {@code [A-Za-z0-9_.]{1,50}-[0-9]{17}} và 17 chữ số
 *       là ngày giờ UTC hợp lệ theo lịch ({@code yyyyMMddHHmmssSSS}, bộ phân tích {@link ResolverStyle#STRICT}). Server
 *       không bao giờ sinh thay mã.</li>
 *   <li>Thiếu, nhiều header hoặc sai → trả ngay {@code 400} {@code CLIENT_MESSAGE_ID_INVALID} dạng bao ({@code ObjectMapper}
 *       + {@link ApiResponseFactory}, cùng cách các điểm chặn bảo mật ghi 401/403), <b>không</b> chạy chuỗi lọc còn
 *       lại, phản hồi có {@code X-Request-Id} và <b>không</b> có {@code X-Client-Message-Id}; nếu {@code Origin} được phép theo cấu hình CORS hiện có thì có thêm header CORS
 *       (Phase 4, xem {@code applyCors}). Dòng truy cập và cảnh báo của
 *       request này mang mã tạm {@code invalid-<requestId>}; cảnh báo chỉ nêu lý do và độ dài, không bao giờ in giá trị
 *       sai (chống chèn dòng log giả).</li>
 *   <li>{@code /actuator/**} và {@code OPTIONS} không bắt buộc: có mã hợp lệ thì dùng, ngược lại MDC không có
 *       {@code clientMessageId} (mẫu log hiện {@code system}); mã sai bị bỏ qua im lặng.</li>
 *   <li>Đặt MDC và header phản hồi trước khi chạy chuỗi lọc; dọn MDC trong {@code finally} để không rò rỉ giữa các
 *       request dùng chung luồng.</li>
 *   <li>Cuối request ghi một dòng truy cập {@code INFO} (method, đường dẫn không có query, status, thời gian ms);
 *       {@code /actuator/health} ghi ở {@code DEBUG}. Không bao giờ ghi query, header hay body.</li>
 * </ul>
 */
@Log4j2
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationFilter extends OncePerRequestFilter {

    /** Dạng {@code <tiền tố>-<17 chữ số>}; {@code matches()} khớp toàn chuỗi (không bỏ qua xuống dòng cuối). */
    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_.]{1,50}-[0-9]{17}");

    /** Số chữ số của phần thời gian {@code yyyyMMddHHmmssSSS}. */
    private static final int TIME_DIGITS = 17;

    /**
     * Bộ phân tích thời gian chặt: {@code uuuu} (năm tiên đề 0000-9999), các trường cố định rộng, {@link ResolverStyle#STRICT}
     * từ chối tháng 13, ngày 32, 30/2, 29/2 năm không nhuận, giờ 24-25, phút/giây 60 (đo trên Java 21).
     */
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuuMMddHHmmssSSS")
            .withResolverStyle(ResolverStyle.STRICT);

    /** Tiền tố đường dẫn của probe sức khỏe, ghi log truy cập ở DEBUG. */
    private static final String HEALTH_PATH_PREFIX = "/actuator/health";

    /** Đường dẫn dài hơn mức này bị cắt trong log truy cập. */
    private static final int MAX_LOGGED_PATH_LENGTH = 200;

    private final ObjectMapper mapper;
    private final ApiResponseFactory responses;
    private final CorsConfigurationSource corsSource;

    /**
     * Tạo bộ lọc; {@code mapper} và {@code responses} dùng để ghi thẳng body lỗi 400 dạng bao khi mã sai;
     * {@code corsSource} là chính bean {@code CorsConfigurationSource} mà {@code SecurityConfig} dùng, để phản hồi 400
     * này có header CORS cho origin được phép (Phase 4). Phải chọn đúng theo tên {@code corsConfigurationSource}: Spring MVC
     * còn có bean {@code mvcHandlerMappingIntrospector} cũng là {@code CorsConfigurationSource}.
     */
    public CorrelationFilter(ObjectMapper mapper, ApiResponseFactory responses,
            @Qualifier("corsConfigurationSource") CorsConfigurationSource corsSource) {
        this.mapper = mapper;
        this.responses = responses;
        this.corsSource = corsSource;
    }

    /** Kết quả kiểm header: {@code validId} khác null nếu hợp lệ, ngược lại {@code problem} là lý do (không chứa giá trị sai). */
    private record Check(String validId, String problem) {
    }

    /**
     * Gán mã tương quan, từ chối sớm khi mã bắt buộc mà thiếu/sai, ngược lại chạy chuỗi lọc; rồi ghi log truy cập và dọn
     * MDC. Nếu chuỗi lọc ném lỗi thì lỗi được ném tiếp và dòng truy cập ghi status 500 (container sẽ trả 500).
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long startNanos = System.nanoTime();
        String requestId = UUID.randomUUID().toString();
        Check check = check(Collections.list(request.getHeaders(CorrelationKeys.CLIENT_MESSAGE_ID_HEADER)));
        int status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        try {
            ThreadContext.put(CorrelationKeys.MDC_REQUEST_ID, requestId);
            response.setHeader(CorrelationKeys.REQUEST_ID_HEADER, requestId);
            request.setAttribute(CorrelationKeys.REQUEST_ID_ATTRIBUTE, requestId);
            if (check.validId() != null) {
                ThreadContext.put(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, check.validId());
                response.setHeader(CorrelationKeys.CLIENT_MESSAGE_ID_HEADER, check.validId());
                request.setAttribute(CorrelationKeys.CLIENT_MESSAGE_ID_ATTRIBUTE, check.validId());
            } else if (requiresClientMessageId(request)) {
                ThreadContext.put(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, CorrelationKeys.INVALID_ID_PREFIX + requestId);
                log.warn("Từ chối request: {} {}; trả 400 {}", CorrelationKeys.CLIENT_MESSAGE_ID_HEADER,
                        check.problem(), ErrorCode.CLIENT_MESSAGE_ID_INVALID.getCode());
                status = reject(request, response);
                return;
            }
            chain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            logAccess(request, status, startNanos);
            ThreadContext.remove(CorrelationKeys.MDC_REQUEST_ID);
            ThreadContext.remove(CorrelationKeys.MDC_CLIENT_MESSAGE_ID);
        }
    }

    /**
     * Mã bắt buộc với mọi request vào {@code /api} hoặc {@code /api/...} trừ {@code OPTIONS}. Đường dẫn lấy từ
     * {@code servletPath + pathInfo} (container đã chuẩn hóa {@code ..}, {@code ./}, tham số {@code ;}) để không vượt rào
     * bằng đường dẫn thô; chỉ khi hai giá trị đó rỗng (request dựng tay trong test) mới dùng {@code requestURI}.
     */
    private static boolean requiresClientMessageId(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String path = (request.getServletPath() == null ? "" : request.getServletPath())
                + (request.getPathInfo() == null ? "" : request.getPathInfo());
        if (path.isEmpty()) {
            path = request.getRequestURI() == null ? "" : request.getRequestURI();
        }
        return path.equals("/api") || path.startsWith("/api/");
    }

    /** Kiểm danh sách giá trị header: đúng một giá trị khớp định dạng và có ngày giờ hợp lệ theo lịch. */
    private static Check check(List<String> values) {
        if (values.isEmpty()) {
            return new Check(null, "thiếu");
        }
        if (values.size() > 1) {
            return new Check(null, "có " + values.size() + " header cùng tên");
        }
        String value = values.get(0) == null ? "" : values.get(0);
        if (!FORMAT.matcher(value).matches()) {
            return new Check(null, "sai định dạng (độ dài " + value.length() + ")");
        }
        try {
            LocalDateTime.parse(value.substring(value.length() - TIME_DIGITS), TIME);
        } catch (DateTimeParseException e) {
            return new Check(null, "có ngày giờ không hợp lệ theo lịch (độ dài " + value.length() + ")");
        }
        return new Check(value, null);
    }

    /** Ghi thẳng 400 {@code CLIENT_MESSAGE_ID_INVALID} dạng bao (JSON UTF-8, không echo giá trị, kèm CORS nếu origin được phép); trả status đã ghi. */
    private int reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
        ErrorCode errorCode = ErrorCode.CLIENT_MESSAGE_ID_INVALID;
        response.setStatus(errorCode.getHttpStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        applyCors(request, response);
        mapper.writeValue(response.getOutputStream(), responses.failure(errorCode));
        return errorCode.getHttpStatus().value();
    }

    /**
     * Thêm header CORS vào phản hồi 400 do bộ lọc ghi (bộ lọc chạy trước {@code CorsFilter} nên phản hồi này không tự có),
     * để trình duyệt từ origin được phép đọc được thân lỗi. Dùng đúng cấu hình CORS đang có ({@link #corsSource}):
     * <ul>
     *   <li>không có header {@code Origin} hoặc không có cấu hình cho đường dẫn → không thêm gì;</li>
     *   <li>{@code Origin} không được phép ({@link CorsConfiguration#checkOrigin}) → không thêm gì;</li>
     *   <li>được phép → {@code Access-Control-Allow-Origin}, {@code Vary: Origin}, {@code Access-Control-Expose-Headers}
     *       theo cấu hình, và {@code Access-Control-Allow-Credentials: true} nếu cấu hình bật.</li>
     * </ul>
     * Cố ý <b>không</b> dùng {@code DefaultCorsProcessor.processRequest}: với origin lạ nó ghi {@code 403 Invalid CORS
     * request} đè lên 400 của ta (đã đo). Chỉ gọi từ nhánh từ chối.
     */
    private void applyCors(HttpServletRequest request, HttpServletResponse response) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin == null) {
            return;
        }
        CorsConfiguration config = corsSource.getCorsConfiguration(request);
        if (config == null) {
            return;
        }
        String allowedOrigin = config.checkOrigin(origin);
        if (allowedOrigin == null) {
            return;
        }
        response.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, allowedOrigin);
        response.addHeader(HttpHeaders.VARY, HttpHeaders.ORIGIN);
        if (config.getExposedHeaders() != null && !config.getExposedHeaders().isEmpty()) {
            response.setHeader(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, String.join(", ", config.getExposedHeaders()));
        }
        if (Boolean.TRUE.equals(config.getAllowCredentials())) {
            response.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true");
        }
    }

    /** Ghi dòng truy cập: không query, không header, không body. */
    private static void logAccess(HttpServletRequest request, int status, long startNanos) {
        String path = request.getRequestURI();
        Level level = path != null && path.startsWith(HEALTH_PATH_PREFIX) ? Level.DEBUG : Level.INFO;
        if (!log.isEnabled(level)) {
            return;
        }
        long millis = (System.nanoTime() - startNanos) / 1_000_000;
        log.log(level, "{} {} -> {} in {} ms", request.getMethod(), truncate(path), status, millis);
    }

    /** Cắt đường dẫn quá dài để một dòng log không phình vô hạn. */
    private static String truncate(String path) {
        if (path == null || path.length() <= MAX_LOGGED_PATH_LENGTH) {
            return path;
        }
        return path.substring(0, MAX_LOGGED_PATH_LENGTH) + "...";
    }
}
