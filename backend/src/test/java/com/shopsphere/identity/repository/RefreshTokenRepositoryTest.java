package com.shopsphere.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.RefreshToken;
import com.shopsphere.identity.domain.User;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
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

/**
 * Kiểm tra {@link RefreshTokenRepository} trên Postgres thật (Flyway V3): lưu và tra cứu, thu hồi hàng loạt
 * chỉ đụng token chưa thu hồi và trả đúng số dòng (TC-11 phần DB, TC-16..TC-19). Mỗi test rollback.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class RefreshTokenRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final Instant EXPIRES = Instant.now().plusSeconds(7 * 24 * 3600);

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired RefreshTokenRepository tokens;
    @Autowired UserRepository users;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;

    private int counter;

    /** Tạo và lưu một người dùng giả. */
    private UUID user(String name) {
        return users.saveAndFlush(new User(name, name + "@x.com", "x", "A", "0912345678")).getId();
    }

    /** Lưu một token cho user/family với hash duy nhất tự sinh. */
    private RefreshToken save(UUID userId, UUID familyId) {
        String hash = String.format("%064d", ++counter);
        return tokens.saveAndFlush(new RefreshToken(userId, familyId, hash, EXPIRES, "203.0.113.7", "UA"));
    }

    /** Thời điểm revoked_at của token đọc bằng native (bỏ qua persistence context). */
    private Instant revokedAt(UUID id) {
        Timestamp ts = jdbc.queryForObject("select revoked_at from identity.refresh_tokens where id = ?",
                Timestamp.class, id);
        return ts == null ? null : ts.toInstant();
    }

    /** TC-11: lưu thì id và createdAt được đặt; chưa thu hồi. */
    @Test
    void persistingSetsIdAndCreatedAt() {
        RefreshToken saved = save(user("alice"), UUID.randomUUID());

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getRevokedAt()).isNull();
    }

    /** TC-16: tìm theo hash đã lưu thấy token; hash lạ thì rỗng. */
    @Test
    void findsByTokenHash() {
        RefreshToken saved = save(user("alice"), UUID.randomUUID());
        em.clear();

        assertThat(tokens.findByTokenHash(saved.getTokenHash())).get().extracting(RefreshToken::getId)
                .isEqualTo(saved.getId());
        assertThat(tokens.findByTokenHash("x")).isEmpty();
    }

    /** TC-17: findAllByFamilyId chỉ trả token của chuỗi được hỏi. */
    @Test
    void findsAllByFamilyId() {
        UUID u = user("alice");
        UUID f1 = UUID.randomUUID();
        UUID f2 = UUID.randomUUID();
        RefreshToken a = save(u, f1);
        RefreshToken b = save(u, f1);
        save(u, f2);
        em.clear();

        assertThat(tokens.findAllByFamilyId(f1)).extracting(RefreshToken::getId)
                .containsExactlyInAnyOrder(a.getId(), b.getId());
    }

    /** TC-18: revokeAllActiveByUserId trả 2, giữ mốc cũ của token đã thu hồi, không đụng user khác. */
    @Test
    void revokeAllActiveByUserIdOnlyTouchesActiveTokensOfThatUser() {
        UUID a = user("a");
        UUID b = user("b");
        RefreshToken active1 = save(a, UUID.randomUUID());
        RefreshToken active2 = save(a, UUID.randomUUID());
        RefreshToken old = save(a, UUID.randomUUID());
        Instant oldRevoke = Instant.parse("2026-12-01T00:00:00Z");
        old.revoke(oldRevoke);
        tokens.saveAndFlush(old);
        RefreshToken other = save(b, UUID.randomUUID());

        int affected = tokens.revokeAllActiveByUserId(a, NOW);

        assertThat(affected).isEqualTo(2);
        assertThat(revokedAt(active1.getId())).isEqualTo(NOW);
        assertThat(revokedAt(active2.getId())).isEqualTo(NOW);
        assertThat(revokedAt(old.getId())).isEqualTo(oldRevoke);
        assertThat(revokedAt(other.getId())).isNull();
        assertThat(tokens.revokeAllActiveByUserId(a, NOW.plusSeconds(5))).isZero();
    }

    /** TC-19: revokeFamily thu hồi token chưa thu hồi của chuỗi (kể cả khi đọc lại qua JPA), không đụng chuỗi khác. */
    @Test
    void revokeFamilyOnlyTouchesActiveTokensOfThatFamily() {
        UUID u = user("alice");
        UUID f1 = UUID.randomUUID();
        UUID f2 = UUID.randomUUID();
        RefreshToken replaced = save(u, f1);
        RefreshToken active = save(u, f1);
        RefreshToken otherFamily = save(u, f2);
        Instant firstRevoke = Instant.parse("2026-12-10T00:00:00Z");
        replaced.rotate(active.getId(), firstRevoke);
        tokens.saveAndFlush(replaced);

        int affected = tokens.revokeFamily(f1, NOW);

        assertThat(affected).isEqualTo(1);
        List<RefreshToken> family = tokens.findAllByFamilyId(f1);
        assertThat(family).hasSize(2).allMatch(t -> t.getRevokedAt() != null);
        assertThat(revokedAt(replaced.getId())).isEqualTo(firstRevoke);
        assertThat(revokedAt(active.getId())).isEqualTo(NOW);
        assertThat(revokedAt(otherFamily.getId())).isNull();
    }
    /**
     * Ticket 0032 (TC-01, TC-02): thu hồi hàng loạt trả đúng danh sách family vừa bị thu hồi (mỗi family có thể có
     * nhiều token), chỉ đụng token của user đó, chưa thu hồi và chưa hết hạn; gọi lại trả rỗng.
     */
    @Test
    void revokeActiveReturningFamiliesCountsEachFamilyOnceAndIsIdempotent() {
        UUID a = user("a");
        UUID b = user("b");
        UUID f1 = UUID.randomUUID();
        UUID f2 = UUID.randomUUID();
        UUID f3 = UUID.randomUUID();
        RefreshToken replaced = save(a, f1);
        RefreshToken f1Active = save(a, f1);
        replaced.rotate(f1Active.getId(), Instant.parse("2026-12-10T00:00:00Z"));
        tokens.saveAndFlush(replaced);
        RefreshToken f2Active = save(a, f2);
        RefreshToken f3Active = save(a, f3);
        RefreshToken other = save(b, UUID.randomUUID());
        em.clear();

        List<UUID> revoked = tokens.revokeActiveReturningFamilies(a, NOW);

        assertThat(revoked).containsExactlyInAnyOrder(f1, f2, f3);
        assertThat(revokedAt(f1Active.getId())).isEqualTo(NOW);
        assertThat(revokedAt(f2Active.getId())).isEqualTo(NOW);
        assertThat(revokedAt(f3Active.getId())).isEqualTo(NOW);
        assertThat(revokedAt(replaced.getId())).isEqualTo(Instant.parse("2026-12-10T00:00:00Z"));
        assertThat(revokedAt(other.getId())).isNull();
        assertThat(tokens.revokeActiveReturningFamilies(a, NOW.plusSeconds(5))).isEmpty();
    }

    /** Ticket 0032 (TC-03): token đã hết hạn (kể cả đúng mốc {@code expires_at}) không bị thu hồi và không được đếm. */
    @Test
    void revokeActiveReturningFamiliesSkipsExpiredTokens() {
        UUID a = user("a");
        RefreshToken token = save(a, UUID.randomUUID());
        em.clear();

        assertThat(tokens.revokeActiveReturningFamilies(a, EXPIRES)).isEmpty();
        assertThat(revokedAt(token.getId())).isNull();
        assertThat(tokens.revokeActiveReturningFamilies(a, EXPIRES.minusSeconds(1))).hasSize(1);
        assertThat(revokedAt(token.getId())).isEqualTo(EXPIRES.minusSeconds(1));
    }

    /** Ticket 0032: user không có token nào thì trả rỗng, không lỗi. */
    @Test
    void revokeActiveReturningFamiliesForUserWithoutTokensIsEmpty() {
        assertThat(tokens.revokeActiveReturningFamilies(user("nobody"), NOW)).isEmpty();
        assertThat(tokens.revokeActiveReturningFamilies(UUID.randomUUID(), NOW)).isEmpty();
    }
}
