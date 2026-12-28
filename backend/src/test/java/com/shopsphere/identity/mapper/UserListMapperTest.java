package com.shopsphere.identity.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.UserListItemResponse;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Đơn vị cho {@link UserListMapper} (ticket 0038): đúng bảy trường của hợp đồng, không lộ trường nhạy cảm. UL-17..19, UL-23. */
class UserListMapperTest {

    private final UserListMapper mapper = new UserListMapperImpl();

    /** Ánh xạ đủ trường, giữ nguyên hoa/thường và thứ tự vai trò đã sắp sẵn. */
    @Test
    void mapsContractFields() {
        User user = new User("Customer01", "Customer01@Example.com", "hash-secret", "Nguyễn Văn A", "0912345678");
        Instant created = Instant.parse("2026-12-20T08:30:00Z");
        Instant login = Instant.parse("2026-12-25T06:30:00Z");
        ReflectionTestUtils.setField(user, "createdAt", created);
        ReflectionTestUtils.setField(user, "lastLoginAt", login);
        ReflectionTestUtils.setField(user, "status", UserStatus.LOCKED);

        UserListItemResponse r = mapper.toItem(user, List.of("ADMIN", "CUSTOMER"));

        assertThat(r.username()).isEqualTo("Customer01");
        assertThat(r.email()).isEqualTo("Customer01@Example.com");
        assertThat(r.status()).isEqualTo(UserStatus.LOCKED);
        assertThat(r.roles()).containsExactly("ADMIN", "CUSTOMER");
        assertThat(r.createdAt()).isEqualTo(created);
        assertThat(r.lastLoginAt()).isEqualTo(login);
    }

    /** UL-18, UL-19: chưa đăng nhập → lastLoginAt null; không vai trò → rỗng. */
    @Test
    void nullLastLoginAndEmptyRoles() {
        User user = new User("customer01", "customer01@example.com", "h", "Nguyễn Văn A", "0912345678");

        UserListItemResponse r = mapper.toItem(user, List.of());

        assertThat(r.lastLoginAt()).isNull();
        assertThat(r.roles()).isEmpty();
    }

    /** UL-23: response chỉ có đúng bảy trường của hợp đồng. */
    @Test
    void responseHasExactlyContractComponents() {
        assertThat(Arrays.stream(UserListItemResponse.class.getRecordComponents()).map(RecordComponent::getName))
                .containsExactly("id", "username", "email", "status", "roles", "createdAt", "lastLoginAt");
    }
}
