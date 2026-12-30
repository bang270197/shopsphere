package com.shopsphere.identity.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Hợp đồng JSON của {@link UserDeleteResponse} (ADR 0028 điểm 8): đúng bốn khóa, không username/email. XD-01, XD-31. */
class UserDeleteResponseTest {

    /** Dữ liệu 200 chỉ có id, deleted, deletedAt, revokedSessions; deleted luôn true, deletedAt dạng ISO UTC, revokedSessions là số nguyên. */
    @Test
    void serializesExactlyFourKeys() throws Exception {
        UUID id = UUID.randomUUID();
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        JsonNode node = mapper.readTree(mapper.writeValueAsString(
                UserDeleteResponse.of(id, Instant.parse("2026-12-29T02:30:00Z"), 2)));

        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("id", "deleted", "deletedAt", "revokedSessions");
        assertThat(node.path("id").asText()).isEqualTo(id.toString());
        assertThat(node.path("deleted").isBoolean()).isTrue();
        assertThat(node.path("deleted").asBoolean()).isTrue();
        assertThat(node.path("deletedAt").asText()).isEqualTo("2026-12-29T02:30:00Z");
        assertThat(node.path("revokedSessions").isInt()).isTrue();
        assertThat(node.path("revokedSessions").asInt()).isEqualTo(2);
    }
}
