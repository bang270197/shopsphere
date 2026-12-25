package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.LogoutResponse;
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
 * Điều phối đăng xuất mọi thiết bị (ticket 0032, ADR 0020). Idempotent: gọi lại vẫn thành công với 0 phiên. Việc ghi nằm
 * trong {@link LogoutWriter} (một transaction); lớp này không {@code @Transactional} để bắt được cả lỗi mở/commit
 * transaction và đổi lỗi hạ tầng tạm thời của DB sang {@code SERVICE_UNAVAILABLE} (503), giống đăng nhập. Lỗi khác ném
 * nguyên ra {@code GlobalExceptionHandler} (500). Không log token, cookie hay thông điệp của exception hạ tầng.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AuthLogoutService {

    LogoutWriter writer;

    /**
     * Đăng xuất người dùng khỏi mọi thiết bị.
     *
     * @param userId id người dùng đã được xác thực (claim {@code sub})
     * @param client thông tin client để ghi nhật ký bảo mật
     * @return thông điệp và số phiên đã thu hồi
     * @throws ApiException {@code SERVICE_UNAVAILABLE} (503) khi DB tạm thời không dùng được
     */
    public LogoutResponse logout(UUID userId, ClientContext client) {
        try {
            int revoked = writer.revokeAll(userId, client);
            log.info("Đăng xuất mọi thiết bị: revokedSessions={}", revoked);
            return new LogoutResponse(LogoutResponse.MESSAGE, revoked);
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            // Chỉ ghi loại lỗi: thông điệp của exception hạ tầng có thể chứa địa chỉ/URL hay dữ liệu của câu lệnh.
            log.error("Đăng xuất không thực hiện được vì cơ sở dữ liệu tạm thời không khả dụng: {}",
                    e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }
}
