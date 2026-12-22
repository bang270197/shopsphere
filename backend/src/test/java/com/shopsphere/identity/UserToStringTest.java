package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.User;
import org.junit.jupiter.api.Test;

/** TC-31: chứng minh {@code toString()} của entity không làm lộ bản băm mật khẩu (ADR 0008). */
class UserToStringTest {

    /** {@code toString()} của User có thông tin nhận diện nhưng không chứa passwordHash. */
    @Test
    void userToStringNeverContainsPasswordHash() {
        User user = new User("alice", "a@example.com", "SECRET-BCRYPT-HASH", "Alice", "0912345678");

        assertThat(user.toString()).contains("alice").contains("a@example.com").doesNotContain("SECRET-BCRYPT-HASH");
    }
}
