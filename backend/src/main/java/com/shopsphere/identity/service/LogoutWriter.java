package com.shopsphere.identity.service;

import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phần ghi DB của đăng xuất mọi thiết bị, gom trong <b>một transaction</b> (ADR 0020, design mục 7): thu hồi mọi refresh
 * token còn hiệu lực của người dùng rồi ghi sự kiện {@code LOGOUT}. Lỗi ở bước nào cũng rollback cả hai, nên không bao giờ
 * có tình trạng "đã thu hồi nhưng không có sự kiện" hay ngược lại. Tách khỏi {@link AuthLogoutService} để việc đổi lỗi hạ
 * tầng sang 503 nằm <b>ngoài</b> transaction (lỗi lúc commit cũng được bắt). Không bao giờ thấy token hay cookie.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class LogoutWriter {

    RefreshTokenRepository refreshTokens;
    SecurityEventRepository securityEvents;
    Clock clock;

    /**
     * Thu hồi mọi phiên của người dùng và ghi sự kiện {@code LOGOUT}.
     *
     * @param userId id người dùng (claim {@code sub} của access token), không bao giờ lấy từ client
     * @param client thông tin client để ghi sự kiện
     * @return số phiên ({@code family_id} khác nhau) thực sự bị thu hồi trong lần gọi này; 0 nếu không còn phiên nào
     */
    @Transactional
    public int revokeAll(UUID userId, ClientContext client) {
        Instant now = Instant.now(clock);
        int revokedSessions = new HashSet<>(refreshTokens.revokeActiveReturningFamilies(userId, now)).size();

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("scope", "ALL_DEVICES");
        metadata.put("revokedSessions", revokedSessions);
        metadata.put("reason", "LOGOUT_ALL");
        metadata.put("clientMessageId",
                client.clientMessageId() != null ? client.clientMessageId() : CorrelationKeys.SYSTEM_CLIENT_MESSAGE_ID);
        securityEvents.save(SecurityEvent.builder()
                .userId(userId)
                .actorUserId(userId)
                .eventType(SecurityEventType.LOGOUT)
                .result(SecurityEventResult.SUCCESS)
                .description("Người dùng đăng xuất khỏi mọi thiết bị")
                .ipAddress(ColumnText.truncate(client.ipAddress(), ColumnText.MAX_IP_LENGTH))
                .userAgent(ColumnText.truncate(client.userAgent(), ColumnText.MAX_USER_AGENT_LENGTH))
                .metadata(metadata)
                .build());
        return revokedSessions;
    }
}
