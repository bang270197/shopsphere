package com.shopsphere.identity.mapper;

import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.dto.RegisterResponse;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Ánh xạ {@link User} sang {@link RegisterResponse}. Entity không bao giờ ra khỏi service; phone và passwordHash không
 * có trong đích nên không thể lộ. Danh sách vai trò do service truyền vào (entity không giữ quan hệ vai trò).
 */
@Mapper
public interface RegisterMapper {

    /** Dựng response đăng ký từ tài khoản vừa lưu và mã các vai trò đã gán. */
    @Mapping(target = "id", source = "user.id")
    @Mapping(target = "username", source = "user.username")
    @Mapping(target = "email", source = "user.email")
    @Mapping(target = "fullName", source = "user.fullName")
    @Mapping(target = "status", source = "user.status")
    @Mapping(target = "createdAt", source = "user.createdAt")
    @Mapping(target = "roles", source = "roles")
    RegisterResponse toRegisterResponse(User user, List<String> roles);
}
