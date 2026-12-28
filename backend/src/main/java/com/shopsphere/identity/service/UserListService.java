package com.shopsphere.identity.service;

import com.shopsphere.common.api.PagedResponse;
import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.UserListItemResponse;
import com.shopsphere.identity.dto.UserListQuery;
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
 * Điều phối {@code GET /users} (ticket 0038, ADR 0024). Quyền {@code user:read} kiểm bằng claim {@code perms} của access
 * token (không tra DB mỗi request): {@code SecurityConfig} chặn trước controller, {@code @PreAuthorize} ở đây là lớp
 * phòng thủ thứ hai. Việc đọc nằm trong {@link UserListReader} (một transaction chỉ đọc); lớp này không
 * {@code @Transactional} để bắt được cả lỗi mở/commit transaction và đổi lỗi hạ tầng tạm thời của DB sang
 * {@code SERVICE_UNAVAILABLE} (503). Lỗi khác ném nguyên (thành 500). Không log từ khóa hay thông điệp exception hạ tầng.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class UserListService {

    UserListReader reader;

    /**
     * Lấy một trang danh sách user.
     *
     * @param query tham số đã validate
     * @return trang user kèm thông tin phân trang
     * @throws ApiException {@code SERVICE_UNAVAILABLE} khi DB tạm thời không khả dụng
     */
    @PreAuthorize("hasAuthority('user:read')")
    public PagedResponse<UserListItemResponse> list(UserListQuery query) {
        try {
            PagedResponse<UserListItemResponse> result = reader.read(query);
            log.info("Liệt kê user: page={}, size={}, trả về={}, tổng={}", query.page(), query.size(),
                    result.items().size(), result.pagination().totalElements());
            return result;
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            // Chỉ ghi loại lỗi: thông điệp của exception hạ tầng có thể chứa địa chỉ/URL hay giá trị tham số.
            log.error("Không liệt kê được user vì cơ sở dữ liệu tạm thời không khả dụng: {}",
                    e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }
}
