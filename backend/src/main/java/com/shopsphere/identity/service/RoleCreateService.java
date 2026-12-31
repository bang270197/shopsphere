package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.CreateRoleRequest;
import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.mapper.RoleMapper;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.log4j.Log4j2;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Điều phối {@code POST /api/v1/roles} (ticket 0044, ADR 0030). Quyền {@code role:manage} kiểm bằng claim {@code perms} của access
 * token (không tra DB mỗi request): {@code SecurityConfig} chặn trước controller, {@code @PreAuthorize} ở đây là lớp phòng thủ thứ
 * hai. Việc ghi nằm trong {@link RoleCreateWriter} (một transaction); lớp này không {@code @Transactional} để bắt được cả lỗi
 * mở/commit transaction và đổi lỗi hạ tầng tạm thời của DB sang {@code SERVICE_UNAVAILABLE} (503). {@link ApiException} nghiệp vụ
 * và lỗi khác ném nguyên (lỗi khác thành 500). Chỉ log id vai trò, không log thông điệp của exception hạ tầng.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoleCreateService {

    RoleCreateWriter writer;
    RoleMapper mapper;

    /**
     * Tạo một vai trò tùy chỉnh.
     *
     * @param actorId id người thực hiện (claim {@code sub})
     * @param request nội dung đã chuẩn hóa và kiểm
     * @param client  thông tin client để ghi nhật ký bảo mật
     * @return vai trò đã tạo (cùng {@link RoleResponse} với {@code GET /roles})
     * @throws ApiException {@code ROLE_CODE_ALREADY_EXISTS} (409); {@code SERVICE_UNAVAILABLE} (503) khi DB tạm thời không khả dụng
     */
    @PreAuthorize("hasAuthority('role:manage')")
    public RoleResponse create(UUID actorId, CreateRoleRequest request, ClientContext client) {
        try {
            Role role = writer.create(actorId, request, client);
            log.info("Tạo vai trò: roleId={}", role.getId());
            return mapper.toResponse(role);
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            log.error("Không tạo được vai trò vì cơ sở dữ liệu tạm thời không khả dụng: {}", e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }
}
