package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.ChangePasswordRequest;
import com.shopsphere.identity.dto.ChangePasswordResponse;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phần ghi DB của đổi mật khẩu, gom trong <b>một transaction</b> (ticket 0034, ADR 0022 điểm 6, design mục 8): khóa dòng
 * người dùng ({@code SELECT ... FOR UPDATE}), kiểm tài khoản và mật khẩu hiện tại, cập nhật mật khẩu, thu hồi mọi refresh
 * token rồi ghi sự kiện {@code PASSWORD_CHANGED}. Lỗi ở bước nào cũng rollback cả ba nên không bao giờ có tình trạng "đổi
 * mật khẩu nhưng còn phiên" hay ngược lại. Có khóa dòng nên hai request đổi mật khẩu đồng thời được xếp hàng và request
 * sau kiểm mật khẩu hiện tại trên bản băm mới. Việc so BCrypt (hiện tại và mã hóa mật khẩu mới) cũng nằm trong khóa: chỉ
 * khóa dòng của chính người dùng đó, và đảm bảo luôn kiểm trên dữ liệu mới nhất. Sai mật khẩu hiện tại không ghi gì (không
 * sự kiện, không đụng bộ đếm đăng nhập sai). Tách khỏi {@link AuthChangePasswordService} để việc đổi lỗi hạ tầng sang 503
 * nằm <b>ngoài</b> transaction. Không bao giờ log mật khẩu, bản băm hay token.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class ChangePasswordWriter {

    UserRepository users;
    RefreshTokenRepository refreshTokens;
    SecurityEventRepository securityEvents;
    PasswordEncoder passwordEncoder;
    Clock clock;

    /**
     * Đổi mật khẩu của người dùng, thu hồi mọi phiên và ghi sự kiện.
     *
     * @param userId  id người dùng (claim {@code sub}), không bao giờ lấy từ client
     * @param request mật khẩu hiện tại và mật khẩu mới (đã qua validation cấu trúc và kiểm khớp xác nhận)
     * @param client  thông tin client để ghi sự kiện
     * @return thời điểm đổi và số phiên ({@code family_id}) thực sự bị thu hồi
     * @throws ApiException {@code INVALID_ACCESS_TOKEN} (401) nếu không có bản ghi; {@code ACCOUNT_NOT_ACTIVE} (403) nếu
     *                      đã xóa mềm hoặc không {@code ACTIVE} (khóa tạm {@code locked_until} không chặn);
     *                      {@code INVALID_CURRENT_PASSWORD} (401); {@code NEW_PASSWORD_SAME_AS_CURRENT} (400)
     */
    @Transactional
    public ChangePasswordResponse change(UUID userId, ChangePasswordRequest request, ClientContext client) {
        User user = users.findByIdIncludingDeletedForUpdate(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_ACCESS_TOKEN));
        if (user.getDeletedAt() != null || user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(ErrorCode.INVALID_CURRENT_PASSWORD);
        }
        // Mật khẩu hiện tại đã khớp bản băm nên so chuỗi chính xác là đủ để biết mật khẩu mới có trùng không.
        if (request.newPassword().equals(request.currentPassword())) {
            throw new ApiException(ErrorCode.NEW_PASSWORD_SAME_AS_CURRENT);
        }

        // Cắt về micro giây: đúng độ chính xác của cột timestamptz để giá trị trả về khớp DB.
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        user.changePassword(passwordEncoder.encode(request.newPassword()), now);
        users.saveAndFlush(user);
        int revokedSessions = new HashSet<>(refreshTokens.revokeActiveReturningFamilies(userId, now)).size();

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("revokedSessions", revokedSessions);
        metadata.put("reason", "PASSWORD_CHANGED");
        metadata.put("clientMessageId",
                client.clientMessageId() != null ? client.clientMessageId() : CorrelationKeys.SYSTEM_CLIENT_MESSAGE_ID);
        securityEvents.save(SecurityEvent.builder()
                .userId(userId)
                .actorUserId(userId)
                .eventType(SecurityEventType.PASSWORD_CHANGED)
                .result(SecurityEventResult.SUCCESS)
                .description("Người dùng đổi mật khẩu")
                .ipAddress(ColumnText.truncate(client.ipAddress(), ColumnText.MAX_IP_LENGTH))
                .userAgent(ColumnText.truncate(client.userAgent(), ColumnText.MAX_USER_AGENT_LENGTH))
                .metadata(metadata)
                .build());
        return new ChangePasswordResponse(ChangePasswordResponse.MESSAGE, now, revokedSessions);
    }
}
