package com.shopsphere.identity.mapper;

import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.dto.UserDetailResponse;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Ánh xạ {@link User} sang {@link UserDetailResponse} (ticket 0039). Đích chỉ có các trường của hợp đồng nên
 * passwordHash, bộ đếm, mốc khóa, mốc xóa mềm, version không thể lộ. Vai trò do reader truyền vào (entity không giữ quan hệ).
 */
@Mapper
public interface UserDetailMapper {

    /** Dựng chi tiết từ tài khoản và mã các vai trò hiệu lực. */
    @Mapping(target = "id", source = "user.id")
    @Mapping(target = "username", source = "user.username")
    @Mapping(target = "email", source = "user.email")
    @Mapping(target = "status", source = "user.status")
    @Mapping(target = "roles", source = "roles")
    @Mapping(target = "createdAt", source = "user.createdAt")
    @Mapping(target = "updatedAt", source = "user.updatedAt")
    @Mapping(target = "lastLoginAt", source = "user.lastLoginAt")
    @Mapping(target = "passwordChangedAt", source = "user.passwordChangedAt")
    UserDetailResponse toDetail(User user, List<String> roles);
}
