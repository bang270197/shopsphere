package com.shopsphere.identity.service;

import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.repository.PermissionRepository;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phần ghi DB của đăng nhập, gom trong <b>một transaction ngắn</b> (ADR 0019 điểm 11): khóa dòng user
 * ({@code SELECT ... FOR UPDATE}), kiểm lại trạng thái, mở khóa lazy, cập nhật bộ đếm, ghi sự kiện và (khi thành công)
 * nạp vai trò/quyền rồi lưu refresh token. Tách khỏi {@link AuthLoginService} để BCrypt (chậm) chạy <b>ngoài</b>
 * transaction mà vẫn qua proxy {@code @Transactional}. Kết quả thất bại là giá trị trả về (không ném exception) nên
 * bộ đếm và sự kiện thất bại luôn được commit. Mật khẩu đã được so khớp trước (chỉ nhận kết quả {@code boolean}); lớp
 * này không bao giờ thấy mật khẩu, bản băm, token hay identifier.
 * <p>
 * Bảng quyết định (sau khi khóa dòng, {@code now} theo {@link Clock}): xóa mềm/biến mất → 401 không ghi; {@code DISABLED}
 * → 401 (ghi {@code LOGIN_FAILED}, không bao giờ mở khóa); hết hạn khóa → {@code ACCOUNT_UNLOCKED} rồi tiếp tục như
 * ACTIVE; còn khóa → đúng mật khẩu và có hạn khóa: 423, ngược lại 401, đều không đổi bộ đếm/hạn khóa; ACTIVE: đúng →
 * thành công, sai → tăng bộ đếm và khóa ở lần thứ N.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class LoginWriter {

    UserRepository users;
    RoleRepository roles;
    PermissionRepository permissions;
    SecurityEventRepository securityEvents;
    RefreshTokenService refreshTokens;
    Clock clock;
    AppProperties props;

    /**
     * Áp dụng kết quả so khớp mật khẩu lên tài khoản dưới khóa dòng và ghi sự kiện cùng transaction.
     *
     * @param userId           id tài khoản tìm được trước đó
     * @param passwordMatches  kết quả BCrypt đã tính ngoài transaction
     * @param client           thông tin client để ghi sự kiện và refresh token
     */
    @Transactional
    public LoginOutcome apply(UUID userId, boolean passwordMatches, ClientContext client) {
        Optional<User> found = users.findByIdForUpdate(userId);
        if (found.isEmpty()) {
            return LoginOutcome.invalidCredentials();
        }
        User user = found.get();
        Instant now = Instant.now(clock);

        if (user.getStatus() == UserStatus.DISABLED) {
            recordFailure(user, "DISABLED", Map.of(), client);
            return LoginOutcome.invalidCredentials();
        }
        if (user.unlockIfExpired(now)) {
            record(user, SecurityEventType.ACCOUNT_UNLOCKED, SecurityEventResult.SUCCESS,
                    Map.of("reason", "LOCK_EXPIRED"), client);
        }
        if (user.isLockedOut(now)) {
            // Khóa còn hiệu lực: không đổi bộ đếm, không kéo dài khóa. Chỉ lộ trạng thái khóa (423) khi đã đúng mật
            // khẩu và khóa là khóa tạm có hạn; khóa tay của ADMIN (không có hạn) vẫn chỉ trả 401 chung.
            recordFailure(user, passwordMatches ? "LOCKED" : "BAD_PASSWORD", Map.of(), client);
            return passwordMatches && user.getLockedUntil() != null
                    ? LoginOutcome.accountLocked() : LoginOutcome.invalidCredentials();
        }
        if (passwordMatches) {
            return succeed(user, now, client);
        }
        return failWrongPassword(user, now, client);
    }

    /** Đăng nhập thành công: đặt lại bộ đếm, ghi mốc, nạp vai trò/quyền, phát refresh token và ghi {@code LOGIN_SUCCESS}. */
    private LoginOutcome succeed(User user, Instant now, ClientContext client) {
        user.recordLoginSuccess(now);
        List<String> roleCodes = roles.findEffectiveCodesByUserId(user.getId());
        List<String> permissionCodes = permissions.findEffectiveCodesByUserId(user.getId()).stream().sorted().toList();
        RefreshTokenService.IssuedRefreshToken refresh = refreshTokens.issue(user.getId(), client);
        record(user, SecurityEventType.LOGIN_SUCCESS, SecurityEventResult.SUCCESS, Map.of(), client);
        return LoginOutcome.success(user, roleCodes, permissionCodes, refresh);
    }

    /** Sai mật khẩu khi ACTIVE: tăng bộ đếm, khóa ở lần thứ N; ghi {@code LOGIN_FAILED} (và {@code ACCOUNT_LOCKED} khi khóa). */
    private LoginOutcome failWrongPassword(User user, Instant now, ClientContext client) {
        int max = props.security().maxFailedAttempts();
        Duration lockFor = Duration.ofMinutes(props.security().lockDurationMinutes());
        boolean locked = user.recordFailedAttempt(now, max, lockFor);
        recordFailure(user, "BAD_PASSWORD", Map.of("failedAttempts", user.getFailedLoginAttempts()), client);
        if (locked) {
            record(user, SecurityEventType.ACCOUNT_LOCKED, SecurityEventResult.SUCCESS,
                    Map.of("failedAttempts", user.getFailedLoginAttempts(),
                            "lockMinutes", props.security().lockDurationMinutes()), client);
        }
        return LoginOutcome.invalidCredentials();
    }

    /** Ghi {@code LOGIN_FAILED} với lý do bằng mã (không bao giờ ghi mật khẩu hay identifier). */
    private void recordFailure(User user, String reason, Map<String, Object> extra, ClientContext client) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("reason", reason);
        metadata.putAll(extra);
        record(user, SecurityEventType.LOGIN_FAILED, SecurityEventResult.FAILURE, metadata, client);
    }

    /**
     * Ghi một sự kiện bảo mật của user. Metadata luôn kèm {@code clientMessageId} của request (hoặc {@code system} khi
     * ngữ cảnh không đi qua bộ lọc); không bao giờ chứa mật khẩu, token hay bản băm. IP và user-agent cắt cho vừa cột.
     */
    private void record(User user, SecurityEventType type, SecurityEventResult result, Map<String, Object> details,
            ClientContext client) {
        Map<String, Object> metadata = new LinkedHashMap<>(details);
        metadata.put("clientMessageId",
                client.clientMessageId() != null ? client.clientMessageId() : CorrelationKeys.SYSTEM_CLIENT_MESSAGE_ID);
        securityEvents.save(SecurityEvent.builder()
                .userId(user.getId())
                .eventType(type)
                .result(result)
                .ipAddress(ColumnText.truncate(client.ipAddress(), ColumnText.MAX_IP_LENGTH))
                .userAgent(ColumnText.truncate(client.userAgent(), ColumnText.MAX_USER_AGENT_LENGTH))
                .metadata(metadata)
                .build());
    }
}
