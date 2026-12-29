package com.shopsphere.identity.mapper;

import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.dto.UserUpdateResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Ánh xạ {@link User} sang {@link UserUpdateResponse} cho {@code PATCH /users/{id}} (ticket 0041, ADR 0027). Đích chỉ có sáu
 * trường của hợp đồng nên vai trò, mốc tạo/đăng nhập, bản băm mật khẩu, bộ đếm, mốc khóa, mốc xóa mềm, version không thể lộ.
 */
@Mapper
public interface UserUpdateMapper {

    /** Dựng kết quả từ tài khoản sau cập nhật và số refresh token vừa bị thu hồi trong request. */
    @Mapping(target = "id", source = "user.id")
    @Mapping(target = "username", source = "user.username")
    @Mapping(target = "email", source = "user.email")
    @Mapping(target = "status", source = "user.status")
    @Mapping(target = "updatedAt", source = "user.updatedAt")
    @Mapping(target = "revokedSessions", source = "revokedSessions")
    UserUpdateResponse toUpdateResponse(User user, int revokedSessions);
}
