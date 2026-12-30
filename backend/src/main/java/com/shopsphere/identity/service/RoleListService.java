package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.RoleResponse;
import java.util.List;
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
 * Điều phối {@code GET /roles} (ticket 0043, ADR 0029). Quyền {@code role:read} kiểm bằng claim {@code perms} của access
 * token (không tra DB): {@code SecurityConfig} chặn trước controller, {@code @PreAuthorize} ở đây là lớp phòng thủ thứ hai.
 * Lớp này không {@code @Transactional} để đổi lỗi hạ tầng tạm thời của DB sang {@code SERVICE_UNAVAILABLE} (503); lỗi khác
 * ném nguyên (thành 500). Không log thông điệp của exception hạ tầng.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoleListService {

    RoleListReader reader;

    /**
     * Lấy toàn bộ vai trò chưa xóa mềm.
     *
     * @return danh sách vai trò theo {@code created_at, code} tăng dần; rỗng nếu không có vai trò nào
     * @throws ApiException {@code SERVICE_UNAVAILABLE} khi DB tạm thời không khả dụng
     */
    @PreAuthorize("hasAuthority('role:read')")
    public List<RoleResponse> list() {
        try {
            List<RoleResponse> result = reader.readAll();
            log.info("Xem danh sách vai trò: count={}", result.size());
            return result;
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            // Chỉ ghi loại lỗi: thông điệp của exception hạ tầng có thể chứa địa chỉ/URL hay giá trị tham số.
            log.error("Không đọc được danh sách vai trò vì cơ sở dữ liệu tạm thời không khả dụng: {}",
                    e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }
}
