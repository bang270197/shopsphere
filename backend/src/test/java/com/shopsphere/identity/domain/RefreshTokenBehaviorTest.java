package com.shopsphere.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Unit test thuần (không DB) cho {@link RefreshToken}: tạo, hết hạn, thu hồi, xoay vòng, toString (TC-11..TC-15). */
class RefreshTokenBehaviorTest {

    private static final Instant EXPIRES = Instant.parse("2026-12-29T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final String HASH = "a1b2c3-SECRET-HASH";

    private final UUID userId = UUID.randomUUID();
    private final UUID familyId = UUID.randomUUID();

    /** Tạo token hợp lệ với hết hạn {@link #EXPIRES}. */
    private RefreshToken token() {
        return new RefreshToken(userId, familyId, HASH, EXPIRES, "203.0.113.7", "Mozilla/5.0");
    }

    /** TC-11: constructor đặt đúng trường; chưa thu hồi, chưa thay thế; ip/user-agent được null. */
    @Test
    void constructorSetsFieldsAndStartsActive() {
        RefreshToken token = token();

        assertThat(token.getUserId()).isEqualTo(userId);
        assertThat(token.getFamilyId()).isEqualTo(familyId);
        assertThat(token.getTokenHash()).isEqualTo(HASH);
        assertThat(token.getExpiresAt()).isEqualTo(EXPIRES);
        assertThat(token.getRevokedAt()).isNull();
        assertThat(token.getReplacedBy()).isNull();
        assertThat(token.isReplaced()).isFalse();
        RefreshToken noClient = new RefreshToken(userId, familyId, HASH, EXPIRES, null, null);
        assertThat(noClient.getIpAddress()).isNull();
        assertThat(noClient.getUserAgent()).isNull();
    }

    /** TC-11: 4 tham số đầu null thì NullPointerException. */
    @Test
    void constructorRejectsNullRequiredArguments() {
        assertThatThrownBy(() -> new RefreshToken(null, familyId, HASH, EXPIRES, null, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new RefreshToken(userId, null, HASH, EXPIRES, null, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new RefreshToken(userId, familyId, null, EXPIRES, null, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new RefreshToken(userId, familyId, HASH, null, null, null))
                .isInstanceOf(NullPointerException.class);
    }

    /** TC-12: dùng được trước hạn; đúng bằng hạn hoặc sau hạn là hết hạn; đã thu hồi thì không dùng được. */
    @Test
    void isUsableOnlyBeforeExpiryAndWhenNotRevoked() {
        RefreshToken token = token();

        assertThat(token.isUsable(EXPIRES.minusSeconds(1))).isTrue();
        assertThat(token.isUsable(EXPIRES)).isFalse();
        assertThat(token.isUsable(EXPIRES.plusSeconds(1))).isFalse();

        token.revoke(NOW);
        assertThat(token.isUsable(NOW.plusSeconds(1))).isFalse();
    }

    /** TC-12: isUsable với now null thì NullPointerException. */
    @Test
    void isUsableRejectsNullNow() {
        assertThatThrownBy(() -> token().isUsable(null)).isInstanceOf(NullPointerException.class);
    }

    /** TC-13: revoke idempotent, giữ mốc thu hồi đầu tiên. */
    @Test
    void revokeKeepsFirstTimestamp() {
        RefreshToken token = token();
        Instant t1 = NOW;
        Instant t2 = NOW.plusSeconds(60);

        token.revoke(t1);
        token.revoke(t2);

        assertThat(token.getRevokedAt()).isEqualTo(t1);
        assertThat(token.isUsable(NOW)).isFalse();
        assertThatThrownBy(() -> token().revoke(null)).isInstanceOf(NullPointerException.class);
    }

    /** TC-14: rotate thu hồi tại now và ghi replacedBy; revoke sau đó không đổi mốc; id null bị từ chối. */
    @Test
    void rotateRevokesAndRecordsReplacement() {
        RefreshToken token = token();
        UUID newId = UUID.randomUUID();

        token.rotate(newId, NOW);
        token.revoke(NOW.plusSeconds(30));

        assertThat(token.getRevokedAt()).isEqualTo(NOW);
        assertThat(token.getReplacedBy()).isEqualTo(newId);
        assertThat(token.isReplaced()).isTrue();
        assertThat(token.isUsable(NOW)).isFalse();
        assertThatThrownBy(() -> token().rotate(null, NOW)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> token().rotate(newId, null)).isInstanceOf(NullPointerException.class);
    }

    /** TC-15: toString không lộ tokenHash, ipAddress, userAgent (ADR 0008, nguyên tắc bảo mật). */
    @Test
    void toStringHidesSensitiveFields() {
        String text = token().toString();

        assertThat(text).doesNotContain(HASH).doesNotContain("203.0.113.7").doesNotContain("Mozilla");
    }
}
