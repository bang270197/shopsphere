package com.shopsphere.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.User;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Truy vấn khóa dòng của đổi mật khẩu (ticket 0034, ADR 0022 điểm 6) trên Postgres 16 thật. Ánh xạ CP-16, CP-17, CP-24. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class ChangePasswordRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired UserRepository users;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;

    /** Id không tồn tại → rỗng. */
    @Test
    void unknownIdIsEmpty() {
        assertThat(users.findByIdIncludingDeletedForUpdate(UUID.randomUUID())).isEmpty();
    }

    /** Tìm được user còn sống và cả user đã xóa mềm (khác findByIdForUpdate bị @SQLRestriction lọc). */
    @Test
    void findsLiveAndSoftDeletedUsers() {
        User live = users.saveAndFlush(new User("live01", "live01@example.com", "x", "Người Dùng", "0912345678"));
        User gone = users.saveAndFlush(new User("gone01", "gone01@example.com", "x", "Người Dùng", "0912345679"));
        jdbc.update("update identity.users set deleted_at = ? where id = ?", Timestamp.from(Instant.now()), gone.getId());
        em.clear();

        assertThat(users.findByIdIncludingDeletedForUpdate(live.getId())).isPresent();
        User found = users.findByIdIncludingDeletedForUpdate(gone.getId()).orElseThrow();
        assertThat(found.getDeletedAt()).isNotNull();
        assertThat(users.findByIdForUpdate(gone.getId())).isEmpty();
    }
}
