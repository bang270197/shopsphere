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
import com.shopsphere.identity.dto.UserDeleteResponse;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phần ghi DB của {@code DELETE /users/{id}} (xóa mềm), gom trong <b>một transaction</b> (ticket 0042, ADR 0028, design mục 5, 7):
 * khóa dòng user đích ({@code SELECT ... FOR UPDATE}; user đã xóa mềm không còn thấy nên ra 404), kiểm tự xóa, bảo vệ ADMIN cuối
 * (chỉ khi đích là ADMIN {@code ACTIVE}), đặt {@code deleted_at}/{@code updated_at} bằng đúng một mốc, thu hồi refresh token
 * còn hiệu lực rồi ghi đúng một sự kiện {@code ACCOUNT_DELETED}. Lỗi ở bước nào cũng rollback tất cả. Thứ tự khóa theo
 * coding-conventions mục 10F: dòng đích trước, khóa advisory (trong {@link LastAdminGuard}) sau. {@code user_roles} giữ nguyên;
 * không xóa vật lý. Tách khỏi {@link UserDeleteService} để việc đổi lỗi hạ tầng sang 503 nằm <b>ngoài</b> transaction.
 * Không bao giờ log hay ghi audit username/email/token.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class UserDeleteWriter {

    /** Nguồn thao tác ghi vào metadata (như các sự kiện quản trị khác). */
    private static final String SOURCE_ADMIN_MANUAL = "ADMIN_MANUAL";

    UserRepository users;
    RoleRepository roles;
    RefreshTokenRepository refreshTokens;
    SecurityEventRepository securityEvents;
    LastAdminGuard lastAdminGuard;
    Clock clock;

    /**
     * Xóa mềm một user.
     *
     * @param actorId  id người thực hiện (claim {@code sub}), không bao giờ lấy từ client
     * @param targetId id user đích
     * @param client   thông tin client để ghi sự kiện
     * @return kết quả gọn: id, {@code deleted = true}, mốc xóa và số refresh token bị thu hồi trong request
     * @throws ApiException {@code USER_NOT_FOUND} (404), {@code SELF_DELETE_NOT_ALLOWED} (403),
     *                      {@code LAST_ACTIVE_ADMIN_PROTECTED} (409)
     */
    @Transactional
    public UserDeleteResponse delete(UUID actorId, UUID targetId, ClientContext client) {
        // findByIdForUpdate chỉ thấy user chưa xóa mềm (@SQLRestriction): không tồn tại và đã xóa mềm cùng 404; request thứ hai
        // của hai lần xóa đồng thời chờ khóa dòng rồi (READ COMMITTED) không còn thấy dòng nên ra 404.
        User user = users.findByIdForUpdate(targetId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        if (actorId.equals(targetId)) {
            throw new ApiException(ErrorCode.SELF_DELETE_NOT_ALLOWED);
        }
        UserStatus oldStatus = user.getStatus();
        // Chỉ khi một ADMIN đang ACTIVE bị đưa ra khỏi hệ thống mới làm giảm số ADMIN hoạt động; khóa dòng đích đã giữ từ trên.
        if (oldStatus == UserStatus.ACTIVE && roles.findEffectiveCodesByUserId(targetId).contains("ADMIN")) {
            lastAdminGuard.requireAnotherActiveAdmin(targetId);
        }

        // Cắt về mili giây: đúng độ chính xác JSON của response (và nằm trong độ chính xác micro của cột timestamptz), để
        // data.deletedAt, hai cột deleted_at/updated_at và metadata của sự kiện bằng nhau tuyệt đối.
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        if (users.softDelete(targetId, now) == 0) {
            throw new ApiException(ErrorCode.USER_NOT_FOUND); // lớp bảo vệ cuối: dòng đã bị xóa mềm trước đó
        }
        // UPDATE ... RETURNING chỉ trả các dòng do chính câu lệnh này chuyển sang thu hồi; đếm token, không đếm family.
        int revokedSessions = refreshTokens.revokeActiveReturningFamilies(targetId, now).size();

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("source", SOURCE_ADMIN_MANUAL);
        metadata.put("oldStatus", oldStatus.name());
        metadata.put("deletedAt", now.toString());
        metadata.put("revokedSessions", revokedSessions);
        metadata.put("clientMessageId",
                client.clientMessageId() != null ? client.clientMessageId() : CorrelationKeys.SYSTEM_CLIENT_MESSAGE_ID);
        securityEvents.save(SecurityEvent.builder()
                .userId(targetId)
                .actorUserId(actorId)
                .eventType(SecurityEventType.ACCOUNT_DELETED)
                .result(SecurityEventResult.SUCCESS)
                .description("Quản trị viên xóa mềm tài khoản")
                .ipAddress(ColumnText.truncate(client.ipAddress(), ColumnText.MAX_IP_LENGTH))
                .userAgent(ColumnText.truncate(client.userAgent(), ColumnText.MAX_USER_AGENT_LENGTH))
                .metadata(metadata)
                .build());
        return UserDeleteResponse.of(targetId, now, revokedSessions);
    }
}
