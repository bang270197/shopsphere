package com.shopsphere.common.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.shopsphere.common.api.ApiResponseFactory;
import com.shopsphere.common.api.InstantMillisSerializer;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.support.LogCapture;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Unit test {@link CorrelationFilter} (ticket 0030, Phase 3): {@code clientMessageId} bắt buộc với {@code /api/**},
 * định dạng và ngày giờ theo lịch, 400 {@code CLIENT_MESSAGE_ID_INVALID} dạng bao không chạy chuỗi lọc, không in giá
 * trị sai, header phản hồi, MDC không rò rỉ, log truy cập và cảnh báo. Ánh xạ TC: 04, 06, 07, 08, 09, 10, 11, 13, 14,
 * 15, 28, 31, 32, 33, 35, 37, 38, 39, 40, 41, 43, 44.
 */
class CorrelationFilterTest {

    private static final String FILTER_LOGGER = CorrelationFilter.class.getName();
    private static final String CID = CorrelationKeys.CLIENT_MESSAGE_ID_HEADER;
    private static final String RID = CorrelationKeys.REQUEST_ID_HEADER;
    private static final String VALID = "customer01-20261223071904105";
    private static final Instant NOW = Instant.parse("2026-12-23T03:04:05.678Z");

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new SimpleModule().addSerializer(new InstantMillisSerializer()));
    /** Nguồn CORS giống {@code SecurityConfig}: chỉ {@code http://localhost:3000}, hai header tương quan được lộ. */
    private final UrlBasedCorsConfigurationSource cors = corsSource(false);
    private final CorrelationFilter filter = new CorrelationFilter(mapper,
            new ApiResponseFactory(Clock.fixed(NOW, ZoneOffset.UTC)), cors);
    private LogCapture logs;

    @BeforeEach
    void capture() {
        ThreadContext.clearMap();
        logs = new LogCapture();
    }

    @AfterEach
    void release() {
        logs.close();
        ThreadContext.clearMap();
    }

    /** Những gì chuỗi lọc nhìn thấy bên trong request (null nếu chuỗi lọc không được chạy). */
    private record Seen(String requestId, String clientMessageId, String responseRequestId,
            String responseClientMessageId, Object attribute) {
    }

    /** Chạy filter với một request, trả những gì chain thấy (null nếu chain không chạy); chain đặt status cho trước. */
    private Seen run(MockHttpServletRequest request, MockHttpServletResponse response, int status) throws Exception {
        AtomicReference<Seen> seen = new AtomicReference<>();
        FilterChain chain = (req, res) -> {
            MockHttpServletResponse r = (MockHttpServletResponse) res;
            seen.set(new Seen(ThreadContext.get(CorrelationKeys.MDC_REQUEST_ID),
                    ThreadContext.get(CorrelationKeys.MDC_CLIENT_MESSAGE_ID), r.getHeader(RID), r.getHeader(CID),
                    req.getAttribute(CorrelationKeys.CLIENT_MESSAGE_ID_ATTRIBUTE)));
            r.setStatus(status);
        };
        filter.doFilter(request, response, chain);
        return seen.get();
    }

    private static MockHttpServletRequest request(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRequestURI(uri);
        return request;
    }

    /** Request vào {@code /api/v1/x} kèm đúng một giá trị {@code X-Client-Message-Id} (null: không gửi header). */
    private static MockHttpServletRequest api(String value) {
        MockHttpServletRequest request = request("GET", "/api/v1/x");
        if (value != null) {
            request.addHeader(CID, value);
        }
        return request;
    }

    private static List<LogCapture.Entry> warns(LogCapture logs) {
        return logs.from(FILTER_LOGGER).stream().filter(e -> e.level() == Level.WARN).toList();
    }

    // ---------- Hợp lệ: TC-04, TC-07, TC-31, TC-41 ----------

    /** TC-04: mã hợp lệ → requestId UUID do server sinh, header phản hồi echo đúng mã, MDC và attribute cùng giá trị. */
    @Test
    void validRequestGetsServerRequestIdAndEchoesTheClientMessageId() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        Seen seen = run(api("anonymous-20261223071904105"), response, 200);

        String requestId = response.getHeader(RID);
        assertThat(UUID.fromString(requestId)).isNotNull();
        assertThat(seen.requestId()).isEqualTo(requestId);
        assertThat(seen.clientMessageId()).isEqualTo("anonymous-20261223071904105");
        assertThat(response.getHeader(CID)).isEqualTo("anonymous-20261223071904105");
        assertThat(seen.attribute()).isEqualTo("anonymous-20261223071904105");
        assertThat(warns(logs)).isEmpty();
    }

    /** TC-04: mỗi request nhận một requestId khác nhau. */
    @Test
    void eachRequestGetsADistinctRequestId() throws Exception {
        MockHttpServletResponse first = new MockHttpServletResponse();
        MockHttpServletResponse second = new MockHttpServletResponse();
        run(api(VALID), first, 200);
        run(api(VALID), second, 200);

        assertThat(first.getHeader(RID)).isNotEqualTo(second.getHeader(RID));
    }

    static Stream<String> boundaryValidValues() {
        return Stream.of(
                "a-20261223071904105", // tiền tố 1 ký tự
                "a".repeat(50) + "-20261223071904105", // tiền tố 50 ký tự
                "anonymous-20261223071904105",
                "a_b.c-20261223071904105", // _ và .
                "AbCdEf-20261223071904105", // hoa/thường lẫn lộn
                "customer01-20261223235959999", // cuối ngày
                "customer01-20261223000000000", // đầu ngày
                "customer01-20240229235959999", // 29/2 năm nhuận
                "x-00010101000000000", // biên dưới của bộ phân tích: năm 0001
                "x-00000101000000000", // năm 0000 (1 TCN theo lịch ISO tiên đề) vẫn hợp lệ
                "x-99991231235959999", // biên trên: năm 9999
                "srv-20261223071904105", // tiền tố cũ của Phase 2 giờ chỉ là một username hợp lệ
                "system-20261223071904105",
                "invalid-20261223071904105");
    }

    /** TC-07, TC-31, TC-41: các biên hợp lệ được nhận, echo đúng, không có cảnh báo. */
    @ParameterizedTest
    @MethodSource("boundaryValidValues")
    void boundaryValidValuesAreAccepted(String value) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        Seen seen = run(api(value), response, 200);

        assertThat(seen).isNotNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader(CID)).isEqualTo(value);
        assertThat(seen.clientMessageId()).isEqualTo(value);
        assertThat(warns(logs)).isEmpty();
    }

    // ---------- Thiếu / sai: TC-06, TC-37, TC-40 ----------

    /** Chạy một request bị từ chối và kiểm mọi bất biến chung của phản hồi 400; trả JSON body. */
    private JsonNode assertRejected(MockHttpServletRequest request, MockHttpServletResponse response) throws Exception {
        AtomicBoolean chainRan = new AtomicBoolean();
        filter.doFilter(request, response, (req, res) -> chainRan.set(true));

        assertThat(chainRan).as("chuỗi lọc còn lại không được chạy").isFalse();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(UUID.fromString(response.getHeader(RID))).isNotNull();
        assertThat(response.getHeader(CID)).as("không echo X-Client-Message-Id khi bị từ chối").isNull();
        JsonNode body = mapper.readTree(response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.has("data")).isFalse();
        assertThat(body.get("error").get("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
        assertThat(body.get("error").get("message").asText()).isEqualTo(ErrorCode.CLIENT_MESSAGE_ID_INVALID.getMessage());
        assertThat(body.get("error").get("details").isObject()).isTrue();
        assertThat(body.get("error").get("details")).isEmpty();
        assertThat(body.get("timestamp").asText()).as("timestamp theo Clock").isEqualTo("2026-12-23T03:04:05.678Z");
        assertThat(body.has("clientMessageId") || body.has("requestId")).isFalse();
        // Mọi dòng log của request mang requestId và invalid-<requestId>; đúng một cảnh báo; một dòng truy cập 400.
        String requestId = response.getHeader(RID);
        assertThat(logs.entries()).hasSize(2).allSatisfy(e -> assertThat(e.context())
                .containsEntry(CorrelationKeys.MDC_REQUEST_ID, requestId)
                .containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, "invalid-" + requestId));
        assertThat(warns(logs)).hasSize(1);
        assertThat(logs.entries()).filteredOn(e -> e.level() == Level.INFO).hasSize(1)
                .allSatisfy(e -> assertThat(e.message()).contains("GET", "/api/v1/x", "400"));
        assertThat(ThreadContext.get(CorrelationKeys.MDC_REQUEST_ID)).as("MDC được dọn").isNull();
        assertThat(ThreadContext.get(CorrelationKeys.MDC_CLIENT_MESSAGE_ID)).isNull();
        return body;
    }

    /** TC-37: không có header → 400 dạng bao, cảnh báo nêu "thiếu", mã tạm invalid-requestId trên mọi dòng log. */
    @Test
    void missingHeaderOnApiIsRejected() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertRejected(api(null), response);

        assertThat(warns(logs).get(0).message()).contains("thiếu");
    }

    static Stream<Arguments> invalidValues() {
        return Stream.of(
                Arguments.of("thiếu tiền tố", "-20270102030405006"),
                Arguments.of("16 chữ số", "customer01-2026122307190410"),
                Arguments.of("18 chữ số", "customer01-202612230719041055"),
                Arguments.of("có thêm dấu gạch", "user-name-20261223071904105"),
                Arguments.of("tiền tố 51 ký tự", "a".repeat(51) + "-20261223071904105"),
                Arguments.of("khoảng trắng", "cust omer-20261223071904105"),
                Arguments.of("khoảng trắng cuối", "customer01-20261223071904105 "),
                Arguments.of("Unicode", "kháchhàng-20261223071904105"),
                Arguments.of("script", "<script>-20261223071904105"),
                Arguments.of("CR/LF chèn dòng giả", "abc\r\nFAKE"),
                Arguments.of("LF chèn dòng giả", "abc\nFAKE LINE"),
                Arguments.of("hợp lệ rồi xuống dòng", "customer01-20261223071904105\n"),
                Arguments.of("hợp lệ rồi CRLF", "customer01-20261223071904105\r\nFAKE"),
                Arguments.of("tiền tố srv- cũ không đủ thời gian", "srv-abc"),
                Arguments.of("rỗng", ""),
                Arguments.of("chỉ dấu gạch", "-"),
                Arguments.of("hai giá trị một dòng", "a-20261223071904105,b-20261223071904105"),
                Arguments.of("chữ số toàn chiều rộng", "customer01-２０２６１２２３０７１９０４１０５"),
                Arguments.of("chữ số Ả Rập", "customer01-٢٠٢٦١٢٢٣٠٧١٩٠٤١٠٥"),
                Arguments.of("tháng 13", "customer01-20261340071904105"),
                Arguments.of("tháng 00", "customer01-20260040071904105"),
                Arguments.of("ngày 32", "customer01-20261232071904105"),
                Arguments.of("ngày 00", "customer01-20261200071904105"),
                Arguments.of("30/2", "customer01-20260230071904105"),
                Arguments.of("29/2 năm không nhuận", "customer01-20260229071904105"),
                Arguments.of("31/4", "customer01-20260431071904105"),
                Arguments.of("giờ 25", "customer01-20261223256104105"),
                Arguments.of("giờ 24", "customer01-20261223240000000"),
                Arguments.of("phút 60", "customer01-20261223076004105"),
                Arguments.of("giây 60", "customer01-20261223071960105"));
    }

    /**
     * TC-06, TC-24, TC-40: mọi giá trị sai → 400 dạng bao, chuỗi lọc không chạy, không echo header, đúng một cảnh báo; giá
     * trị sai không xuất hiện ở body hay log nào, và không dòng log nào chứa xuống dòng (không chèn được dòng giả).
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidValues")
    void invalidValueIsRejectedWithoutEchoingIt(String label, String value) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertRejected(api(value), response);

        assertThat(response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).doesNotContain("FAKE");
        assertThat(logs.entries()).allSatisfy(e -> {
            assertThat(e.text()).doesNotContain("FAKE").doesNotContain("<script>").doesNotContain("kháchhàng");
            assertThat(e.message()).doesNotContain("\n").doesNotContain("\r");
        });
        if (value.strip().length() >= 8) { // giá trị quá ngắn (ví dụ "-") trùng ký tự có sẵn trong log nên bỏ qua
            assertThat(logs.allText()).doesNotContain(value.strip());
            assertThat(response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).doesNotContain(value.strip());
        }
        assertThat(warns(logs).get(0).message()).contains("độ dài " + value.length());
    }

    /** TC-08: hai header (cả hai hợp lệ) → 400, không chọn ngầm một giá trị; một cảnh báo nêu "2 header". */
    @Test
    void twoHeadersAreRejected() throws Exception {
        MockHttpServletRequest request = api(null);
        request.addHeader(CID, "first-20261223071904105");
        request.addHeader(CID, "second-20261223071904105");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertRejected(request, response);

        assertThat(warns(logs).get(0).message()).contains("2 header");
        assertThat(logs.allText()).doesNotContain("first-").doesNotContain("second-");
    }

    /** TC-38 (chống vượt rào): đường dẫn thật (sau chuẩn hóa servletPath) là /api dù requestURI thô trông như actuator. */
    @Test
    void requirementUsesTheNormalizedServletPath() throws Exception {
        MockHttpServletRequest request = request("GET", "/actuator/../api/v1/x");
        request.setServletPath("/api/v1/x");

        assertRejected(request, new MockHttpServletResponse());
    }

    /** {@code /api} đúng một mình và đường dẫn dưới {@code /api/} đều bắt buộc có mã. */
    @ParameterizedTest
    @ValueSource(strings = {"/api", "/api/", "/api/v1/auth/register", "/api/v3/anything"})
    void everyApiPathRequiresTheHeader(String path) throws Exception {
        MockHttpServletRequest request = request("POST", path);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainRan = new AtomicBoolean();

        filter.doFilter(request, response, (req, res) -> chainRan.set(true));

        assertThat(chainRan).isFalse();
        assertThat(response.getStatus()).isEqualTo(400);
    }

    // ---------- Không bắt buộc: TC-33, TC-39 ----------

    /** TC-39, TC-33: /actuator không cần mã; không có thì MDC không có clientMessageId (mẫu log hiện system). */
    @Test
    void actuatorDoesNotRequireTheHeader() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        Seen seen = run(request("GET", "/actuator/health"), response, 200);

        assertThat(seen).isNotNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seen.requestId()).isEqualTo(response.getHeader(RID));
        assertThat(seen.clientMessageId()).isNull();
        assertThat(seen.attribute()).isNull();
        assertThat(response.getHeader(CID)).isNull();
        assertThat(warns(logs)).isEmpty();
    }

    /** TC-39: /actuator có mã hợp lệ thì dùng và echo. */
    @Test
    void actuatorUsesAValidHeaderWhenPresent() throws Exception {
        MockHttpServletRequest request = request("GET", "/actuator/health");
        request.addHeader(CID, VALID);
        MockHttpServletResponse response = new MockHttpServletResponse();

        Seen seen = run(request, response, 200);

        assertThat(seen.clientMessageId()).isEqualTo(VALID);
        assertThat(response.getHeader(CID)).isEqualTo(VALID);
    }

    /** TC-39: /actuator có mã sai: bỏ qua im lặng (không echo, không từ chối, không cảnh báo thiếu mã, MDC không có mã). */
    @ParameterizedTest
    @ValueSource(strings = {"bad value", "x-1", "abc\r\nFAKE", ""})
    void actuatorIgnoresAnInvalidHeaderSilently(String value) throws Exception {
        MockHttpServletRequest request = request("GET", "/actuator/health");
        request.addHeader(CID, value);
        MockHttpServletResponse response = new MockHttpServletResponse();

        Seen seen = run(request, response, 200);

        assertThat(seen).isNotNull();
        assertThat(seen.clientMessageId()).isNull();
        assertThat(response.getHeader(CID)).isNull();
        assertThat(warns(logs)).isEmpty();
        assertThat(logs.allText()).doesNotContain("FAKE").doesNotContain("bad value");
    }

    /** TC-39: preflight OPTIONS vào /api không cần mã; có mã hợp lệ thì dùng, mã sai thì bỏ qua im lặng. */
    @Test
    void preflightDoesNotRequireTheHeader() throws Exception {
        MockHttpServletResponse withoutHeader = new MockHttpServletResponse();
        Seen none = run(request("OPTIONS", "/api/v1/auth/register"), withoutHeader, 200);
        assertThat(none).isNotNull();
        assertThat(none.clientMessageId()).isNull();
        assertThat(withoutHeader.getHeader(CID)).isNull();

        MockHttpServletRequest valid = request("OPTIONS", "/api/v1/auth/register");
        valid.addHeader(CID, VALID);
        MockHttpServletResponse withValid = new MockHttpServletResponse();
        assertThat(run(valid, withValid, 200).clientMessageId()).isEqualTo(VALID);

        MockHttpServletRequest invalid = request("OPTIONS", "/api/v1/auth/register");
        invalid.addHeader(CID, "bad value");
        MockHttpServletResponse withInvalid = new MockHttpServletResponse();
        assertThat(run(invalid, withInvalid, 200).clientMessageId()).isNull();
        assertThat(withInvalid.getStatus()).isEqualTo(200);
        assertThat(warns(logs)).isEmpty();
    }

    // ---------- requestId, MDC: TC-09, TC-10, TC-11, TC-35 ----------

    /** TC-09: header {@code X-Request-Id} của client bị bỏ qua, server vẫn sinh mã của riêng nó. */
    @Test
    void clientSuppliedRequestIdIsIgnored() throws Exception {
        MockHttpServletRequest request = api(VALID);
        request.addHeader(RID, "client-chosen-id");
        MockHttpServletResponse response = new MockHttpServletResponse();

        Seen seen = run(request, response, 200);

        assertThat(response.getHeader(RID)).isNotEqualTo("client-chosen-id");
        assertThat(UUID.fromString(response.getHeader(RID))).isNotNull();
        assertThat(seen.requestId()).isEqualTo(response.getHeader(RID));
        assertThat(logs.allText()).doesNotContain("client-chosen-id");
    }

    /** TC-12: header phản hồi và MDC đã có TRƯỚC khi chạy chuỗi lọc (để 401/403 của Spring Security cũng có). */
    @Test
    void responseHeadersAreSetBeforeTheChainRuns() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        Seen seen = run(api(VALID), response, 401);

        assertThat(seen.responseRequestId()).isNotNull().isEqualTo(seen.requestId());
        assertThat(seen.responseClientMessageId()).isEqualTo(VALID);
    }

    /** TC-11: MDC được dọn sau request. */
    @Test
    void mdcIsClearedAfterTheRequest() throws Exception {
        run(api(VALID), new MockHttpServletResponse(), 200);

        assertThat(ThreadContext.get(CorrelationKeys.MDC_REQUEST_ID)).isNull();
        assertThat(ThreadContext.get(CorrelationKeys.MDC_CLIENT_MESSAGE_ID)).isNull();
    }

    /** TC-11: MDC được dọn kể cả khi chuỗi lọc ném lỗi; lỗi được ném tiếp và log truy cập ghi 500. */
    @Test
    void mdcIsClearedWhenTheChainThrows() {
        MockHttpServletRequest request = api(VALID);
        FilterChain chain = (req, res) -> {
            throw new ServletException("hỏng");
        };

        assertThatThrownBy(() -> filter.doFilter(request, new MockHttpServletResponse(), chain))
                .isInstanceOf(ServletException.class);

        assertThat(ThreadContext.get(CorrelationKeys.MDC_REQUEST_ID)).isNull();
        assertThat(ThreadContext.get(CorrelationKeys.MDC_CLIENT_MESSAGE_ID)).isNull();
        assertThat(logs.from(FILTER_LOGGER)).anySatisfy(e -> assertThat(e.message()).contains("500"));
    }

    /** TC-11: request sau trên cùng luồng không thừa hưởng mã của request trước (kể cả sau một request bị từ chối). */
    @Test
    void nextRequestOnTheSameThreadDoesNotInheritTheClientMessageId() throws Exception {
        run(api(VALID), new MockHttpServletResponse(), 200);
        filter.doFilter(api(null), new MockHttpServletResponse(), (req, res) -> {
        });

        MockHttpServletResponse response = new MockHttpServletResponse();
        Seen seen = run(request("GET", "/actuator/health"), response, 200);

        assertThat(seen.clientMessageId()).isNull();
        assertThat(response.getHeader(CID)).isNull();
    }

    /** TC-10: hai request song song (hai luồng) thấy đúng mã của riêng mình. */
    @Test
    void concurrentRequestsKeepTheirOwnIds() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch bothInside = new CountDownLatch(2);
        try {
            List<Future<String[]>> futures = new ArrayList<>();
            for (String id : List.of("reqa-20261223071904105", "reqb-20261223071904106")) {
                futures.add(pool.submit(() -> {
                    String[] seenInside = new String[2];
                    FilterChain chain = (req, res) -> {
                        bothInside.countDown();
                        try {
                            bothInside.await(5, TimeUnit.SECONDS); // chắc chắn hai request cùng đang ở giữa
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        seenInside[0] = ThreadContext.get(CorrelationKeys.MDC_CLIENT_MESSAGE_ID);
                        seenInside[1] = ThreadContext.get(CorrelationKeys.MDC_REQUEST_ID);
                    };
                    MockHttpServletResponse response = new MockHttpServletResponse();
                    filter.doFilter(api(id), response, chain);
                    assertThat(response.getHeader(RID)).isEqualTo(seenInside[1]);
                    return seenInside;
                }));
            }
            String[] a = futures.get(0).get(10, TimeUnit.SECONDS);
            String[] b = futures.get(1).get(10, TimeUnit.SECONDS);

            assertThat(a[0]).isEqualTo("reqa-20261223071904105");
            assertThat(b[0]).isEqualTo("reqb-20261223071904106");
            assertThat(a[1]).isNotEqualTo(b[1]);
        } finally {
            pool.shutdownNow();
        }
    }

    /** TC-35: cùng một clientMessageId (tự thử lại) → hai requestId khác nhau, cùng clientMessageId. */
    @Test
    void sameClientMessageIdOnTwoCallsKeepsTwoDistinctRequestIds() throws Exception {
        MockHttpServletResponse first = new MockHttpServletResponse();
        MockHttpServletResponse second = new MockHttpServletResponse();
        run(api("retry-20261223071904105"), first, 200);
        run(api("retry-20261223071904105"), second, 200);

        assertThat(first.getHeader(CID)).isEqualTo("retry-20261223071904105").isEqualTo(second.getHeader(CID));
        assertThat(first.getHeader(RID)).isNotEqualTo(second.getHeader(RID));
        List<LogCapture.Entry> lines = logs.from(FILTER_LOGGER);
        assertThat(lines).hasSize(2).allSatisfy(e -> assertThat(e.context())
                .containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, "retry-20261223071904105"));
        assertThat(lines.get(0).context().get(CorrelationKeys.MDC_REQUEST_ID))
                .isNotEqualTo(lines.get(1).context().get(CorrelationKeys.MDC_REQUEST_ID));
    }

    /** TC-32: mọi dòng của bộ lọc cho request hợp lệ mang đúng cặp requestId + clientMessageId. */
    @Test
    void everyFilterLineCarriesTheCorrelationPair() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        run(api(VALID), response, 200);

        assertThat(logs.entries()).hasSize(1).allSatisfy(e -> assertThat(e.context())
                .containsEntry(CorrelationKeys.MDC_REQUEST_ID, response.getHeader(RID))
                .containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, VALID));
    }

    // ---------- Log truy cập: TC-13, TC-14, TC-15, TC-28 ----------

    /** TC-13: đúng một dòng INFO truy cập: method, đường dẫn KHÔNG có query, status, thời gian ms, hai mã tương quan. */
    @Test
    void writesExactlyOneAccessLineWithoutTheQueryString() throws Exception {
        MockHttpServletRequest request = request("POST", "/api/v1/auth/register");
        request.setQueryString("x=secret&token=abc");
        request.setContent("{\"password\":\"StrongPass123\"}".getBytes());
        request.addHeader(CID, "reg-20261223071904105");
        MockHttpServletResponse response = new MockHttpServletResponse();

        run(request, response, 201);

        List<LogCapture.Entry> access = logs.from(FILTER_LOGGER);
        assertThat(access).hasSize(1);
        LogCapture.Entry line = access.get(0);
        assertThat(line.level()).isEqualTo(Level.INFO);
        assertThat(line.message()).contains("POST", "/api/v1/auth/register", "201").containsPattern("\\d+ ms")
                .doesNotContain("secret").doesNotContain("token").doesNotContain("StrongPass123").doesNotContain("?");
        assertThat(line.context()).containsEntry(CorrelationKeys.MDC_REQUEST_ID, response.getHeader(RID))
                .containsEntry(CorrelationKeys.MDC_CLIENT_MESSAGE_ID, "reg-20261223071904105");
    }

    /** TC-14: dòng truy cập ghi đúng status mà chuỗi lọc đặt (401, 404, 400, 409...). */
    @ParameterizedTest
    @ValueSource(ints = {200, 400, 401, 403, 404, 405, 409, 500})
    void accessLineCarriesTheFinalStatus(int status) throws Exception {
        run(api(VALID), new MockHttpServletResponse(), status);

        assertThat(logs.from(FILTER_LOGGER)).hasSize(1).allSatisfy(e -> assertThat(e.message()).contains("" + status));
    }

    /** TC-15: health ở DEBUG, không có dòng INFO. */
    @Test
    void healthProbeIsLoggedAtDebugOnly() throws Exception {
        run(request("GET", "/actuator/health"), new MockHttpServletResponse(), 200);
        assertThat(logs.from(FILTER_LOGGER)).isEmpty();

        try (LogCapture debug = new LogCapture(Level.DEBUG)) {
            run(request("GET", "/actuator/health"), new MockHttpServletResponse(), 200);
            assertThat(debug.from(FILTER_LOGGER)).hasSize(1)
                    .allSatisfy(e -> assertThat(e.level()).isEqualTo(Level.DEBUG));
        }
    }

    /** TC-28: ở mức WARN không còn dòng truy cập INFO. */
    @Test
    void accessLineDisappearsWhenTheLevelIsWarn() throws Exception {
        try (LogCapture warn = new LogCapture(Level.WARN)) {
            run(api(VALID), new MockHttpServletResponse(), 200);
            assertThat(warn.from(FILTER_LOGGER)).isEmpty();
        }
    }

    /** Đường dẫn quá dài bị cắt để một dòng log không phình vô hạn. */
    @Test
    void veryLongPathIsTruncatedInTheAccessLine() throws Exception {
        MockHttpServletRequest request = request("GET", "/api/" + "p".repeat(5000));
        request.addHeader(CID, VALID);

        run(request, new MockHttpServletResponse(), 404);

        assertThat(logs.from(FILTER_LOGGER)).hasSize(1)
                .allSatisfy(e -> assertThat(e.message().length()).isLessThan(400));
    }

    // ---------- Phase 4: header CORS trên phản hồi 400 do bộ lọc (TC-43, TC-44) ----------

    private static final String ALLOWED_ORIGIN = "http://localhost:3000";

    /** Dựng nguồn CORS như {@code SecurityConfig} (cùng origin, header lộ ra); {@code credentials} bật cờ Allow-Credentials. */
    private static UrlBasedCorsConfigurationSource corsSource(boolean credentials) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(ALLOWED_ORIGIN));
        config.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", CID));
        config.setExposedHeaders(List.of(RID, CID));
        if (credentials) {
            config.setAllowCredentials(true);
        }
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    /** Request {@code POST /api/v1/x} có {@code Origin} (null: không gửi) và mã tương quan (null: thiếu). */
    private static MockHttpServletRequest withOrigin(String origin, String clientMessageId) {
        MockHttpServletRequest request = request("POST", "/api/v1/x");
        if (origin != null) {
            request.addHeader("Origin", origin);
        }
        if (clientMessageId != null) {
            request.addHeader(CID, clientMessageId);
        }
        return request;
    }

    /** TC-43: origin được phép, thiếu hoặc sai mã → 400 có Allow-Origin, Vary: Origin và Expose-Headers hai header. */
    @ParameterizedTest
    @ValueSource(strings = {"", "bad", "customer01-2026122307190410", "srv-abc"})
    void rejectionForAnAllowedOriginCarriesCorsHeaders(String value) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        Seen seen = run(withOrigin(ALLOWED_ORIGIN, value.isEmpty() ? null : value), response, 200);

        assertThat(seen).as("chuỗi lọc không chạy").isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Access-Control-Allow-Origin")).isEqualTo(ALLOWED_ORIGIN);
        assertThat(response.getHeaders("Vary")).contains("Origin");
        assertThat(response.getHeader("Access-Control-Expose-Headers")).contains(RID, CID);
        assertThat(response.getHeader("Access-Control-Allow-Credentials")).isNull();
        assertThat(response.getHeader(CID)).as("vẫn không echo mã").isNull();
        assertThat(response.getHeader(RID)).isNotNull();
        assertThat(response.getContentAsString()).contains("CLIENT_MESSAGE_ID_INVALID");
    }

    /** TC-44: origin lạ → 400 dạng bao, không header CORS (không bị đè 403, không lộ cấu hình). */
    @Test
    void rejectionForAForeignOriginHasNoCorsHeaders() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(withOrigin("http://evil.example", null), response, 200);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("CLIENT_MESSAGE_ID_INVALID");
        assertThat(response.getHeader("Access-Control-Allow-Origin")).isNull();
        assertThat(response.getHeader("Access-Control-Expose-Headers")).isNull();
        assertThat(response.getHeader("Access-Control-Allow-Credentials")).isNull();
    }

    /** TC-44: không có Origin → 400 như cũ, không thêm header CORS (kể cả Vary). */
    @Test
    void rejectionWithoutOriginAddsNothing() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(withOrigin(null, null), response, 200);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Access-Control-Allow-Origin")).isNull();
        assertThat(response.getHeader("Access-Control-Expose-Headers")).isNull();
        assertThat(response.getHeader("Vary")).isNull();
    }

    /** Cấu hình CORS bật credentials thì phản hồi 400 cũng có Allow-Credentials (cùng ngữ nghĩa với cấu hình hiện có). */
    @Test
    void rejectionHonoursAllowCredentialsOfTheExistingConfiguration() throws Exception {
        CorrelationFilter withCredentials = new CorrelationFilter(mapper,
                new ApiResponseFactory(Clock.fixed(NOW, ZoneOffset.UTC)), corsSource(true));
        MockHttpServletResponse response = new MockHttpServletResponse();
        withCredentials.doFilter(withOrigin(ALLOWED_ORIGIN, null), response, (req, res) -> { });

        assertThat(response.getHeader("Access-Control-Allow-Origin")).isEqualTo(ALLOWED_ORIGIN);
        assertThat(response.getHeader("Access-Control-Allow-Credentials")).isEqualTo("true");
    }

    /** Request hợp lệ: bộ lọc KHÔNG tự thêm header CORS (đó là việc của CorsFilter trong chuỗi bảo mật). */
    @Test
    void acceptedRequestGetsNoCorsHeadersFromTheFilter() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(withOrigin(ALLOWED_ORIGIN, VALID), response, 200);

        assertThat(response.getHeader("Access-Control-Allow-Origin")).isNull();
    }
}
