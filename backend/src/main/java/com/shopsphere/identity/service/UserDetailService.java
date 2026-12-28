package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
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
 * Điều phối {@code GET /users/{id}} (ticket 0039, ADR 0025). Quyền {@code user:read} kiểm bằng claim {@code perms} của
 * access token (không tra DB mỗi request): {@code SecurityConfig} chặn trước controller, {@code @PreAuthorize} ở đây là lớp
 * phòng thủ thứ hai. Việc đọc nằm trong {@link UserDetailReader} (một transaction chỉ đọc); lớp này không
 * {@code @Transactional} để bắt được cả lỗi mở/commit transaction và đổi lỗi hạ tầng tạm thời của DB sang
 * {@code SERVICE_UNAVAILABLE} (503). {@link ApiException} nghiệp vụ (404) và lỗi khác ném nguyên (lỗi khác thành 500).
 * Không log thông điệp của exception hạ tầng.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class UserDetailService {

    UserDetailReader reader;

    /**
     * Lấy chi tiết một user.
     *
     * @param id id user cần xem (đã được kiểm định dạng UUID)
     * @return chi tiết user
     * @throws ApiException {@code USER_NOT_FOUND} nếu không có hoặc đã xóa mềm; {@code SERVICE_UNAVAILABLE} khi DB tạm thời không khả dụng
     */
    @PreAuthorize("hasAuthority('user:read')")
    public UserDetailResponse getById(UUID id) {
        try {
            UserDetailResponse result = reader.read(id);
            log.info("Xem chi tiết user: targetId={}, status={}", result.id(), result.status());
            return result;
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            // Chỉ ghi loại lỗi: thông điệp của exception hạ tầng có thể chứa địa chỉ/URL hay giá trị tham số.
            log.error("Không đọc được chi tiết user vì cơ sở dữ liệu tạm thời không khả dụng: {}",
                    e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }
}
