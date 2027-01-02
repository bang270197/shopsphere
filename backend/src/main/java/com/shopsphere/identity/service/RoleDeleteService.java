package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.DeleteRoleResponse;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PessimisticLockException;
import jakarta.persistence.LockTimeoutException;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.log4j.Log4j2;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Điều phối {@code DELETE /api/v1/roles/{id}} (ticket 0046, ADR 0032). Quyền {@code role:manage} kiểm bằng claim {@code perms} của
 * access token (không tra DB mỗi request): {@code SecurityConfig} chặn trước controller, {@code @PreAuthorize} ở đây là lớp phòng thủ
 * thứ hai. Việc ghi nằm trong {@link RoleDeleteWriter} (một transaction); lớp này không {@code @Transactional} để bắt được cả lỗi
 * mở/commit transaction. Lỗi đồng thời <b>xác định được</b> (không lấy được khóa/hết thời gian chờ khóa, deadlock, khóa lạc quan) →
 * {@code ROLE_DELETE_CONFLICT} (409); lỗi hạ tầng tạm thời khác → {@code SERVICE_UNAVAILABLE} (503); lỗi còn lại ném nguyên (thành 500),
 * không đổi mọi lỗi DB thành conflict. Chỉ log id vai trò, không log thông điệp exception hạ tầng.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoleDeleteService {

    RoleDeleteWriter writer;

    /**
     * Xóa mềm một vai trò tùy chỉnh.
     *
     * @param actorId id người thực hiện (claim {@code sub})
     * @param roleId  id vai trò đích (đã kiểm định dạng UUID)
     * @param client  thông tin client để ghi nhật ký bảo mật
     * @return kết quả gọn (id, deleted, deletedAt)
     * @throws ApiException lỗi nghiệp vụ của {@link RoleDeleteWriter}; {@code ROLE_DELETE_CONFLICT} (409) khi xung đột đồng thời;
     *                      {@code SERVICE_UNAVAILABLE} (503) khi DB tạm thời không khả dụng
     */
    @PreAuthorize("hasAuthority('role:manage')")
    public DeleteRoleResponse delete(UUID actorId, UUID roleId, ClientContext client) {
        try {
            DeleteRoleResponse result = writer.delete(actorId, roleId, client);
            log.info("Xóa mềm vai trò: roleId={}", result.id());
            return result;
        } catch (PessimisticLockingFailureException | ObjectOptimisticLockingFailureException | OptimisticLockException
                | PessimisticLockException | LockTimeoutException e) {
            // PessimisticLockingFailureException gồm CannotAcquireLockException (55P03) và DeadlockLoserDataAccessException (40P01);
            // phải bắt trước TransientDataAccessException (lớp cha của chúng). Chỉ ghi loại lỗi, không ghi thông điệp.
            log.warn("Xung đột đồng thời khi xóa vai trò: roleId={}, cause={}", roleId, e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.ROLE_DELETE_CONFLICT);
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            log.error("Không xóa được vai trò vì cơ sở dữ liệu tạm thời không khả dụng: {}", e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }
}
