package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.CurrentUserResponse;
import com.shopsphere.identity.mapper.CurrentUserMapper;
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
 * Phần đọc DB của {@code GET /auth/me} (ticket 0033, ADR 0021), gói trong <b>một transaction chỉ đọc</b> để tài khoản và
 * vai trò nhất quán với nhau. Tách khỏi {@link AuthCurrentUserService} để việc đổi lỗi hạ tầng sang 503 nằm ngoài
 * transaction (lỗi mở/commit cũng bị bắt), cùng mẫu {@link LogoutWriter}. Không ghi gì, không ghi sự kiện bảo mật.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class CurrentUserReader {

    UserRepository users;
    RoleRepository roles;
    CurrentUserMapper mapper;

    /**
     * Đọc hồ sơ và vai trò hiện hành của người dùng.
     *
     * @param userId id người dùng (claim {@code sub}), không bao giờ lấy từ client
     * @return hồ sơ kèm mã vai trò đọc từ DB (không dùng claim {@code roles} của JWT)
     * @throws ApiException {@code INVALID_ACCESS_TOKEN} (401) nếu không có bản ghi; {@code ACCOUNT_NOT_ACTIVE} (403) nếu
     *                      đã xóa mềm hoặc {@code status} khác {@code ACTIVE}. Khóa tạm ({@code locked_until}) không chặn
     */
    @Transactional(readOnly = true)
    public CurrentUserResponse read(UUID userId) {
        User user = users.findByIdIncludingDeleted(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_ACCESS_TOKEN));
        if (user.getDeletedAt() != null || user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }
        List<String> roleCodes = roles.findEffectiveCodesByUserId(userId);
        return mapper.toCurrentUserResponse(user, roleCodes);
    }
}
