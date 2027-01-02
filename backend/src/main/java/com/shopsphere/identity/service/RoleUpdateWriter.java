package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.UpdateRoleRequest;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phần ghi DB của {@code PATCH /api/v1/roles/{id}}, gom trong <b>một transaction</b> (ticket 0045, ADR 0031, design mục 9): tải vai
 * trò chưa xóa mềm ({@code ROLE_NOT_FOUND}), vai trò hệ thống bị từ chối ({@code SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED}), so sánh
 * từng trường với dữ liệu hiện tại; không có gì đổi (no-op) thì không ghi gì và không audit; có đổi thì UPDATE kèm khóa lạc quan
 * ({@code version}) rồi ghi đúng một sự kiện {@code ROLE_UPDATED}. Lỗi ở bước nào cũng rollback tất cả. Ghi đồng thời: bên thua
 * nhận {@code ObjectOptimisticLockingFailureException} ngay tại {@code saveAndFlush}; {@link RoleUpdateService} đổi nó thành 409.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoleUpdateWriter {

    RoleRepository roles;
    SecurityEventRepository securityEvents;

    /**
     * Kiểm vai trò đích có thể sửa (đọc thường, không khóa).
     *
     * @param roleId id vai trò đích
     * @throws ApiException {@code ROLE_NOT_FOUND} (404), {@code SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED} (403)
     */
    @Transactional(readOnly = true)
    public void requireUpdatable(UUID roleId) {
        requireCustom(load(roleId));
    }

    /**
     * Sửa một vai trò tùy chỉnh.
     *
     * @param actorId id người thực hiện (claim {@code sub}), không bao giờ lấy từ client
     * @param roleId  id vai trò đích
     * @param request nội dung đã chuẩn hóa và kiểm
     * @param client  thông tin client để ghi sự kiện
     * @return vai trò sau khi sửa (hoặc nguyên trạng nếu no-op)
     * @throws ApiException {@code ROLE_NOT_FOUND} (404), {@code SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED} (403)
     */
    @Transactional
    public Role update(UUID actorId, UUID roleId, UpdateRoleRequest request, ClientContext client) {
        Role role = load(roleId);
        requireCustom(role);

        Map<String, Object> changes = new LinkedHashMap<>();
        if (request.name() != null && !request.name().equals(role.getName())) {
            changes.put("name", change(role.getName(), request.name()));
            role.rename(request.name());
        }
        if (request.descriptionPresent() && !Objects.equals(request.description(), role.getDescription())) {
            changes.put("description", change(role.getDescription(), request.description()));
            role.changeDescription(request.description());
        }
        if (request.assignable() != null && request.assignable() != role.isAssignable()) {
            changes.put("isAssignable", change(role.isAssignable(), request.assignable()));
            role.changeAssignable(request.assignable());
        }
        if (changes.isEmpty()) {
            return role;
        }
        // flush ngay để xung đột khóa lạc quan lộ ra tại đây (bên thua), trước khi ghi audit.
        roles.saveAndFlush(role);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("roleId", role.getId().toString());
        metadata.put("roleCode", role.getCode());
        metadata.put("changes", changes);
        metadata.put("clientMessageId",
                client.clientMessageId() != null ? client.clientMessageId() : CorrelationKeys.SYSTEM_CLIENT_MESSAGE_ID);
        securityEvents.save(SecurityEvent.builder()
                .userId(null)
                .actorUserId(actorId)
                .eventType(SecurityEventType.ROLE_UPDATED)
                .result(SecurityEventResult.SUCCESS)
                .description("Quản trị viên sửa vai trò")
                .ipAddress(ColumnText.truncate(client.ipAddress(), ColumnText.MAX_IP_LENGTH))
                .userAgent(ColumnText.truncate(client.userAgent(), ColumnText.MAX_USER_AGENT_LENGTH))
                .metadata(metadata)
                .build());
        return role;
    }

    private Role load(UUID roleId) {
        return roles.findByIdAndDeletedAtIsNull(roleId).orElseThrow(() -> new ApiException(ErrorCode.ROLE_NOT_FOUND));
    }

    private static void requireCustom(Role role) {
        if (role.isSystem()) {
            throw new ApiException(ErrorCode.SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED);
        }
    }

    /** {@code {oldValue, newValue}}; dùng {@link LinkedHashMap} vì {@code Map.of} không nhận {@code null} (mô tả có thể là null). */
    private static Map<String, Object> change(Object oldValue, Object newValue) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("oldValue", oldValue);
        m.put("newValue", newValue);
        return m;
    }
}
