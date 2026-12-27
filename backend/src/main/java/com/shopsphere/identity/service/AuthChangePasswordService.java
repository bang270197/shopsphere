package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.ChangePasswordRequest;
import com.shopsphere.identity.dto.ChangePasswordResponse;
import com.shopsphere.identity.dto.ClientContext;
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
 * Điều phối đổi mật khẩu (ticket 0034, ADR 0022). Kiểm khớp xác nhận trước (không cần DB), rồi giao việc ghi cho
 * {@link ChangePasswordWriter} (một transaction). Lớp này không {@code @Transactional} để bắt được cả lỗi mở/commit
 * transaction và đổi lỗi hạ tầng tạm thời của DB sang {@code SERVICE_UNAVAILABLE} (503), giống đăng xuất. Lỗi khác ném
 * nguyên ra {@code GlobalExceptionHandler} (500). Không log mật khẩu, bản băm hay thông điệp của exception hạ tầng.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AuthChangePasswordService {

    ChangePasswordWriter writer;

    /**
     * Đổi mật khẩu của người dùng đang đăng nhập.
     *
     * @param userId  id người dùng đã được xác thực (claim {@code sub})
     * @param request dữ liệu đã qua validation cấu trúc
     * @param client  thông tin client để ghi nhật ký bảo mật
     * @return thời điểm đổi và số phiên đã thu hồi
     * @throws ApiException {@code PASSWORD_MISMATCH}, {@code INVALID_ACCESS_TOKEN}, {@code ACCOUNT_NOT_ACTIVE},
     *                      {@code INVALID_CURRENT_PASSWORD}, {@code NEW_PASSWORD_SAME_AS_CURRENT} hoặc
     *                      {@code SERVICE_UNAVAILABLE} (DB tạm thời không dùng được)
     */
    public ChangePasswordResponse changePassword(UUID userId, ChangePasswordRequest request, ClientContext client) {
        // So khớp chính xác (không trim), cùng cách của đăng ký; chỉ xét sau khi cấu trúc đã hợp lệ.
        if (!request.newPassword().equals(request.confirmNewPassword())) {
            throw new ApiException(ErrorCode.PASSWORD_MISMATCH);
        }
        try {
            ChangePasswordResponse response = writer.change(userId, request, client);
            log.info("Đổi mật khẩu thành công: revokedSessions={}", response.revokedSessions());
            return response;
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            // Chỉ ghi loại lỗi: thông điệp của exception hạ tầng có thể chứa địa chỉ/URL hay dữ liệu của câu lệnh.
            log.error("Đổi mật khẩu không thực hiện được vì cơ sở dữ liệu tạm thời không khả dụng: {}",
                    e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }
}
