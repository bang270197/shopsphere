package com.shopsphere.identity.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.UserDetailResponse;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Đơn vị cho {@link UserDetailMapper} (ticket 0039): đúng chín trường của hợp đồng, không lộ trường nhạy cảm. UD-01, 12..16, 21. */
class UserDetailMapperTest {

    private final UserDetailMapper mapper = new UserDetailMapperImpl();

    /** Ánh xạ đủ chín trường, giữ nguyên hoa/thường và thứ tự vai trò đã sắp sẵn. */
    @Test
    void mapsContractFields() {
        UUID id = UUID.randomUUID();
        User user = new User("Customer01", "Customer01@Example.com", "hash-secret", "Nguyễn Văn A", "0912345678");
        Instant created = Instant.parse("2026-12-20T08:30:00Z");
        Instant updated = Instant.parse("2026-12-25T08:30:00Z");
        Instant login = Instant.parse("2026-12-25T06:30:00Z");
        Instant pwd = Instant.parse("2026-12-24T01:00:00Z");
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "createdAt", created);
        ReflectionTestUtils.setField(user, "updatedAt", updated);
        ReflectionTestUtils.setField(user, "lastLoginAt", login);
        ReflectionTestUtils.setField(user, "passwordChangedAt", pwd);
        ReflectionTestUtils.setField(user, "status", UserStatus.LOCKED);

        UserDetailResponse r = mapper.toDetail(user, List.of("ADMIN", "CUSTOMER"));

        assertThat(r.id()).isEqualTo(id);
        assertThat(r.username()).isEqualTo("Customer01");
        assertThat(r.email()).isEqualTo("Customer01@Example.com");
        assertThat(r.status()).isEqualTo(UserStatus.LOCKED);
        assertThat(r.roles()).containsExactly("ADMIN", "CUSTOMER");
        assertThat(r.createdAt()).isEqualTo(created);
        assertThat(r.updatedAt()).isEqualTo(updated);
        assertThat(r.lastLoginAt()).isEqualTo(login);
        assertThat(r.passwordChangedAt()).isEqualTo(pwd);
    }

    /** UD-13..15: không vai trò → rỗng; chưa đăng nhập / chưa đổi mật khẩu → null. */
    @Test
    void emptyRolesAndNullTimestamps() {
        User user = new User("customer01", "customer01@example.com", "h", "Nguyễn Văn A", "0912345678");

        UserDetailResponse r = mapper.toDetail(user, List.of());

        assertThat(r.roles()).isEmpty();
        assertThat(r.lastLoginAt()).isNull();
        assertThat(r.passwordChangedAt()).isNull();
    }

    /** UD-16: response chỉ có đúng chín trường của hợp đồng, theo thứ tự. */
    @Test
    void responseHasExactlyContractComponents() {
        assertThat(Arrays.stream(UserDetailResponse.class.getRecordComponents()).map(RecordComponent::getName))
                .containsExactly("id", "username", "email", "status", "roles", "createdAt", "updatedAt", "lastLoginAt",
                        "passwordChangedAt");
    }
}
