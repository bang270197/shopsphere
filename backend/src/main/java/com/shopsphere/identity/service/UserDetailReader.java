package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.dto.UserDetailResponse;
import com.shopsphere.identity.mapper.UserDetailMapper;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phần đọc DB của {@code GET /users/{id}} (ticket 0039, ADR 0025), gói trong <b>một transaction chỉ đọc</b> để tài khoản
 * và vai trò nhất quán với nhau. Tách khỏi {@link UserDetailService} để việc đổi lỗi hạ tầng sang 503 nằm ngoài
 * transaction (cùng mẫu {@link CurrentUserReader}, {@link UserListReader}). Không ghi gì, không ghi sự kiện bảo mật.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class UserDetailReader {

    UserRepository users;
    RoleRepository roles;
    UserDetailMapper mapper;

    /**
     * Đọc chi tiết một tài khoản chưa xóa mềm cùng các vai trò hiệu lực (liên kết chưa thu hồi, vai trò chưa xóa mềm).
     * Mọi trạng thái ({@code ACTIVE}, {@code LOCKED}, {@code DISABLED}) đều được trả.
     *
     * @param id id tài khoản cần xem (đã được kiểm định dạng UUID)
     * @return chi tiết tài khoản; {@code roles} rỗng nếu không có vai trò hiệu lực
     * @throws ApiException {@code USER_NOT_FOUND} (404) nếu không có tài khoản hoặc đã xóa mềm
     */
    @Transactional(readOnly = true)
    public UserDetailResponse read(UUID id) {
        User user = users.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        List<String> roleCodes = roles.findEffectiveCodesByUserId(id);
        return mapper.toDetail(user, roleCodes);
    }
}
