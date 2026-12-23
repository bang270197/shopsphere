package com.shopsphere.common.api;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.springframework.boot.jackson.JsonComponent;

/**
 * Serializer chung cho mọi {@link Instant} ra JSON (cả {@code data} lẫn {@code timestamp}): ISO-8601 UTC có hậu tố
 * {@code Z}, cắt về mili giây (tối đa 3 chữ số thập phân), không cần cắt trong từng DTO hay entity (ticket 0027, F2).
 */
@JsonComponent
public class InstantMillisSerializer extends StdSerializer<Instant> {

    /** Khởi tạo serializer cho kiểu {@link Instant}. */
    public InstantMillisSerializer() {
        super(Instant.class);
    }

    /** Ghi {@code value} đã cắt về mili giây theo {@link DateTimeFormatter#ISO_INSTANT}. */
    @Override
    public void serialize(Instant value, JsonGenerator generator, SerializerProvider provider) throws IOException {
        generator.writeString(DateTimeFormatter.ISO_INSTANT.format(value.truncatedTo(ChronoUnit.MILLIS)));
    }
}
