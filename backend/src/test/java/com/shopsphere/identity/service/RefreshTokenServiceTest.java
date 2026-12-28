package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shopsphere.common.config.AppProperties;
import com.shopsphere.identity.domain.RefreshToken;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Unit test {@link RefreshTokenService} (ticket 0031, việc 3): token ngẫu nhiên đủ mạnh, DB chỉ giữ SHA-256, mỗi lần
 * đăng nhập một {@code family_id} mới, hạn theo cấu hình. Ánh xạ TC-32, TC-34.
 */
class RefreshTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");

    private final RefreshTokenRepository repository = mock(RefreshTokenRepository.class);
    private final AppProperties props = new AppProperties(null, null,
            new AppProperties.Security(4, 5, 15, 7, false), null);
    private final RefreshTokenService service =
            new RefreshTokenService(repository, Clock.fixed(NOW, ZoneOffset.UTC), props);
    private final UUID userId = UUID.randomUUID();

    /** Lấy danh sách token đã lưu qua repository giả. */
    private List<RefreshToken> saved(int expected) {
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repository, times(expected)).save(captor.capture());
        return captor.getAllValues();
    }

    /** SHA-256 hex tính độc lập bằng JDK để đối chiếu. */
    private static String sha256(String value) throws Exception {
        return java.util.HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    /** TC-32: lưu đúng 1 dòng; chỉ lưu SHA-256 (64 hex) khác chuỗi thô; hạn = now + 7 ngày; chưa thu hồi. */
    @Test
    void storesOnlyTheSha256WithConfiguredExpiry() throws Exception {
        when(repository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        RefreshTokenService.IssuedRefreshToken issued = service.issue(userId, new ClientContext("203.0.113.9", "JUnit/5"));

        RefreshToken row = saved(1).get(0);
        assertThat(row.getUserId()).isEqualTo(userId);
        assertThat(row.getTokenHash()).hasSize(64).matches("[0-9a-f]{64}").isEqualTo(sha256(issued.rawToken()))
                .isNotEqualTo(issued.rawToken());
        assertThat(row.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(row.getRevokedAt()).isNull();
        assertThat(row.getIpAddress()).isEqualTo("203.0.113.9");
        assertThat(row.getUserAgent()).isEqualTo("JUnit/5");
        assertThat(issued.lifetime()).isEqualTo(Duration.ofDays(7));
    }

    /** Chuỗi thô đủ 256 bit (32 byte base64url không đệm = 43 ký tự) và chỉ gồm ký tự an toàn cho cookie. */
    @Test
    void rawTokenHasAtLeast256BitsAndIsCookieSafe() {
        when(repository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        String raw = service.issue(userId, new ClientContext(null, null)).rawToken();

        assertThat(raw).hasSize(43).matches("[A-Za-z0-9_-]{43}");
    }

    /** TC-34: nhiều lần phát cho cùng một người cho token khác nhau, hash khác nhau và family_id mới mỗi lần. */
    @Test
    void everyIssueGetsFreshTokenAndFamily() {
        when(repository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));
        Set<String> raws = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            raws.add(service.issue(userId, new ClientContext(null, null)).rawToken());
        }

        List<RefreshToken> rows = saved(100);
        assertThat(raws).hasSize(100);
        assertThat(rows.stream().map(RefreshToken::getTokenHash).distinct()).hasSize(100);
        assertThat(rows.stream().map(RefreshToken::getFamilyId).distinct()).hasSize(100);
    }

    /** IP và user-agent quá dài bị cắt cho vừa cột (45 và 500), thiếu thì để null. */
    @Test
    void truncatesClientDataToColumnSizes() {
        when(repository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        service.issue(userId, new ClientContext("1".repeat(100), "u".repeat(900)));
        service.issue(userId, new ClientContext(null, null));

        List<RefreshToken> rows = saved(2);
        assertThat(rows.get(0).getIpAddress()).hasSize(45);
        assertThat(rows.get(0).getUserAgent()).hasSize(500);
        assertThat(rows.get(1).getIpAddress()).isNull();
        assertThat(rows.get(1).getUserAgent()).isNull();
    }

    /** {@code toString()} của kết quả phát không in chuỗi thô. */
    @Test
    void issuedTokenToStringHidesRawValue() {
        when(repository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));
        RefreshTokenService.IssuedRefreshToken issued = service.issue(userId, new ClientContext(null, null));
        assertThat(issued.toString()).doesNotContain(issued.rawToken());
    }
}
