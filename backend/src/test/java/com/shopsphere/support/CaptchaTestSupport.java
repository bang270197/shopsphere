package com.shopsphere.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.support.RealHttp.Response;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Helper lấy CAPTCHA cho test (ticket 0035): gọi {@code POST /api/v1/auth/captcha} thật rồi đọc đáp án từ
 * {@link RecordingCaptchaAnswerGenerator} (API công khai không lộ đáp án). Dùng tuần tự trong một test.
 */
public final class CaptchaTestSupport {

    /** Đường dẫn endpoint sinh CAPTCHA. */
    public static final String PATH = "/api/v1/auth/captcha";

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Một CAPTCHA đã lấy: id, đáp án (chỉ có trong test) và phản hồi gốc. */
    public record Captcha(String id, String answer, Response response) {
    }

    private CaptchaTestSupport() {
    }

    /** Lấy một CAPTCHA mới; khẳng định 200. */
    public static synchronized Captcha fetch(int port, RecordingCaptchaAnswerGenerator answers) throws Exception {
        Response r = RealHttp.send(port, "POST", PATH, Map.of(), null);
        if (r.status() != 200) {
            throw new AssertionError("Lấy CAPTCHA không thành công: " + r.status() + " " + r.body());
        }
        JsonNode data = JSON.readTree(r.body()).path("data");
        return new Captcha(data.path("captchaId").asText(), answers.last(), r);
    }

    /** Thêm {@code captchaId} và {@code captchaAnswer} của CAPTCHA vào body đăng nhập. */
    public static Map<String, Object> withCaptcha(Map<String, Object> body, Captcha captcha) {
        Map<String, Object> m = new LinkedHashMap<>(body);
        m.put("captchaId", captcha.id());
        m.put("captchaAnswer", captcha.answer());
        return m;
    }

    /** Body JSON đăng nhập đầy đủ ({@code identifier}, {@code password}) kèm một CAPTCHA mới và đáp án đúng của nó. */
    public static String loginJson(int port, RecordingCaptchaAnswerGenerator answers, String identifier,
            String password) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("identifier", identifier);
        m.put("password", password);
        return JSON.writeValueAsString(withCaptcha(m, fetch(port, answers)));
    }
}
