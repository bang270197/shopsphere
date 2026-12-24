package com.shopsphere.identity.mapper;

import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.dto.LoginUserResponse;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Ánh xạ {@link User} sang {@link LoginUserResponse}. Đích chỉ có các trường của hợp đồng nên passwordHash, bộ đếm,
 * mốc khóa, họ tên, số điện thoại không thể lộ. Vai trò do service truyền vào (entity không giữ quan hệ vai trò).
 */
@Mapper
public interface LoginMapper {

    /** Dựng thông tin người dùng của response đăng nhập từ tài khoản và mã các vai trò hiệu lực. */
    @Mapping(target = "id", source = "user.id")
    @Mapping(target = "username", source = "user.username")
    @Mapping(target = "email", source = "user.email")
    @Mapping(target = "status", source = "user.status")
    @Mapping(target = "roles", source = "roles")
    LoginUserResponse toLoginUserResponse(User user, List<String> roles);
}
