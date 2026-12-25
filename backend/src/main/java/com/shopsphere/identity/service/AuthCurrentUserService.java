package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.CurrentUserResponse;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.log4j.Log4j2;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Điều phối {@code GET /auth/me} (ticket 0033, ADR 0021). Việc đọc nằm trong {@link CurrentUserReader} (một transaction
 * chỉ đọc); lớp này không {@code @Transactional} để bắt được cả lỗi mở/commit transaction và đổi lỗi hạ tầng tạm thời của
 * DB sang {@code SERVICE_UNAVAILABLE} (503), giống đăng xuất. {@link ApiException} nghiệp vụ (401/403) và lỗi khác ném
 * nguyên ra {@code GlobalExceptionHandler} (lỗi khác thành 500). Không log thông điệp của exception hạ tầng.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AuthCurrentUserService {

    CurrentUserReader reader;

    /**
     * Lấy thông tin người dùng hiện tại.
     *
     * @param userId id người dùng đã được xác thực (claim {@code sub})
     * @return hồ sơ và vai trò hiện hành
     * @throws ApiException {@code INVALID_ACCESS_TOKEN}, {@code ACCOUNT_NOT_ACTIVE} hoặc {@code SERVICE_UNAVAILABLE}
     */
    public CurrentUserResponse getCurrentUser(UUID userId) {
        try {
            return reader.read(userId);
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            // Chỉ ghi loại lỗi: thông điệp của exception hạ tầng có thể chứa địa chỉ/URL hay dữ liệu của câu lệnh.
            log.error("Không đọc được thông tin người dùng vì cơ sở dữ liệu tạm thời không khả dụng: {}",
                    e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }
}
