package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.dto.UpdateRoleRequest;
import com.shopsphere.identity.mapper.RoleMapper;
import jakarta.persistence.OptimisticLockException;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.log4j.Log4j2;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Điều phối {@code PATCH /api/v1/roles/{id}} (ticket 0045, ADR 0031). Quyền {@code role:manage} kiểm bằng claim {@code perms} của
 * access token (không tra DB mỗi request): {@code SecurityConfig} chặn trước controller, {@code @PreAuthorize} ở đây là lớp phòng
 * thủ thứ hai. Việc ghi nằm trong {@link RoleUpdateWriter} (một transaction); lớp này không {@code @Transactional} để bắt được cả lỗi
 * mở/commit transaction: lỗi khóa lạc quan thành {@code ROLE_UPDATE_CONFLICT} (409), lỗi hạ tầng tạm thời của DB thành
 * {@code SERVICE_UNAVAILABLE} (503). Chỉ log id vai trò và tên trường đổi, không log giá trị hay thông điệp exception hạ tầng.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoleUpdateService {

    RoleUpdateWriter writer;
    RoleMapper mapper;

    /**
     * Kiểm vai trò đích tồn tại và không phải vai trò hệ thống, trước khi ghi (ADR 0031 điểm 4: sau khi body đã hợp lệ).
     *
     * @param roleId id vai trò đích (đã kiểm định dạng UUID)
     * @throws ApiException {@code ROLE_NOT_FOUND} (404), {@code SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED} (403), {@code SERVICE_UNAVAILABLE} (503)
     */
    @PreAuthorize("hasAuthority('role:manage')")
    public void requireUpdatable(UUID roleId) {
        try {
            writer.requireUpdatable(roleId);
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            log.error("Không kiểm tra được vai trò đích vì cơ sở dữ liệu tạm thời không khả dụng: {}",
                    e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    /**
     * Sửa một vai trò tùy chỉnh.
     *
     * @param actorId id người thực hiện (claim {@code sub})
     * @param roleId  id vai trò đích (đã kiểm định dạng UUID)
     * @param request nội dung đã chuẩn hóa và kiểm
     * @param client  thông tin client để ghi nhật ký bảo mật
     * @return vai trò sau khi sửa (cùng {@link RoleResponse} với {@code GET /roles})
     * @throws ApiException lỗi nghiệp vụ của {@link RoleUpdateWriter}; {@code ROLE_UPDATE_CONFLICT} (409) khi đua ghi;
     *                      {@code SERVICE_UNAVAILABLE} (503) khi DB tạm thời không khả dụng
     */
    @PreAuthorize("hasAuthority('role:manage')")
    public RoleResponse update(UUID actorId, UUID roleId, UpdateRoleRequest request, ClientContext client) {
        try {
            Role role = writer.update(actorId, roleId, request, client);
            log.info("Sửa vai trò: roleId={}, fields={}", role.getId(), request);
            return mapper.toResponse(role);
        } catch (ObjectOptimisticLockingFailureException | OptimisticLockException e) {
            log.warn("Xung đột khóa lạc quan khi sửa vai trò: roleId={}", roleId);
            throw new ApiException(ErrorCode.ROLE_UPDATE_CONFLICT);
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            log.error("Không sửa được vai trò vì cơ sở dữ liệu tạm thời không khả dụng: {}", e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }
}
