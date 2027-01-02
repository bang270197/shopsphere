package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.DeleteRoleResponse;
import com.shopsphere.identity.repository.RolePermissionRepository;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRoleRepository;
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
 * Phần ghi DB của {@code DELETE /api/v1/roles/{id}}, gom trong <b>một transaction</b> (ticket 0046, ADR 0032, design mục 8): đặt
 * {@code lock_timeout} cục bộ, khóa dòng vai trò ({@code SELECT ... FOR UPDATE}) → {@code ROLE_NOT_FOUND} (không tồn tại hoặc đã xóa
 * mềm) → {@code SYSTEM_ROLE_DELETION_NOT_ALLOWED} → {@code ROLE_IN_USE} → xóa mềm vai trò (tăng {@code version}) → xóa mềm các
 * {@code role_permissions} đang hiệu lực → ghi đúng một sự kiện {@code ROLE_DELETED}. {@code user_roles} và {@code permissions}
 * không bị đụng. Lỗi ở bước nào cũng rollback tất cả. Khóa dòng là khóa <b>chung</b> với API gán vai trò (chưa có; xem
 * coding-conventions mục 10I): gán phải khóa cùng dòng rồi mới kiểm {@code deleted_at}/{@code is_assignable} và tạo {@code user_roles}.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoleDeleteWriter {

    /** Thời gian chờ khóa dòng tối đa; quá hạn → Postgres 55P03 → {@code ROLE_DELETE_CONFLICT}. */
    static final String LOCK_TIMEOUT = "3s";

    /** Nguồn thao tác ghi vào metadata (như các sự kiện quản trị khác). */
    private static final String SOURCE_ADMIN_MANUAL = "ADMIN_MANUAL";

    RoleRepository roles;
    UserRoleRepository userRoles;
    RolePermissionRepository rolePermissions;
    SecurityEventRepository securityEvents;
    Clock clock;

    /**
     * Xóa mềm một vai trò tùy chỉnh.
     *
     * @param actorId id người thực hiện (claim {@code sub}), không bao giờ lấy từ client
     * @param roleId  id vai trò đích
     * @param client  thông tin client để ghi sự kiện
     * @return kết quả gọn: id, {@code deleted = true}, mốc xóa
     * @throws ApiException {@code ROLE_NOT_FOUND} (404), {@code SYSTEM_ROLE_DELETION_NOT_ALLOWED} (403), {@code ROLE_IN_USE} (409)
     */
    @Transactional
    public DeleteRoleResponse delete(UUID actorId, UUID roleId, ClientContext client) {
        roles.setLocalLockTimeout(LOCK_TIMEOUT);
        // findByIdForUpdate chỉ thấy vai trò chưa xóa mềm (@SQLRestriction): không tồn tại và đã xóa mềm cùng 404; request đến sau
        // chờ khóa rồi (READ COMMITTED) đánh giá lại điều kiện nên không còn thấy dòng → 404, không audit trùng.
        Role role = roles.findByIdForUpdate(roleId).orElseThrow(() -> new ApiException(ErrorCode.ROLE_NOT_FOUND));
        if (role.isSystem()) {
            throw new ApiException(ErrorCode.SYSTEM_ROLE_DELETION_NOT_ALLOWED);
        }
        if (userRoles.existsActiveHolder(roleId)) {
            throw new ApiException(ErrorCode.ROLE_IN_USE);
        }

        // Cắt về mili giây: đúng độ chính xác JSON của response (và nằm trong độ chính xác micro của cột timestamptz), để
        // data.deletedAt, hai cột deleted_at/updated_at và metadata của sự kiện bằng nhau tuyệt đối.
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        if (roles.softDelete(roleId, now) == 0) {
            throw new ApiException(ErrorCode.ROLE_NOT_FOUND); // lớp bảo vệ cuối: dòng đã bị xóa mềm trước đó
        }
        rolePermissions.softDeleteActiveByRoleId(roleId, now);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("source", SOURCE_ADMIN_MANUAL);
        metadata.put("roleId", roleId.toString());
        metadata.put("roleCode", role.getCode());
        metadata.put("roleName", role.getName());
        metadata.put("isSystem", false);
        metadata.put("deletedAt", now.toString());
        metadata.put("clientMessageId",
                client.clientMessageId() != null ? client.clientMessageId() : CorrelationKeys.SYSTEM_CLIENT_MESSAGE_ID);
        securityEvents.save(SecurityEvent.builder()
                .userId(null)
                .actorUserId(actorId)
                .eventType(SecurityEventType.ROLE_DELETED)
                .result(SecurityEventResult.SUCCESS)
                .description("Quản trị viên xóa mềm vai trò")
                .ipAddress(ColumnText.truncate(client.ipAddress(), ColumnText.MAX_IP_LENGTH))
                .userAgent(ColumnText.truncate(client.userAgent(), ColumnText.MAX_USER_AGENT_LENGTH))
                .metadata(metadata)
                .build());
        return DeleteRoleResponse.of(roleId, now);
    }
}
