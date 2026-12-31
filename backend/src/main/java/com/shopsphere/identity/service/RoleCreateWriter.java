package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.CreateRoleRequest;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phần ghi DB của {@code POST /api/v1/roles}, gom trong <b>một transaction</b> (ticket 0044, ADR 0030, design mục 11): kiểm mã đã
 * tồn tại (không phân biệt hoa/thường, kể cả đã xóa mềm và vai trò hệ thống), thêm vai trò tùy chỉnh ({@code is_system = false},
 * {@code is_assignable = true}, không có quyền), rồi ghi đúng một sự kiện {@code ROLE_CREATED}. Lỗi ở bước nào cũng rollback tất cả.
 * Hai request đồng thời cùng mã: chỉ một thành công, request còn lại vi phạm {@code uq_roles_code} và được đổi thành 409 (không 500).
 * Tách khỏi {@link RoleCreateService} để việc đổi lỗi hạ tầng sang 503 nằm <b>ngoài</b> transaction.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoleCreateWriter {

    /** Tên chỉ mục duy nhất theo {@code UPPER(code)} (migration V7). */
    static final String CODE_INDEX = "uq_roles_code";

    RoleRepository roles;
    SecurityEventRepository securityEvents;

    /**
     * Tạo một vai trò tùy chỉnh.
     *
     * @param actorId id người thực hiện (claim {@code sub}), không bao giờ lấy từ client
     * @param request nội dung đã chuẩn hóa và kiểm
     * @param client  thông tin client để ghi sự kiện
     * @return vai trò đã lưu (id do backend sinh)
     * @throws ApiException {@code ROLE_CODE_ALREADY_EXISTS} (409)
     */
    @Transactional
    public Role create(UUID actorId, CreateRoleRequest request, ClientContext client) {
        if (roles.existsByCodeIgnoreCaseIncludingDeleted(request.code())) {
            throw new ApiException(ErrorCode.ROLE_CODE_ALREADY_EXISTS);
        }
        Role role;
        try {
            // flush ngay để vi phạm unique của request đồng thời lộ ra tại đây (lớp bảo vệ cuối của DB).
            role = roles.saveAndFlush(new Role(request.code(), request.name(), request.description(), false, true));
        } catch (DataIntegrityViolationException e) {
            throw translate(e);
        }

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("roleId", role.getId().toString());
        metadata.put("roleCode", role.getCode());
        metadata.put("roleName", role.getName());
        metadata.put("isSystem", false);
        metadata.put("clientMessageId",
                client.clientMessageId() != null ? client.clientMessageId() : CorrelationKeys.SYSTEM_CLIENT_MESSAGE_ID);
        securityEvents.save(SecurityEvent.builder()
                .userId(null)
                .actorUserId(actorId)
                .eventType(SecurityEventType.ROLE_CREATED)
                .result(SecurityEventResult.SUCCESS)
                .description("Quản trị viên tạo vai trò")
                .ipAddress(ColumnText.truncate(client.ipAddress(), ColumnText.MAX_IP_LENGTH))
                .userAgent(ColumnText.truncate(client.userAgent(), ColumnText.MAX_USER_AGENT_LENGTH))
                .metadata(metadata)
                .build());
        return role;
    }

    /** Vi phạm {@code uq_roles_code} thành {@code ROLE_CODE_ALREADY_EXISTS}; lỗi toàn vẹn khác trả lại nguyên (thành 500). */
    static RuntimeException translate(DataIntegrityViolationException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof org.hibernate.exception.ConstraintViolationException cve
                    && CODE_INDEX.equals(cve.getConstraintName())) {
                return new ApiException(ErrorCode.ROLE_CODE_ALREADY_EXISTS);
            }
            if (t.getMessage() != null && t.getMessage().contains(CODE_INDEX)) {
                return new ApiException(ErrorCode.ROLE_CODE_ALREADY_EXISTS);
            }
        }
        return e;
    }
}
