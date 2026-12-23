package com.shopsphere.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.context.annotation.Import;

/**
 * Kiểm bộ serializer chung cho {@link Instant} của ObjectMapper do Spring Boot dựng (không cần tự cắt trong từng DTO).
 * Ánh xạ TC (ticket 0027): TC-24.
 */
@JsonTest
@Import(InstantMillisSerializer.class)
class InstantSerializationTest {

    @Autowired
    ObjectMapper json;

    /** TC-24: nano giây bị cắt về mili giây, UTC có Z, ở data (record bất kỳ) lẫn timestamp của bao. */
    @Test
    void truncatesNanosToMillisInDataAndTimestamp() throws Exception {
        Instant nanos = Instant.parse("2026-12-23T03:04:05.123456789Z");

        String text = json.writeValueAsString(ApiResponse.success(Map.of("at", nanos), nanos));

        assertThat(text).contains("\"at\":\"2026-12-23T03:04:05.123Z\"").contains("\"timestamp\":\"2026-12-23T03:04:05.123Z\"");
    }

    /** TC-24: giá trị tròn giây không bị thêm phần thập phân; giá trị 120 ms giữ 3 chữ số. */
    @Test
    void keepsWholeSecondsAndThreeDigitMillis() throws Exception {
        assertThat(json.writeValueAsString(Instant.parse("2026-01-02T03:04:05Z"))).isEqualTo("\"2026-01-02T03:04:05Z\"");
        assertThat(json.writeValueAsString(Instant.parse("2026-01-02T03:04:05.120Z"))).isEqualTo("\"2026-01-02T03:04:05.120Z\"");
    }
}
