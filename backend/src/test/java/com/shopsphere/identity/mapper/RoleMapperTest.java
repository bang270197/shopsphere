package com.shopsphere.identity.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.repository.RoleSummary;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

/** Đơn vị cho {@link RoleMapper} (ticket 0043): đủ tám trường, cờ system/assignable đúng tên, description null, thứ tự giữ nguyên. XR-13, XR-14. */
class RoleMapperTest {

    private final RoleMapper mapper = Mappers.getMapper(RoleMapper.class);
    private final Instant t0 = Instant.parse("2026-12-20T08:30:00Z");

    private RoleSummary summary(String code, String description, boolean system, boolean assignable) {
        return new RoleSummary(UUID.randomUUID(), code, "Tên " + code, description, system, assignable, t0, t0.plusSeconds(5));
    }

    /** XR-13: mọi trường được ánh xạ; system -> isSystem, assignable -> isAssignable (không đảo). */
    @Test
    void mapsAllEightFields() {
        RoleSummary s = summary("STAFF", "Nhân viên", true, false);

        RoleResponse r = mapper.toResponse(s);

        assertThat(r.id()).isEqualTo(s.id());
        assertThat(r.code()).isEqualTo("STAFF");
        assertThat(r.name()).isEqualTo("Tên STAFF");
        assertThat(r.description()).isEqualTo("Nhân viên");
        assertThat(r.isSystem()).isTrue();
        assertThat(r.isAssignable()).isFalse();
        assertThat(r.createdAt()).isEqualTo(t0);
        assertThat(r.updatedAt()).isEqualTo(t0.plusSeconds(5));
    }

    /** XR-14: description null được giữ là null; custom role có isSystem false. */
    @Test
    void keepsNullDescriptionAndCustomFlag() {
        RoleResponse r = mapper.toResponse(summary("SUPPORT", null, false, true));

        assertThat(r.description()).isNull();
        assertThat(r.isSystem()).isFalse();
        assertThat(r.isAssignable()).isTrue();
    }

    /** Danh sách giữ thứ tự và rỗng thì rỗng (không null). */
    @Test
    void mapsListInOrderAndEmpty() {
        List<RoleResponse> out = mapper.toResponses(List.of(summary("B", null, true, true), summary("A", null, true, true)));

        assertThat(out).extracting(RoleResponse::code).containsExactly("B", "A");
        assertThat(mapper.toResponses(List.of())).isNotNull().isEmpty();
    }
}
