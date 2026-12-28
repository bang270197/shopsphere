package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.UpdateUserRequest;
import com.shopsphere.identity.dto.UserDetailResponse;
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
 * Điều phối {@code PATCH /users/{id}} (ticket 0040, ADR 0026). Quyền {@code user:update} kiểm bằng claim {@code perms} của
 * access token (không tra DB mỗi request): {@code SecurityConfig} chặn trước controller, {@code @PreAuthorize} ở đây là lớp
 * phòng thủ thứ hai. Việc ghi nằm trong {@link UserUpdateWriter} (một transaction); lớp này không {@code @Transactional} để
 * bắt được cả lỗi mở/commit transaction và đổi lỗi hạ tầng tạm thời của DB sang {@code SERVICE_UNAVAILABLE} (503).
 * {@link ApiException} nghiệp vụ và lỗi khác ném nguyên (lỗi khác thành 500). Chỉ log id và loại thay đổi, không log
 * username, email hay thông điệp của exception hạ tầng.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class UserUpdateService {

    UserUpdateWriter writer;

    /**
     * Cập nhật một user.
     *
     * @param actorId  id người thực hiện (claim {@code sub})
     * @param targetId id user đích (đã kiểm định dạng UUID)
     * @param request  nội dung đã chuẩn hóa và kiểm
     * @param client   thông tin client để ghi nhật ký bảo mật
     * @return chi tiết user sau cập nhật
     * @throws ApiException lỗi nghiệp vụ của {@link UserUpdateWriter}; {@code SERVICE_UNAVAILABLE} khi DB tạm thời không khả dụng
     */
    @PreAuthorize("hasAuthority('user:update')")
    public UserDetailResponse update(UUID actorId, UUID targetId, UpdateUserRequest request, ClientContext client) {
        try {
            UserDetailResponse result = writer.update(actorId, targetId, request, client);
            log.info("Cập nhật user: targetId={}, fields={}, status={}", result.id(), request, result.status());
            return result;
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            // Chỉ ghi loại lỗi: thông điệp của exception hạ tầng có thể chứa địa chỉ/URL hay giá trị tham số.
            log.error("Không cập nhật được user vì cơ sở dữ liệu tạm thời không khả dụng: {}",
                    e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }
}
