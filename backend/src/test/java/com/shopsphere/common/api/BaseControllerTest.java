package com.shopsphere.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Unit test cho {@link BaseController}: status, dạng bao và nguồn thời gian của ba method dựng response (ADR 0016,
 * ticket 0029).
 */
class BaseControllerTest {

    /** Thời điểm cố định (có phần nano giây để kiểm việc cắt về mili giây). */
    private static final Instant NOW = Instant.parse("2026-12-23T03:04:05.678912345Z");

    /** Controller thử kế thừa {@link BaseController} để gọi các method {@code protected}. */
    static class Probe extends BaseController {

        /** Gọi {@link #success(Object)}. */
        <T> ResponseEntity<ApiResponse<T>> ok(T data) {
            return success(data);
        }

        /** Gọi {@link #created(Object)}. */
        <T> ResponseEntity<ApiResponse<T>> make(T data) {
            return created(data);
        }

        /** Gọi {@link #successNoData()}. */
        ResponseEntity<ApiResponse<Void>> empty() {
            return successNoData();
        }
    }

    private Probe probe;

    /** Dựng controller thử với {@code ApiResponseFactory} dùng đồng hồ cố định, đúng cách Spring tiêm qua setter. */
    @BeforeEach
    void setUp() {
        probe = new Probe();
        probe.setResponseFactory(new ApiResponseFactory(Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    /** {@code success} trả 200, bao {@code success=true}, mang data, thời gian từ Clock cắt về mili giây. */
    @Test
    void successReturns200WithEnvelope() {
        ResponseEntity<ApiResponse<String>> response = probe.ok("hello");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        ApiResponse<String> body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.data()).isEqualTo("hello");
        assertThat(body.error()).isNull();
        assertThat(body.timestamp()).isEqualTo(Instant.parse("2026-12-23T03:04:05.678Z"));
    }

    /** {@code created} trả 201, cùng dạng bao với {@code success}. */
    @Test
    void createdReturns201WithEnvelope() {
        ResponseEntity<ApiResponse<Integer>> response = probe.make(42);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ApiResponse<Integer> body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.data()).isEqualTo(42);
        assertThat(body.error()).isNull();
        assertThat(body.timestamp()).isEqualTo(Instant.parse("2026-12-23T03:04:05.678Z"));
    }

    /** {@code successNoData} trả 200, thành công, {@code data} và {@code error} đều {@code null}. */
    @Test
    void successNoDataReturns200WithoutData() {
        ResponseEntity<ApiResponse<Void>> response = probe.empty();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        ApiResponse<Void> body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.data()).isNull();
        assertThat(body.error()).isNull();
        assertThat(body.timestamp()).isEqualTo(Instant.parse("2026-12-23T03:04:05.678Z"));
    }

    /** Khóa {@code data} không xuất hiện trong JSON khi không có dữ liệu (NON_NULL). */
    @Test
    void successNoDataSerializesWithoutDataKey() throws Exception {
        ResponseEntity<ApiResponse<Void>> response = probe.empty();

        String json = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules()
                .writeValueAsString(response.getBody());

        assertThat(json).contains("\"success\":true").contains("\"timestamp\"").doesNotContain("\"data\"")
                .doesNotContain("\"error\"");
    }
}
