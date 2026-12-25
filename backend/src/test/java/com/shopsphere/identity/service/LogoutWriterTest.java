package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

/**
 * Đơn vị cho {@link LogoutWriter} (ticket 0032, ADR 0020 điểm 1, 5): thu hồi rồi ghi sự kiện {@code LOGOUT} với đúng
 * trường; tính nguyên tử (rollback) và đồng thời thật nằm ở test tích hợp. Ánh xạ TC-01..04, TC-19.
 */
class LogoutWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-25T02:00:00Z");
    private static final ClientContext CLIENT = new ClientContext("203.0.113.9", "JUnit/5", "test-20261225020000000");

    private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    private final SecurityEventRepository events = mock(SecurityEventRepository.class);
    private final LogoutWriter writer = new LogoutWriter(tokens, events, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID userId = UUID.randomUUID();

    /** Số phiên là số family khác nhau (hai token cùng family tính một); thu hồi trước, ghi sự kiện sau. */
    @Test
    void countsDistinctFamiliesAndRecordsEventAfterRevoking() {
        UUID f1 = UUID.randomUUID();
        UUID f2 = UUID.randomUUID();
        when(tokens.revokeActiveReturningFamilies(userId, NOW)).thenReturn(List.of(f1, f1, f2));

        int revoked = writer.revokeAll(userId, CLIENT);

        assertThat(revoked).isEqualTo(2);
        InOrder order = inOrder(tokens, events);
        order.verify(tokens).revokeActiveReturningFamilies(userId, NOW);
        order.verify(events).save(any(SecurityEvent.class));
    }

    /** TC-19: sự kiện LOGOUT có user = actor = sub, kết quả SUCCESS, metadata đúng, không chứa token hay cookie. */
    @Test
    void eventCarriesIdentityScopeCountAndClientInfo() {
        when(tokens.revokeActiveReturningFamilies(userId, NOW)).thenReturn(List.of(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID()));

        writer.revokeAll(userId, CLIENT);

        ArgumentCaptor<SecurityEvent> captor = ArgumentCaptor.forClass(SecurityEvent.class);
        org.mockito.Mockito.verify(events).save(captor.capture());
        SecurityEvent event = captor.getValue();
        assertThat(event.getUserId()).isEqualTo(userId);
        assertThat(event.getActorUserId()).isEqualTo(userId);
        assertThat(event.getEventType()).isEqualTo(SecurityEventType.LOGOUT);
        assertThat(event.getResult()).isEqualTo(SecurityEventResult.SUCCESS);
        assertThat(event.getIpAddress()).isEqualTo("203.0.113.9");
        assertThat(event.getUserAgent()).isEqualTo("JUnit/5");
        assertThat(event.getMetadata()).containsEntry("scope", "ALL_DEVICES").containsEntry("revokedSessions", 3)
                .containsEntry("reason", "LOGOUT_ALL").containsEntry("clientMessageId", "test-20261225020000000")
                .hasSize(4);
    }

    /** TC-03: không có phiên nào vẫn ghi sự kiện với revokedSessions=0; ngữ cảnh không có clientMessageId dùng "system". */
    @Test
    void zeroSessionsStillRecordsEvent() {
        when(tokens.revokeActiveReturningFamilies(userId, NOW)).thenReturn(List.of());

        int revoked = writer.revokeAll(userId, new ClientContext(null, null));

        assertThat(revoked).isZero();
        ArgumentCaptor<SecurityEvent> captor = ArgumentCaptor.forClass(SecurityEvent.class);
        org.mockito.Mockito.verify(events).save(captor.capture());
        assertThat(captor.getValue().getMetadata()).containsEntry("revokedSessions", 0)
                .containsEntry("clientMessageId", "system");
        assertThat(captor.getValue().getIpAddress()).isNull();
    }

    /** IP và user-agent quá dài được cắt cho vừa cột (không làm hỏng việc đăng xuất). */
    @Test
    void longClientFieldsAreTruncated() {
        when(tokens.revokeActiveReturningFamilies(userId, NOW)).thenReturn(List.of());

        writer.revokeAll(userId, new ClientContext("1".repeat(100), "u".repeat(2000), null));

        ArgumentCaptor<SecurityEvent> captor = ArgumentCaptor.forClass(SecurityEvent.class);
        org.mockito.Mockito.verify(events).save(captor.capture());
        assertThat(captor.getValue().getIpAddress()).hasSize(ColumnText.MAX_IP_LENGTH);
        assertThat(captor.getValue().getUserAgent()).hasSize(ColumnText.MAX_USER_AGENT_LENGTH);
    }
}
