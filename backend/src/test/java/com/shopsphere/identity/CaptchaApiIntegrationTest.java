package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.captcha.CaptchaChallenge;
import com.shopsphere.common.captcha.CaptchaStore;
import com.shopsphere.common.captcha.CaptchaStoreException;
import com.shopsphere.support.CaptchaTestSupport;
import com.shopsphere.support.CaptchaTestSupport.Captcha;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import com.shopsphere.support.RecordingCaptchaAnswerGenerator;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test tích hợp thật cho {@code POST /api/v1/auth/captcha} (ticket 0035): CAP-01..09, CAP-22, CAP-05 (log) và CAP-07.
 * Ứng dụng đầy đủ + HTTP thật; đáp án CAPTCHA chỉ lấy được qua hook test ({@link RecordingCaptchaAnswerGenerator}).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class CaptchaApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final String URL = CaptchaTestSupport.PATH;
    private static final ObjectMapper JSON = new ObjectMapper();

    @LocalServerPort int port;
    @Autowired RecordingCaptchaAnswerGenerator answers;
    @MockitoSpyBean CaptchaStore store;

    private LogCapture logs;

    /** Bắt log và xóa lịch sử gọi của spy store. */
    @BeforeEach
    void setUp() {
        reset(store);
        logs = new LogCapture();
    }

    /** Gỡ bộ bắt log. */
    @AfterEach
    void tearDown() {
        logs.close();
    }

    private Response generate() throws Exception {
        return RealHttp.send(port, "POST", URL, Map.of(), null);
    }

    /** CAP-01, CAP-02, CAP-03, CAP-04: 200, data đúng ba khóa, UUID, PNG Base64 giải mã được, expiresIn 300, có timestamp. */
    @Test
    void generateReturnsContractShape() throws Exception {
        Response r = generate();

        assertThat(r.status()).isEqualTo(200);
        JsonNode body = JSON.readTree(r.body());
        assertThat(body.path("success").asBoolean()).isTrue();
        assertThat(body.has("timestamp")).isTrue();
        assertThat(body.path("timestamp").asText()).endsWith("Z");
        JsonNode data = body.path("data");
        Set<String> keys = new HashSet<>();
        Iterator<String> names = data.fieldNames();
        names.forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder("captchaId", "image", "expiresIn");
        assertThat(UUID.fromString(data.path("captchaId").asText())).isNotNull();
        String image = data.path("image").asText();
        assertThat(image).startsWith("data:image/png;base64,");
        byte[] png = Base64.getDecoder().decode(image.substring("data:image/png;base64,".length()));
        assertThat(png.length).isPositive();
        assertThat(png).startsWith(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        assertThat(data.path("expiresIn").asInt()).isEqualTo(300);
    }

    /** CAP-05: header chống cache đúng; đáp án không có ở body, header; log không có đáp án. */
    @Test
    void responseIsNotCacheableAndNeverLeaksTheAnswer() throws Exception {
        answers.forceNext("ZQXWVU");
        Response r = generate();

        assertThat(r.header("Cache-Control")).isEqualTo("no-store, no-cache, must-revalidate");
        assertThat(r.header("Pragma")).isEqualTo("no-cache");
        assertThat(r.header("Expires")).isEqualTo("0");
        assertThat(r.header("Content-Type")).startsWith("application/json");
        assertThat(r.body()).doesNotContain("ZQXWVU");
        assertThat(r.headers().map().toString()).doesNotContain("ZQXWVU");
        assertThat(logs.allText()).doesNotContain("ZQXWVU");
    }

    /** CAP-06: 20 lần gọi cho 20 captchaId khác nhau và 20 lần lưu riêng. */
    @Test
    void twentyCallsGiveTwentyDistinctChallenges() throws Exception {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            ids.add(JSON.readTree(generate().body()).path("data").path("captchaId").asText());
        }
        assertThat(ids).hasSize(20);
        verify(store, times(20)).save(any());
    }

    /** CAP-07: store chỉ nhận HMAC-SHA256 32 byte, không chứa đáp án plaintext; cùng đáp án khác challenge → HMAC khác. */
    @Test
    void storeHoldsOnlyHmacBoundToTheChallenge() throws Exception {
        answers.forceNext("ABCDEF", "ABCDEF");
        generate();
        generate();

        ArgumentCaptor<CaptchaChallenge> captor = ArgumentCaptor.forClass(CaptchaChallenge.class);
        verify(store, times(2)).save(captor.capture());
        List<CaptchaChallenge> saved = captor.getAllValues();
        for (CaptchaChallenge c : saved) {
            assertThat(c.answerHmac()).hasSize(32).isNotEqualTo("ABCDEF".getBytes(StandardCharsets.UTF_8));
            assertThat(new String(c.answerHmac(), StandardCharsets.ISO_8859_1)).doesNotContain("ABCDEF");
        }
        assertThat(saved.get(0).answerHmac()).as("cùng đáp án, khác challenge → khác HMAC")
                .isNotEqualTo(saved.get(1).answerHmac());
        // HMAC không so được bằng hàm băm trần: SHA-256 thường của đáp án khác HMAC đã lưu.
        byte[] plainSha = java.security.MessageDigest.getInstance("SHA-256")
                .digest("ABCDEF".getBytes(StandardCharsets.UTF_8));
        assertThat(saved.get(0).answerHmac()).isNotEqualTo(plainSha);
    }

    /** CAP-08: thiếu {@code X-Client-Message-Id} → 400 CLIENT_MESSAGE_ID_INVALID và không tạo challenge. */
    @Test
    void missingClientMessageIdIs400AndCreatesNothing() throws Exception {
        Response r = RealHttp.sendExact(port, "POST", URL, Map.of(), null);

        assertThat(r.status()).isEqualTo(400);
        assertThat(JSON.readTree(r.body()).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
        verify(store, times(0)).save(any());
    }

    /** CAP-09: body bất kỳ bị bỏ qua (không 5xx); GET không được phép (4xx, không 5xx) và không tạo challenge. */
    @Test
    void bodyIsIgnoredAndOtherMethodsAreRejected() throws Exception {
        Map<String, String> json = Map.of("Content-Type", "application/json");
        Response withBody = RealHttp.send(port, "POST", URL, json, "{\"captchaAnswer\":\"ABCDEF\",\"x\":1}");
        Response garbage = RealHttp.send(port, "POST", URL, json, "{không phải json");
        assertThat(withBody.status()).isEqualTo(200);
        assertThat(garbage.status()).isEqualTo(200);

        for (String method : new String[] {"GET", "PUT", "DELETE"}) {
            Response r = RealHttp.send(port, method, URL, Map.of(), null);
            assertThat(r.status()).as(method).isBetween(400, 499);
        }
        verify(store, times(2)).save(any());
    }

    /** CAP-22: store lỗi khi lưu → 503 SERVICE_UNAVAILABLE, không trả ảnh. */
    @Test
    void storeFailureIs503WithoutImage() throws Exception {
        doThrow(new CaptchaStoreException("giả lập")).when(store).save(any());

        Response r = generate();

        assertThat(r.status()).isEqualTo(503);
        JsonNode body = JSON.readTree(r.body());
        assertThat(body.path("error").path("code").asText()).isEqualTo("SERVICE_UNAVAILABLE");
        assertThat(body.has("data")).isFalse();
        assertThat(r.body()).doesNotContain("data:image");
    }

    /** Quét log sau nhiều lần sinh: không có đáp án, HMAC hay secret (CAP-25 phần sinh). */
    @Test
    void logsStayCleanAcrossGeneration() throws Exception {
        for (int i = 0; i < 5; i++) {
            Captcha c = CaptchaTestSupport.fetch(port, answers);
            assertThat(logs.allText()).doesNotContain(c.answer());
        }
        assertThat(logs.allText()).doesNotContainIgnoringCase("hmac");
    }
}
