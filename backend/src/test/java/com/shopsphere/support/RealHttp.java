package com.shopsphere.support;

import com.shopsphere.common.logging.CorrelationKeys;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Ứng dụng khách HTTP thật cho test (ticket 0030, việc 9): luôn gọi {@code 127.0.0.1} tường minh (không qua tên
 * {@code localhost} nên không phụ thuộc thứ tự IPv4/IPv6), không dùng proxy, và <b>báo lỗi rõ</b> (địa chỉ, cổng, status,
 * header, thân phản hồi) khi phản hồi không do ứng dụng này trả (thiếu {@code X-Request-Id}), thay vì để test hỏng
 * mơ hồ ở một assertion xa (sự cố "Proxy ... 403" của ticket 0029).
 */
public final class RealHttp {

    /** Địa chỉ loopback IPv4 tường minh. */
    public static final String HOST = "127.0.0.1";

    private static final HttpClient CLIENT = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();

    /** Phản hồi rút gọn. */
    public record Response(int status, HttpHeaders headers, String body) {

        /** Giá trị header đầu tiên (không phân biệt hoa thường) hoặc null. */
        public String header(String name) {
            return headers.firstValue(name).orElse(null);
        }
    }

    /** Lớp tiện ích chỉ có hàm tĩnh, không tạo đối tượng. */
    private RealHttp() {
    }

    /**
     * Gửi request; {@code body} null nghĩa là không có thân. Với đường dẫn {@code /api/...} (trừ {@code OPTIONS}) mà
     * {@code headers} chưa có {@code X-Client-Message-Id} thì tự thêm một mã hợp lệ (header này bắt buộc, ticket 0030
     * Phase 3). Muốn gửi đúng như đã chỉ định (thiếu hoặc sai mã) thì dùng {@link #sendExact}.
     */
    public static Response send(int port, String method, String path, Map<String, String> headers, String body)
            throws Exception {
        Map<String, String> effective = new LinkedHashMap<>(headers);
        boolean needsId = path.startsWith("/api/") && !"OPTIONS".equalsIgnoreCase(method)
                && effective.keySet().stream().noneMatch(CorrelationKeys.CLIENT_MESSAGE_ID_HEADER::equalsIgnoreCase);
        if (needsId) {
            effective.put(CorrelationKeys.CLIENT_MESSAGE_ID_HEADER, TestClientMessageId.next());
        }
        return sendExact(port, method, path, effective, body);
    }

    /** Gửi đúng các header đã cho, không tự thêm gì (để thử thiếu mã hoặc mã sai). */
    public static Response sendExact(int port, String method, String path, Map<String, String> headers, String body)
            throws Exception {
        URI uri = URI.create("http://" + HOST + ":" + port + path);
        HttpRequest.Builder request = HttpRequest.newBuilder(uri);
        new LinkedHashMap<>(headers).forEach(request::header);
        request.method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body));
        HttpResponse<String> response;
        try {
            response = CLIENT.send(request.build(), BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            throw new AssertionError("Không gọi được " + method + " " + uri + ": " + e, e);
        }
        if (response.headers().firstValue(CorrelationKeys.REQUEST_ID_HEADER).isEmpty()) {
            throw new AssertionError("Phản hồi KHÔNG do ứng dụng này trả (thiếu " + CorrelationKeys.REQUEST_ID_HEADER
                    + ") cho " + method + " " + uri + ": status=" + response.statusCode() + ", headers="
                    + response.headers().map() + ", body=" + response.body());
        }
        return new Response(response.statusCode(), response.headers(), response.body());
    }

    /** GET không header. */
    public static Response get(int port, String path) throws Exception {
        return send(port, "GET", path, Map.of(), null);
    }
}
