package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.UpdateUserRequest;
import com.shopsphere.identity.dto.UserUpdateResponse;
import com.shopsphere.identity.mapper.UserUpdateMapper;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phần ghi DB của {@code PATCH /users/{id}}, gom trong <b>một transaction</b> (ticket 0040, ADR 0026, design mục 5.6, 7.6):
 * khóa dòng user đích ({@code SELECT ... FOR UPDATE}), kiểm tồn tại, tự cập nhật, trùng username/email, bảo vệ ADMIN cuối,
 * áp thay đổi bằng hành vi của {@link User}, thu hồi refresh token rồi ghi sự kiện bảo mật. Lỗi ở bước nào cũng rollback
 * tất cả nên không có tình trạng "đã khóa nhưng còn phiên" hay "đã đổi mà không có audit". Không có thay đổi thật (mọi giá trị
 * chuẩn hóa bằng hiện tại) thì không ghi gì: {@code updatedAt} giữ nguyên, không sự kiện. Tách khỏi {@link UserUpdateService}
 * để việc đổi lỗi hạ tầng sang 503 nằm <b>ngoài</b> transaction. Không bao giờ log email/username hay token.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class UserUpdateWriter {

    /** Nguồn thao tác ghi vào metadata để phân biệt với khóa do đăng nhập sai. */
    private static final String SOURCE_ADMIN_MANUAL = "ADMIN_MANUAL";

    UserRepository users;
    RoleRepository roles;
    RefreshTokenRepository refreshTokens;
    SecurityEventRepository securityEvents;
    LastAdminGuard lastAdminGuard;
    UserUpdateMapper mapper;
    Clock clock;

    /**
     * Cập nhật username, email, status của một user.
     *
     * @param actorId  id người thực hiện (claim {@code sub}), không bao giờ lấy từ client
     * @param targetId id user đích
     * @param request  nội dung đã chuẩn hóa và kiểm (có ít nhất một trường)
     * @param client   thông tin client để ghi sự kiện
     * @return kết quả gọn: user sau cập nhật và số refresh token bị thu hồi trong request
     * @throws ApiException {@code USER_NOT_FOUND} (404), {@code SELF_UPDATE_NOT_ALLOWED} (403),
     *                      {@code USERNAME_ALREADY_EXISTS}/{@code EMAIL_ALREADY_EXISTS}/{@code LAST_ACTIVE_ADMIN_PROTECTED} (409)
     */
    @Transactional
    public UserUpdateResponse update(UUID actorId, UUID targetId, UpdateUserRequest request, ClientContext client) {
        // findByIdForUpdate chỉ thấy user chưa xóa mềm (@SQLRestriction) nên xóa mềm và không tồn tại cùng 404.
        User user = users.findByIdForUpdate(targetId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        if (actorId.equals(targetId)) {
            throw new ApiException(ErrorCode.SELF_UPDATE_NOT_ALLOWED);
        }

        // So sánh nhạy hoa/thường: đổi Customer01 -> customer01 là thay đổi thật (ADR 0026 điểm 8).
        boolean usernameChanged = request.username() != null && !request.username().equals(user.getUsername());
        boolean emailChanged = request.email() != null && !request.email().equals(user.getEmail());
        boolean statusChanged = request.status() != null && request.status() != user.getStatus();
        if (!usernameChanged && !emailChanged && !statusChanged) {
            return mapper.toUpdateResponse(user, 0);
        }

        if (usernameChanged && users.existsUsernameIncludingDeletedExcluding(request.username(), targetId)) {
            throw new ApiException(ErrorCode.USERNAME_ALREADY_EXISTS);
        }
        if (emailChanged && users.existsEmailIncludingDeletedExcluding(request.email(), targetId)) {
            throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }
        // Chỉ khi một ADMIN đang ACTIVE bị đưa ra khỏi ACTIVE mới làm giảm số ADMIN hoạt động; khóa dòng đích đã giữ từ trên.
        if (statusChanged && user.getStatus() == UserStatus.ACTIVE && request.status() != UserStatus.ACTIVE
                && roles.findEffectiveCodesByUserId(targetId).contains("ADMIN")) {
            lastAdminGuard.requireAnotherActiveAdmin(targetId);
        }

        String oldUsername = user.getUsername();
        String oldEmail = user.getEmail();
        UserStatus oldStatus = user.getStatus();
        if (usernameChanged) {
            user.changeUsername(request.username());
        }
        if (emailChanged) {
            user.changeEmail(request.email());
        }
        if (statusChanged) {
            applyStatus(user, request.status());
        }
        try {
            users.saveAndFlush(user); // lỗi unique của DB lộ ra ngay đây (lớp bảo vệ cuối khi hai request đua nhau)
        } catch (DataIntegrityViolationException e) {
            throw RegistrationWriter.translate(e);
        }

        int revokedSessions = 0;
        if (statusChanged && request.status() != UserStatus.ACTIVE) {
            // Cắt về micro giây: đúng độ chính xác của cột timestamptz.
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            // UPDATE ... RETURNING chỉ trả các dòng do chính câu lệnh này chuyển sang thu hồi (dòng đã thu hồi/hết hạn không khớp),
            // và dòng user đã khóa (FOR UPDATE) nên hai request song song không đếm trùng; đếm token, không đếm family.
            revokedSessions = refreshTokens.revokeActiveReturningFamilies(targetId, now).size();
        }

        List<SecurityEvent> events = new ArrayList<>();
        if (usernameChanged) {
            events.add(event(SecurityEventType.USERNAME_CHANGED, "Quản trị viên đổi tên đăng nhập", actorId, targetId, client,
                    change("username", oldUsername, user.getUsername(), client)));
        }
        if (emailChanged) {
            events.add(event(SecurityEventType.EMAIL_CHANGED, "Quản trị viên đổi email", actorId, targetId, client,
                    change("email", oldEmail, user.getEmail(), client)));
        }
        if (statusChanged) {
            Map<String, Object> metadata = change("status", oldStatus.name(), user.getStatus().name(), client);
            if (user.getStatus() != UserStatus.ACTIVE) {
                metadata.put("revokedSessions", revokedSessions);
            }
            events.add(event(statusEvent(user.getStatus()), "Quản trị viên đổi trạng thái tài khoản", actorId, targetId,
                    client, metadata));
        }
        events.forEach(securityEvents::save);
        return mapper.toUpdateResponse(user, revokedSessions);
    }

    /** Áp trạng thái mới bằng hành vi của {@link User}: khóa tay không có {@code lockedUntil}, ACTIVE reset bộ đếm và mốc khóa. */
    private static void applyStatus(User user, UserStatus status) {
        switch (status) {
            case LOCKED -> user.lock();
            case DISABLED -> user.disable();
            case ACTIVE -> user.activate();
        }
    }

    private static SecurityEventType statusEvent(UserStatus status) {
        return switch (status) {
            case LOCKED -> SecurityEventType.ACCOUNT_LOCKED;
            case DISABLED -> SecurityEventType.ACCOUNT_DISABLED;
            case ACTIVE -> SecurityEventType.ACCOUNT_ACTIVATED;
        };
    }

    /**
     * Metadata một thay đổi: tên trường, giá trị trước/sau, nguồn ({@code ADMIN_MANUAL}) và {@code clientMessageId}.
     * Email là dữ liệu cá nhân: được ghi vào audit này nhưng không bao giờ vào log ứng dụng. Không có mật khẩu hay token.
     */
    private static Map<String, Object> change(String field, String before, String after, ClientContext client) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("field", field);
        metadata.put("before", before);
        metadata.put("after", after);
        metadata.put("source", SOURCE_ADMIN_MANUAL);
        metadata.put("clientMessageId",
                client.clientMessageId() != null ? client.clientMessageId() : CorrelationKeys.SYSTEM_CLIENT_MESSAGE_ID);
        return metadata;
    }

    private static SecurityEvent event(SecurityEventType type, String description, UUID actorId, UUID targetId,
            ClientContext client, Map<String, Object> metadata) {
        return SecurityEvent.builder()
                .userId(targetId)
                .actorUserId(actorId)
                .eventType(type)
                .result(SecurityEventResult.SUCCESS)
                .description(description)
                .ipAddress(ColumnText.truncate(client.ipAddress(), ColumnText.MAX_IP_LENGTH))
                .userAgent(ColumnText.truncate(client.userAgent(), ColumnText.MAX_USER_AGENT_LENGTH))
                .metadata(metadata)
                .build();
    }
}
