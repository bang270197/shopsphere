package com.shopsphere.identity.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.CurrentUserResponse;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Đơn vị cho {@link CurrentUserMapper} (ticket 0033): đúng bảy trường của hợp đồng, không lộ trường nhạy cảm. ME-01, ME-15, ME-17, ME-19. */
class CurrentUserMapperTest {

    private final CurrentUserMapper mapper = new CurrentUserMapperImpl();

    /** Ánh xạ đủ trường, giữ nguyên hoa/thường và thứ tự vai trò đã sắp xếp sẵn. */
    @Test
    void mapsContractFields() {
        User user = new User("Customer01", "Customer01@Example.com", "hash-secret", "Nguyễn Văn A", "0912345678");
        Instant created = Instant.parse("2026-12-20T08:30:00Z");
        Instant login = Instant.parse("2026-12-25T06:30:00Z");
        ReflectionTestUtils.setField(user, "createdAt", created);
        ReflectionTestUtils.setField(user, "lastLoginAt", login);

        CurrentUserResponse r = mapper.toCurrentUserResponse(user, List.of("ADMIN", "CUSTOMER"));

        assertThat(r.username()).isEqualTo("Customer01");
        assertThat(r.email()).isEqualTo("Customer01@Example.com");
        assertThat(r.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(r.roles()).containsExactly("ADMIN", "CUSTOMER");
        assertThat(r.createdAt()).isEqualTo(created);
        assertThat(r.lastLoginAt()).isEqualTo(login);
    }

    /** ME-17, ME-15: chưa đăng nhập → lastLoginAt null; không có vai trò → danh sách rỗng. */
    @Test
    void nullLastLoginAndEmptyRoles() {
        User user = new User("customer01", "customer01@example.com", "h", "Nguyễn Văn A", "0912345678");

        CurrentUserResponse r = mapper.toCurrentUserResponse(user, List.of());

        assertThat(r.lastLoginAt()).isNull();
        assertThat(r.roles()).isEmpty();
    }

    /** ME-19: response chỉ có đúng bảy trường của hợp đồng; không có trường nhạy cảm nào. */
    @Test
    void responseHasExactlyTheContractComponents() {
        assertThat(Arrays.stream(CurrentUserResponse.class.getRecordComponents()).map(RecordComponent::getName))
                .containsExactly("id", "username", "email", "status", "roles", "createdAt", "lastLoginAt");
    }
}
