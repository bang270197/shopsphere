package com.shopsphere.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.logging.CorrelationFilter;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;
import org.apache.logging.log4j.util.SortedArrayStringMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test HTTP thật (Tomcat nhúng, chuỗi bảo mật thật, Postgres 16 thật, gọi {@code 127.0.0.1}) cho ticket 0030: mã tương
 * quan ở mọi phản hồi (kể cả 401/403 của Spring Security), log truy cập, log nghiệp vụ, không lộ dữ liệu trong log (kể cả
 * khi đua DB), CORS cho hai header, metadata của {@code USER_REGISTERED}, cấu hình Log4j2.
 * <p>
 * Ánh xạ TC: 02, 04, 05, 06, 08, 12, 13, 14, 16, 17, 18, 19, 20, 22, 23, 24, 26, 27, 28, 31, 32, 33, 34, 35, 37, 38, 39,
 * 40, 41, 43, 44.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(AcceptHeaderRealHttpTest.TestWiring.class)
class CorrelationHeadersHttpTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final String FILTER_LOGGER = CorrelationFilter.class.getName();
    private static final String RID = CorrelationKeys.REQUEST_ID_HEADER;
    private static final String CID = CorrelationKeys.CLIENT_MESSAGE_ID_HEADER;
    private static final String REGISTER = "/api/v1/auth/register";
    /** Mã hợp lệ cố định dùng khi test cần so khớp giá trị chính xác. */
    private static final String GOOD = "anonymous-20261223071904105";
    private static final Map<String, String> JSON_HEADERS = Map.of("Content-Type", "application/json");

    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    private LogCapture logs;

    @BeforeEach
    void setUp() {
        wipe();
        logs = new LogCapture();
    }

    @AfterEach
    void tearDown() {
        logs.close();
        jdbc.update("update identity.roles set code='CUSTOMER', deleted_at=null, is_assignable=true "
                + "where is_system and name='Khách hàng'");
        wipe();
    }

    private void wipe() {
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
    }

    private String registerBody(String username) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("username", username);
        m.put("email", username + "@example.com");
        m.put("password", "StrongPass123");
        m.put("confirmPassword", "StrongPass123");
        m.put("fullName", "Nguyễn Văn A");
        m.put("phone", "0912345678");
        return json.writeValueAsString(m);
    }

    private Response register(String username, Map<String, String> extraHeaders, String query) throws Exception {
        Map<String, String> headers = new LinkedHashMap<>(JSON_HEADERS);
        headers.putAll(extraHeaders);
        return RealHttp.send(port, "POST", REGISTER + query, headers, registerBody(username));
    }

    /** Chờ dòng log truy cập của request có requestId này (dòng được ghi sau khi chuỗi lọc trả về, có thể sau client). */
    private LogCapture.Entry accessLine(String requestId) {
        await().atMost(Duration.ofSeconds(5)).until(() -> accessLines(requestId).size() >= 1);
        List<LogCapture.Entry> lines = accessLines(requestId);
        assertThat(lines).as("đúng một dòng log truy cập cho request " + requestId).hasSize(1);
        return lines.get(0);
    }

    private List<LogCapture.Entry> accessLines(String requestId) {
        return logs.from(FILTER_LOGGER).stream()
                .filter(e -> requestId.equals(e.context().get(CorrelationKeys.MDC_REQUEST_ID)))
                .filter(e -> e.level() == Level.INFO).toList();
    }

    // ---------- TC-04, TC-05, TC-06 ----------

    /** TC-04: mã hợp lệ → X-Request-Id (UUID) và X-Client-Message-Id echo đúng; dòng log mang cả hai. */
    @Test
    void validRequestEchoesTheClientMessageIdAndCarriesBothIdsInLogs() throws Exception {
        Response r = RealHttp.send(port, "GET", "/api/v1/_test/ok", Map.of(CID, "anonymous-20261223071904105"), null);

        assertThat(r.status()).isEqualTo(200);
        UUID.fromString(r.header(RID));
        assertThat(r.header(CID)).isEqualTo("anonymous-20261223071904105");
        LogCapture.Entry line = accessLine(r.header(RID));
        assertThat(line.context()).containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, "anonymous-20261223071904105");
    }

    /** TC-05: mã hợp lệ tới endpoint cần đăng nhập → 401 (đã qua kiểm mã), phản hồi vẫn có cả hai header, log có mã. */
    @Test
    void validIdToProtectedEndpointGets401WithBothHeaders() throws Exception {
        Response r = RealHttp.send(port, "GET", "/api/v1/anything", Map.of(CID, GOOD), null);

        assertThat(r.status()).isEqualTo(401);
        assertThat(json.readTree(r.body()).get("error").get("code").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(r.header(CID)).isEqualTo(GOOD);
        UUID.fromString(r.header(RID));
        assertThat(accessLine(r.header(RID)).context()).containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, GOOD);
    }

    /** Mã không hợp lệ qua HTTP thật: gửi đúng các header đã cho và kiểm bất biến của phản hồi 400. */
    private Response sendRejected(String method, String path, Map<String, String> headers, String body)
            throws Exception {
        Response r = RealHttp.sendExact(port, method, path, headers, body);
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.header("Content-Type")).startsWith("application/json");
        UUID.fromString(r.header(RID));
        assertThat(r.header(CID)).as("không echo X-Client-Message-Id khi bị từ chối").isNull();
        JsonNode envelope = json.readTree(r.body());
        assertThat(envelope.get("success").asBoolean()).isFalse();
        assertThat(envelope.get("error").get("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
        assertThat(envelope.get("error").get("message").asText())
                .isEqualTo(com.shopsphere.common.error.ErrorCode.CLIENT_MESSAGE_ID_INVALID.getMessage());
        assertThat(envelope.get("error").get("details")).isEmpty();
        assertThat(envelope.has("data")).isFalse();
        LogCapture.Entry access = accessLine(r.header(RID));
        assertThat(access.message()).contains("400");
        assertThat(access.context()).containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, "invalid-" + r.header(RID));
        return r;
    }

    /** TC-37: đăng ký hợp lệ nhưng KHÔNG có header → 400, không tạo user/sự kiện, mọi dòng log mang invalid-requestId. */
    @Test
    void registerWithoutTheHeaderIsRejectedAndCreatesNothing() throws Exception {
        Response r = sendRejected("POST", REGISTER, JSON_HEADERS, registerBody("customer01"));

        assertThat(jdbc.queryForObject("select count(*) from identity.users", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events", Integer.class)).isZero();
        assertThat(logs.entries()).allSatisfy(e -> assertThat(e.context())
                .containsEntry(CorrelationKeys.MDC_REQUEST_ID, r.header(RID))
                .containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, "invalid-" + r.header(RID)));
        assertThat(logs.from("com.shopsphere.identity")).as("không có nghiệp vụ").isEmpty();
        assertThat(logs.allText()).doesNotContain("customer01", "StrongPass123", "0912345678", "example.com");
        assertThat(r.body()).doesNotContain("customer01");
    }

    /** TC-38: GET /api/v1/anything không header → 400 (đứng TRƯỚC 401); có mã hợp lệ → 401. */
    @Test
    void codeCheckComesBeforeAuthentication() throws Exception {
        sendRejected("GET", "/api/v1/anything", Map.of(), null);

        Response ok = RealHttp.send(port, "GET", "/api/v1/anything", Map.of(CID, GOOD), null);
        assertThat(ok.status()).isEqualTo(401);
        assertThat(json.readTree(ok.body()).get("error").get("code").asText()).isEqualTo("UNAUTHORIZED");
    }

    /** TC-38: kể cả đường dẫn không tồn tại, method sai, hay đường dẫn đã chuẩn hóa về /api đều 400 khi thiếu mã. */
    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/_test/does-not-exist", "/api/v3/x", "/api/v1/auth/register2", "/api"})
    void missingHeaderIs400ForAnyApiPath(String path) throws Exception {
        sendRejected("GET", path, Map.of(), null);
    }

    static Stream<Arguments> wrongValues() {
        return Stream.of(
                Arguments.of("thiếu tiền tố", "-20270102030405006"),
                Arguments.of("16 chữ số", "customer01-2026122307190410"),
                Arguments.of("18 chữ số", "customer01-202612230719041055"),
                Arguments.of("thêm dấu gạch", "user-name-20261223071904105"),
                Arguments.of("tiền tố 51 ký tự", "a".repeat(51) + "-20261223071904105"),
                Arguments.of("khoảng trắng", "cust omer-20261223071904105"),
                Arguments.of("script", "<script>-20261223071904105"),
                Arguments.of("srv- cũ", "srv-abc"),
                Arguments.of("tháng 13", "customer01-20261340071904105"),
                Arguments.of("giờ 25", "customer01-20261223256104105"),
                Arguments.of("29/2 không nhuận", "customer01-20260229071904105"),
                Arguments.of("Unicode", "kháchhàng-20261223071904105"));
    }

    /** TC-06, TC-40: giá trị sai qua HTTP thật: 400, không giá trị sai trong phản hồi hay log, chuỗi nghiệp vụ không chạy. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("wrongValues")
    void wrongValueIsRejectedAndNeverEchoedOverRealHttp(String label, String value) throws Exception {
        Response r = sendRejected("POST", REGISTER, Map.of("Content-Type", "application/json", CID, value),
                registerBody("customer01"));

        assertThat(r.body()).doesNotContain(value);
        assertThat(logs.allText()).doesNotContain(value).doesNotContain("customer01");
        assertThat(logs.from(FILTER_LOGGER)).filteredOn(e -> e.level() == Level.WARN).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.users", Integer.class)).isZero();
    }

    /** TC-08: hai header cùng tên (cả hai hợp lệ) qua HTTP thật → 400; một cảnh báo nêu "nhiều header". */
    @Test
    void twoHeadersOverRealHttpAreRejected() throws Exception {
        java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder()
                .proxy(java.net.http.HttpClient.Builder.NO_PROXY).build();
        java.net.http.HttpRequest request = java.net.http.HttpRequest
                .newBuilder(java.net.URI.create("http://127.0.0.1:" + port + "/api/v1/_test/ok"))
                .header(CID, "first-20261223071904105").header(CID, "second-20261223071904105").build();

        java.net.http.HttpResponse<String> response = client.send(request,
                java.net.http.HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue(CID)).isEmpty();
        String rid = response.headers().firstValue(RID).orElseThrow();
        assertThat(accessLine(rid).context()).containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, "invalid-" + rid);
        assertThat(logs.from(FILTER_LOGGER)).filteredOn(e -> e.level() == Level.WARN).hasSize(1)
                .allSatisfy(e -> assertThat(e.message()).contains("2 header"));
        assertThat(logs.allText()).doesNotContain("first-2026", "second-2026").doesNotContain(response.body());
    }

    /** TC-31: tiền tố {@code srv}, {@code system}, {@code invalid} là username hợp lệ nên được nhận; không có tiền tố dành riêng. */
    @ParameterizedTest
    @ValueSource(strings = {"srv-20261223071904105", "system-20261223071904105", "invalid-20261223071904105"})
    void formerReservedPrefixesAreJustValidUsernames(String value) throws Exception {
        Response r = RealHttp.send(port, "GET", "/api/v1/_test/ok", Map.of(CID, value), null);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header(CID)).isEqualTo(value);
        assertThat(accessLine(r.header(RID)).context()).containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, value);
    }

    /** TC-41: năm ở hai đầu bộ phân tích (0001, 9999) hợp lệ theo lịch nên được nhận, không 500, không kiểm độ lệch đồng hồ. */
    @ParameterizedTest
    @ValueSource(strings = {"customer01-00010101000000000", "customer01-99991231235959999",
            "customer01-20240229235959999"})
    void extremeButCalendarValidTimesAreAccepted(String value) throws Exception {
        Response r = RealHttp.send(port, "GET", "/api/v1/_test/ok", Map.of(CID, value), null);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header(CID)).isEqualTo(value);
    }

    /** TC-39: /actuator/health không cần mã (200, không echo, dòng log không có mã); preflight CORS không cần mã. */
    @Test
    void actuatorAndPreflightDoNotRequireTheHeader() throws Exception {
        try (LogCapture debug = new LogCapture(Level.DEBUG)) {
            Response health = RealHttp.send(port, "GET", "/actuator/health", Map.of(), null);

            assertThat(health.status()).isEqualTo(200);
            assertThat(health.header(CID)).isNull();
            await().atMost(Duration.ofSeconds(5)).until(() -> debug.from(FILTER_LOGGER).stream()
                    .anyMatch(e -> health.header(RID).equals(e.context().get(CorrelationKeys.MDC_REQUEST_ID))));
            assertThat(debug.from(FILTER_LOGGER)).filteredOn(
                    e -> health.header(RID).equals(e.context().get(CorrelationKeys.MDC_REQUEST_ID)))
                    .allSatisfy(e -> assertThat(e.context()).doesNotContainKey(CorrelationKeys.MDC_CLIENT_MESSAGE_ID));
        }
        Response preflight = RealHttp.send(port, "OPTIONS", REGISTER, Map.of("Origin", "http://localhost:3000",
                "Access-Control-Request-Method", "POST", "Access-Control-Request-Headers", "x-client-message-id"), null);
        assertThat(preflight.status()).isIn(200, 204);
        assertThat(preflight.header("Access-Control-Allow-Headers").toLowerCase()).contains("x-client-message-id");
    }

    /** TC-34: hai mã chỉ khác chữ số cuối; tìm đúng mã thứ nhất (khớp cả ngoặc vuông) không lẫn request thứ hai. */
    @Test
    void searchByOneIdNeverReturnsTheLinesOfASimilarId() throws Exception {
        Response first = RealHttp.send(port, "GET", "/api/v1/anything", Map.of(CID, "customer01-20261223071904105"), null);
        Response second = RealHttp.send(port, "GET", "/api/v1/anything", Map.of(CID, "customer01-20261223071904106"), null);
        accessLine(first.header(RID));
        accessLine(second.header(RID));

        List<LogCapture.Entry> found = logs.entries().stream()
                .filter(e -> "customer01-20261223071904105".equals(e.context().get(CorrelationKeys.MDC_CLIENT_MESSAGE_ID)))
                .toList();

        assertThat(found).isNotEmpty().allSatisfy(e -> assertThat(e.context())
                .containsEntry(CorrelationKeys.MDC_REQUEST_ID, first.header(RID)));
    }

    /** TC-35: cùng clientMessageId hai lần gọi → cùng mã, hai requestId khác nhau; tìm theo mã ra cả hai. */
    @Test
    void retryWithTheSameClientMessageIdKeepsDistinctRequestIds() throws Exception {
        Response first = RealHttp.send(port, "GET", "/api/v1/_test/ok", Map.of(CID, "retry-20261223071904105"), null);
        Response second = RealHttp.send(port, "GET", "/api/v1/_test/ok", Map.of(CID, "retry-20261223071904105"), null);

        assertThat(first.header(CID)).isEqualTo("retry-20261223071904105").isEqualTo(second.header(CID));
        assertThat(first.header(RID)).isNotEqualTo(second.header(RID));
        accessLine(first.header(RID));
        accessLine(second.header(RID));
        assertThat(logs.entries()).filteredOn(e -> "retry-20261223071904105".equals(e.context().get(CorrelationKeys.MDC_CLIENT_MESSAGE_ID)))
                .extracting(e -> e.context().get(CorrelationKeys.MDC_REQUEST_ID))
                .containsExactlyInAnyOrder(first.header(RID), second.header(RID));
    }

    /**
     * TC-32, TC-34: chuỗi request (thành công, 400 validation, 400 mã sai/thiếu, 401, 404, 405, 409, 500, song song) rồi
     * quét TOÀN BỘ log: không dòng nào thuộc request mà thiếu clientMessageId; mỗi dòng của một request cùng một cặp mã
     * (mã client, hoặc invalid-requestId cho request bị từ chối); log của GlobalExceptionHandler,
     * AuthRegistrationService, RegistrationWriter và cảnh báo của bộ lọc đều có mã; tìm theo mã ra đủ và chỉ dòng của
     * request đó.
     */
    @Test
    void everyLogLineOfEveryRequestCarriesTheCorrelationPair() throws Exception {
        List<Response> responses = new ArrayList<>();
        responses.add(register("sweep01", Map.of(CID, "reg-20261223071904105"), ""));
        responses.add(register("sweep02", Map.of(CID, "anonymous-20261223071904106"), ""));
        responses.add(RealHttp.send(port, "POST", REGISTER, JSON_HEADERS, "{\"username\":\"\"}")); // 400 validation
        responses.add(RealHttp.get(port, "/api/v1/anything")); // 401
        responses.add(RealHttp.get(port, "/api/v1/_test/does-not-exist")); // 404
        responses.add(RealHttp.send(port, "POST", "/api/v1/_test/ok", JSON_HEADERS, "{}")); // 405
        responses.add(register("sweep01", Map.of(CID, "dup-20261223071904107"), "")); // 409 từ service
        responses.add(RealHttp.get(port, "/api/v1/_test/domain-error")); // 409 từ handler
        responses.add(RealHttp.get(port, "/api/v1/_test/boom")); // 500
        responses.add(RealHttp.sendExact(port, "GET", "/api/v1/_test/ok", Map.of(CID, "has space"), null)); // 400 sai
        responses.add(RealHttp.sendExact(port, "GET", "/api/v1/_test/ok", Map.of(), null)); // 400 thiếu
        responses.add(RealHttp.sendExact(port, "POST", REGISTER, JSON_HEADERS, registerBody("sweep09"))); // 400 thiếu
        jdbc.update("update identity.roles set deleted_at = now() where is_system and name='Khách hàng'");
        responses.add(register("sweep03", Map.of(CID, "err500-20261223071904108"), "")); // 500 + ERROR kèm stack
        jdbc.update("update identity.roles set deleted_at = null where is_system and name='Khách hàng'");
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<Response>> futures = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                int idx = i;
                futures.add(pool.submit(() -> idx % 2 == 0
                        ? RealHttp.send(port, "GET", "/api/v1/_test/ok", Map.of(CID, "par" + idx + "-20261223071904105"), null)
                        : RealHttp.sendExact(port, "GET", "/api/v1/_test/ok", Map.of(), null)));
            }
            for (Future<Response> f : futures) {
                responses.add(f.get());
            }
        } finally {
            pool.shutdownNow();
        }
        for (Response r : responses) {
            accessLine(r.header(RID));
        }

        // Dòng của com.shopsphere (khởi động đã xong) đều nằm trong request và có đủ cặp mã; ngoài ra mã đi cùng nhau.
        assertThat(logs.entries()).allSatisfy(e -> {
            String rid = e.context().get(CorrelationKeys.MDC_REQUEST_ID);
            String cid = e.context().get(CorrelationKeys.MDC_CLIENT_MESSAGE_ID);
            if (e.logger() != null && e.logger().startsWith("com.shopsphere")) {
                assertThat(rid).as("dòng %s thiếu requestId", e.text()).isNotBlank();
            }
            if (rid != null) {
                assertThat(cid).as("dòng %s thiếu clientMessageId", e.text()).isNotBlank();
            }
            assertThat(cid != null).as("requestId và clientMessageId luôn đi cùng nhau: " + e.text())
                    .isEqualTo(rid != null);
        });
        // Mỗi requestId ứng với đúng một clientMessageId: giá trị echo ở header, hoặc invalid-requestId khi bị từ chối.
        for (Response r : responses) {
            String rid = r.header(RID);
            String expected = r.header(CID) != null ? r.header(CID) : "invalid-" + rid;
            assertThat(logs.entries().stream().filter(e -> rid.equals(e.context().get(CorrelationKeys.MDC_REQUEST_ID)))
                    .map(e -> e.context().get(CorrelationKeys.MDC_CLIENT_MESSAGE_ID)).distinct().toList())
                    .as("cặp mã của request %s", rid).containsExactly(expected);
        }
        // Có đủ cả hai loại request, và các nguồn log chính đều có mặt và đều có mã.
        assertThat(responses).anyMatch(r -> r.header(CID) == null).anyMatch(r -> r.header(CID) != null);
        assertThat(logs.from("com.shopsphere.common.error")).isNotEmpty();
        assertThat(logs.from("com.shopsphere.identity.service.AuthRegistrationService")).isNotEmpty();
        assertThat(logs.from(FILTER_LOGGER).stream().filter(e -> e.level() == Level.WARN)).isNotEmpty();
        assertThat(logs.entries()).anySatisfy(e -> assertThat(e.level()).isEqualTo(Level.ERROR));
        // Request bị từ chối chỉ có cảnh báo của bộ lọc và dòng truy cập (không có log nghiệp vụ).
        for (Response r : responses.stream().filter(r -> r.header(CID) == null).toList()) {
            assertThat(logs.entries().stream().filter(e -> r.header(RID).equals(e.context().get(CorrelationKeys.MDC_REQUEST_ID)))
                    .map(LogCapture.Entry::logger).distinct().toList()).containsExactly(FILTER_LOGGER);
        }
        // TC-34: tìm theo reg-... ra đủ dòng của đúng request đó (truy cập + nghiệp vụ), không lẫn request khác.
        String regRid = responses.get(0).header(RID);
        List<LogCapture.Entry> byClientId = logs.entries().stream()
                .filter(e -> "reg-20261223071904105".equals(e.context().get(CorrelationKeys.MDC_CLIENT_MESSAGE_ID))).toList();
        assertThat(byClientId).hasSizeGreaterThanOrEqualTo(2)
                .allSatisfy(e -> assertThat(e.context()).containsEntry(CorrelationKeys.MDC_REQUEST_ID, regRid));
        assertThat(byClientId).extracting(LogCapture.Entry::logger).contains(FILTER_LOGGER,
                "com.shopsphere.identity.service.AuthRegistrationService");
        // Không giá trị sai nào xuất hiện trong log (TC-40).
        assertThat(logs.allText()).doesNotContain("has space");
    }

    // ---------- TC-12, TC-14, TC-26 ----------

    /** Một tình huống lỗi: tên, method, path, đăng nhập giả, content type, body, status, mã lỗi. */
    record Case(String name, String method, String path, boolean login, String contentType, String body, int status,
            String code) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Arguments> errorCases() {
        List<Case> cases = List.of(
                new Case("200", "GET", "/api/v1/_test/ok", false, null, null, 200, null),
                new Case("400 validation", "POST", "/api/v1/_test/validated", false, "application/json",
                        "{\"name\":\"\",\"password\":\"x\"}", 400, "VALIDATION_ERROR"),
                new Case("400 JSON sai", "POST", "/api/v1/_test/validated", false, "application/json", "{nope", 400,
                        "VALIDATION_ERROR"),
                new Case("401 chưa đăng nhập (chuỗi bảo mật)", "GET", "/api/v1/anything", false, null, null, 401,
                        "UNAUTHORIZED"),
                new Case("403 bị chặn (chuỗi bảo mật)", "GET", "/api/v1/anything", true, null, null, 403, "FORBIDDEN"),
                new Case("404", "GET", "/api/v1/_test/does-not-exist", false, null, null, 404, "NOT_FOUND"),
                new Case("405", "POST", "/api/v1/_test/ok", false, "application/json", "{}", 405,
                        "METHOD_NOT_ALLOWED"),
                new Case("409", "GET", "/api/v1/_test/domain-error", false, null, null, 409,
                        "USERNAME_ALREADY_EXISTS"),
                new Case("415", "POST", "/api/v1/_test/validated", false, "text/plain", "hi", 415,
                        "UNSUPPORTED_MEDIA_TYPE"),
                new Case("500", "GET", "/api/v1/_test/boom", false, null, null, 500, "INTERNAL_SERVER_ERROR"));
        List<String> accepts = java.util.Arrays.asList(null, "application/xml", "text/plain", "garbage");
        List<Arguments> all = new ArrayList<>();
        for (Case c : cases) {
            for (String accept : accepts) {
                all.add(Arguments.of(c, accept));
            }
        }
        return all.stream();
    }

    /**
     * TC-12, TC-14, TC-26: mọi phản hồi (kể cả 401/403 của Spring Security, với mọi {@code Accept}) có X-Request-Id và
     * echo X-Client-Message-Id, body vẫn đúng dạng bao, và có đúng một dòng log truy cập mang đúng status.
     */
    @ParameterizedTest(name = "{0} / Accept={1}")
    @MethodSource("errorCases")
    void everyResponseCarriesCorrelationHeadersAndExactlyOneAccessLine(Case c, String accept) throws Exception {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(CID, GOOD);
        if (accept != null) {
            headers.put("Accept", accept);
        }
        if (c.login()) {
            headers.put(AcceptHeaderRealHttpTest.AUTH_HEADER, "1");
        }
        if (c.contentType() != null) {
            headers.put("Content-Type", c.contentType());
        }

        Response r = RealHttp.send(port, c.method(), c.path(), headers, c.body());

        assertThat(r.status()).isEqualTo(c.status());
        UUID.fromString(r.header(RID));
        assertThat(r.header(CID)).isEqualTo(GOOD);
        JsonNode body = json.readTree(r.body());
        assertThat(body.get("success").asBoolean()).isEqualTo(c.code() == null);
        if (c.code() != null) {
            assertThat(body.get("error").get("code").asText()).isEqualTo(c.code());
        }
        assertThat(body.has("requestId")).as("mã tương quan không vào body").isFalse();
        assertThat(accessLine(r.header(RID)).message()).contains("" + c.status());
    }

    /** TC-26: KHÔNG kèm mã, với mọi Accept (xml, text/plain, rác) → vẫn 400 dạng bao JSON. */
    @ParameterizedTest
    @ValueSource(strings = {"application/xml", "text/plain", "garbage", "*/*"})
    void missingIdWithAnyAcceptStillGetsAJsonEnvelope(String accept) throws Exception {
        sendRejected("GET", "/api/v1/_test/ok", Map.of("Accept", accept), null);
    }

    // ---------- TC-13, TC-16, TC-17, TC-18, TC-19 ----------

    private static final List<String> FORBIDDEN_IN_LOGS = List.of("customer01", "customer01@example.com", "0912345678",
            "Nguyễn Văn A", "StrongPass123", "$2a$", "secret");

    /** TC-13, TC-16, TC-19: đăng ký thành công kèm query: một dòng truy cập (không query), một dòng nghiệp vụ chỉ userId. */
    @Test
    void registrationLogsAccessLineAndBusinessLineWithoutPersonalData() throws Exception {
        Response r = register("customer01", Map.of(CID, GOOD, "User-Agent", "JUnit/5"), "?x=secret");

        assertThat(r.status()).isEqualTo(201);
        String requestId = r.header(RID);
        LogCapture.Entry access = accessLine(requestId);
        assertThat(access.message()).contains("POST", REGISTER, "201").containsPattern("\\d+ ms")
                .doesNotContain("secret");
        assertThat(access.context()).containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, GOOD);
        String userId = json.readTree(r.body()).get("data").get("id").asText();
        List<LogCapture.Entry> business = logs.from("com.shopsphere.identity").stream()
                .filter(e -> e.level() == Level.INFO).toList();
        assertThat(business).hasSize(1);
        assertThat(business.get(0).message()).contains("userId=" + userId);
        assertThat(business.get(0).context()).containsEntry(CorrelationKeys.MDC_REQUEST_ID, requestId)
                .containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, GOOD);
        assertThat(logs.entries()).noneMatch(e -> e.level().isMoreSpecificThan(Level.WARN));
        assertThat(logs.allText()).doesNotContain(FORBIDDEN_IN_LOGS.toArray(String[]::new));
    }

    /** TC-17: lỗi 400 (chỉ tên trường) và 409 (chỉ mã lỗi) ở mức WARN, không có giá trị người dùng đã nhập. */
    @Test
    void businessErrorsAreWarningsWithoutUserValues() throws Exception {
        register("customer01", Map.of(), "");
        logs.entries().clear();

        Response duplicate = register("customer01", Map.of(CID, "reg-20261223071904109"), "");
        Map<String, Object> bad = new LinkedHashMap<>(json.readValue(registerBody("customer02"), Map.class));
        bad.put("username", "cu");
        bad.put("phone", "123");
        Response invalid = RealHttp.send(port, "POST", REGISTER, JSON_HEADERS, json.writeValueAsString(bad));

        assertThat(duplicate.status()).isEqualTo(409);
        assertThat(invalid.status()).isEqualTo(400);
        accessLine(duplicate.header(RID));
        accessLine(invalid.header(RID));
        List<LogCapture.Entry> warns = logs.from("com.shopsphere.common.error");
        assertThat(warns).hasSize(2).allSatisfy(e -> assertThat(e.level()).isEqualTo(Level.WARN));
        assertThat(warns).anySatisfy(e -> assertThat(e.message()).contains("USERNAME_ALREADY_EXISTS", "409"));
        assertThat(warns).anySatisfy(e -> assertThat(e.message()).contains("username", "phone"));
        assertThat(logs.allText()).doesNotContain("customer01", "customer02", "StrongPass123", "example.com");
    }

    /** TC-18: lỗi bất ngờ (role CUSTOMER bị xóa mềm) → một ERROR kèm stack, hai mã có trên dòng ERROR, 500 không lộ. */
    @Test
    void unexpectedErrorLogsOneErrorWithStackAndCorrelationIds() throws Exception {
        jdbc.update("update identity.roles set deleted_at = now() where is_system and name='Khách hàng'");

        Response r = register("customer01", Map.of(CID, "reg500-20261223071904110"), "");

        assertThat(r.status()).isEqualTo(500);
        assertThat(r.body()).doesNotContain("CUSTOMER", "Exception", "at com.shopsphere");
        accessLine(r.header(RID));
        List<LogCapture.Entry> errors = logs.entries().stream().filter(e -> e.level() == Level.ERROR).toList();
        assertThat(errors).hasSize(1);
        assertThat(errors.get(0).context()).containsEntry(CorrelationKeys.MDC_REQUEST_ID, r.header(RID))
                .containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, "reg500-20261223071904110");
    }

    // ---------- TC-20: đua DB ----------

    /** TC-20: 10 request song song cùng username: 1x201 + 9x409 như cũ, và log KHÔNG chứa username, email, "Detail: Key". */
    @Test
    void parallelRegistrationsOfTheSameUsernameLeakNothingInLogs() throws Exception {
        int n = 10;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Response>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int idx = i;
                Callable<Response> task = () -> {
                    start.await();
                    return register("race_user", Map.of(CID, "race" + idx + "-20261223071904105"), "");
                };
                futures.add(pool.submit(task));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Response> f : futures) {
                statuses.add(f.get().status());
            }

            assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(1);
            assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(n - 1);
        } finally {
            pool.shutdownNow();
        }

        await().atMost(Duration.ofSeconds(5))
                .until(() -> logs.from(FILTER_LOGGER).stream().filter(e -> e.level() == Level.INFO).count() >= n);
        assertThat(logs.from("org.hibernate")).as("SqlExceptionHelper và Hibernate không ghi gì").isEmpty();
        assertThat(logs.allText()).doesNotContain("race_user", "Detail: Key", "duplicate key")
                .doesNotContain("StrongPass123", "0912345678", "example.com", "$2a$");
        assertThat(logs.entries()).noneMatch(e -> e.level() == Level.ERROR);
    }

    // ---------- TC-22: CORS ----------

    /** TC-22: preflight từ origin được phép cho X-Client-Message-Id; origin lạ bị từ chối. */
    @Test
    void preflightAllowsTheClientMessageIdHeaderOnlyForAllowedOrigins() throws Exception {
        Map<String, String> allowed = Map.of("Origin", "http://localhost:3000", "Access-Control-Request-Method", "POST",
                "Access-Control-Request-Headers", "x-client-message-id,content-type");
        Response ok = RealHttp.send(port, "OPTIONS", REGISTER, allowed, null);

        assertThat(ok.status()).isIn(200, 204);
        assertThat(ok.header("Access-Control-Allow-Origin")).isEqualTo("http://localhost:3000");
        assertThat(ok.header("Access-Control-Allow-Headers").toLowerCase()).contains("x-client-message-id");

        Response foreign = RealHttp.send(port, "OPTIONS", REGISTER, Map.of("Origin", "http://evil.example",
                "Access-Control-Request-Method", "POST", "Access-Control-Request-Headers", "x-client-message-id"), null);
        assertThat(foreign.status()).isEqualTo(403);
        assertThat(foreign.header("Access-Control-Allow-Origin")).isNull();
    }

    /** TC-22: phản hồi thật cho phép client đọc hai header tương quan. */
    @Test
    void actualResponsesExposeTheCorrelationHeaders() throws Exception {
        Map<String, String> headers = new LinkedHashMap<>(JSON_HEADERS);
        headers.put("Origin", "http://localhost:3000");
        headers.put(CID, GOOD);
        Response r = RealHttp.send(port, "POST", REGISTER, headers, "{}"); // 400 cũng phải có header CORS

        assertThat(r.header("Access-Control-Expose-Headers")).contains(RID, CID);
    }

    /** TC-43: origin được phép quên/sai mã → 400 dạng bao CÓ header CORS để trình duyệt đọc được lỗi (HTTP thật). */
    @ParameterizedTest
    @ValueSource(strings = {"", "bad-value", "customer01-2026122307190410"})
    void rejectionForAnAllowedOriginIsReadableByTheBrowser(String value) throws Exception {
        Map<String, String> headers = new LinkedHashMap<>(JSON_HEADERS);
        headers.put("Origin", "http://localhost:3000");
        if (!value.isEmpty()) {
            headers.put(CID, value);
        }
        Response r = sendRejected("POST", REGISTER, headers, registerBody("customer01"));

        assertThat(r.header("Access-Control-Allow-Origin")).isEqualTo("http://localhost:3000");
        assertThat(r.headers().allValues("Vary")).contains("Origin");
        assertThat(r.header("Access-Control-Expose-Headers")).contains(RID, CID);
    }

    /** TC-44: origin lạ → 400 dạng bao (không bị đè thành 403) và không có header CORS; không Origin → như cũ. */
    @Test
    void rejectionForAForeignOrMissingOriginHasNoCorsHeaders() throws Exception {
        Map<String, String> foreign = new LinkedHashMap<>(JSON_HEADERS);
        foreign.put("Origin", "http://evil.example");
        Response r = sendRejected("POST", REGISTER, foreign, registerBody("customer01"));
        assertThat(r.header("Access-Control-Allow-Origin")).isNull();
        assertThat(r.header("Access-Control-Expose-Headers")).isNull();

        Response none = sendRejected("POST", REGISTER, JSON_HEADERS, registerBody("customer01"));
        assertThat(none.header("Access-Control-Allow-Origin")).isNull();
        assertThat(none.header("Access-Control-Expose-Headers")).isNull();
        assertThat(none.header("Vary")).isNull();
    }

    // ---------- TC-23, TC-24: metadata ----------

    private JsonNode registeredMetadata() throws Exception {
        String metadata = jdbc.queryForObject(
                "select metadata::text from identity.user_security_events where event_type = 'USER_REGISTERED'",
                String.class);
        return json.readTree(metadata);
    }

    /** TC-23: đăng ký kèm mã hợp lệ → metadata đúng {role, clientMessageId}, không có requestId; header phản hồi echo cùng mã. */
    @Test
    void registeredEventMetadataHasTheClientMessageId() throws Exception {
        Response r = register("customer01", Map.of(CID, GOOD), "");

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.header(CID)).isEqualTo(GOOD);
        JsonNode metadata = registeredMetadata();
        assertThat(metadata.get("role").asText()).isEqualTo("CUSTOMER");
        assertThat(metadata.get("clientMessageId").asText()).isEqualTo(GOOD);
        assertThat(metadata.has("requestId")).isFalse();
        assertThat(metadata.size()).isEqualTo(2);
    }

    /** TC-24: mã sai hoặc thiếu → 400, KHÔNG có user và KHÔNG có sự kiện nào được tạo. */
    @ParameterizedTest
    @ValueSource(strings = {"", "has space", "a,b", "SRV-forged", "-20261223071904105"})
    void wrongOrMissingIdCreatesNeitherUserNorEvent(String value) throws Exception {
        Map<String, String> headers = new LinkedHashMap<>(JSON_HEADERS);
        if (!value.isEmpty()) {
            headers.put(CID, value);
        }

        sendRejected("POST", REGISTER, headers, registerBody("customer01"));

        assertThat(jdbc.queryForObject("select count(*) from identity.users", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events", Integer.class)).isZero();
    }

    // ---------- TC-27 ----------

    /** TC-27: User-Agent dài (5000 ký tự) không làm hỏng bộ lọc; audit cắt còn 500. */
    @Test
    void longUserAgentDoesNotBreakTheFilter() throws Exception {
        Response r = register("customer01", Map.of("User-Agent", "u".repeat(5000)), "");

        assertThat(r.status()).isEqualTo(201);
        UUID.fromString(r.header(RID));
        assertThat(accessLine(r.header(RID)).message()).hasSizeLessThan(400);
    }

    // ---------- TC-02, TC-28: cấu hình Log4j2 ----------

    /** TC-02: mẫu dòng log: thời gian UTC ISO-8601 có Z, mức, requestId, clientMessageId, logger, thông điệp. */
    @Test
    void consolePatternRendersUtcTimeAndBothCorrelationIds() {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        Configuration config = context.getConfiguration();
        var layout = config.getAppenders().values().stream().filter(a -> a.getLayout() != null)
                .map(org.apache.logging.log4j.core.Appender::getLayout).findFirst().orElseThrow();
        Log4jLogEvent event = Log4jLogEvent.newBuilder().setLoggerName("com.shopsphere.demo").setLevel(Level.INFO)
                .setMessage(new SimpleMessage("xin chào\r\nFAKE LINE")).setTimeMillis(1766456789123L)
                .setContextData(new SortedArrayStringMap(Map.of("requestId", "11111111-2222-3333-4444-555555555555",
                        "clientMessageId", "reg-001")))
                .build();

        String line = new String(layout.toByteArray(event));

        assertThat(line).startsWith(java.time.Instant.ofEpochMilli(1766456789123L) + " ")
                .contains("INFO", "[11111111-2222-3333-4444-555555555555]", "[reg-001]", "com.shopsphere.demo")
                .contains("xin chào");
        assertThat(line.strip()).as("CR/LF trong thông điệp bị mã hóa, không tạo dòng giả").doesNotContain("\n");
    }

    /** TC-33: dòng ngoài request (MDC trống: khởi động, luồng nền chưa truyền MDC) hiển thị requestId "-" và clientMessageId "system". */
    @Test
    void linesWithoutMdcShowDefaults() {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        var layout = context.getConfiguration().getAppenders().values().stream().filter(a -> a.getLayout() != null)
                .map(org.apache.logging.log4j.core.Appender::getLayout).findFirst().orElseThrow();
        Log4jLogEvent noContext = Log4jLogEvent.newBuilder().setLoggerName("com.shopsphere.Boot").setLevel(Level.INFO)
                .setMessage(new SimpleMessage("Started")).setTimeMillis(1766456789123L).build();
        Log4jLogEvent partial = Log4jLogEvent.newBuilder().setLoggerName("com.shopsphere.Boot").setLevel(Level.INFO)
                .setMessage(new SimpleMessage("Started")).setTimeMillis(1766456789123L)
                .setContextData(new SortedArrayStringMap(Map.of("requestId", "11111111-2222-3333-4444-555555555555")))
                .build();

        assertThat(new String(layout.toByteArray(noContext))).contains(" [-] [system] com.shopsphere.Boot - Started")
                .doesNotContain("[]");
        assertThat(new String(layout.toByteArray(partial))).contains("[11111111-2222-3333-4444-555555555555] [system] ");
    }

    /** TC-02, TC-28: mức log mặc định: com.shopsphere INFO, còn lại WARN, SqlExceptionHelper tắt. */
    @Test
    void defaultLevelsAndTheSqlExceptionHelperIsOff() {
        assertThat(LogManager.getLogger("com.shopsphere.demo").getLevel()).isEqualTo(Level.INFO);
        assertThat(LogManager.getLogger("org.springframework.web").getLevel()).isEqualTo(Level.WARN);
        assertThat(LogManager.getLogger("org.hibernate.engine.jdbc.spi.SqlExceptionHelper").getLevel())
                .isEqualTo(Level.OFF);
        assertThat(LogManager.getLogger("org.hibernate.SQL").isDebugEnabled()).isFalse();
    }
}
