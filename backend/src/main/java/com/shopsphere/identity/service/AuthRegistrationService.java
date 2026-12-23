package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.SystemRole;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.RegisterRequest;
import com.shopsphere.identity.dto.RegisterResponse;
import com.shopsphere.identity.mapper.RegisterMapper;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.log4j.Log4j2;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Nghiệp vụ đăng ký tài khoản CUSTOMER (ticket 0028, ADR 0015). Thứ tự: khớp mật khẩu, trùng username, trùng email,
 * kiểm vai trò CUSTOMER, băm BCrypt, rồi ghi DB trong một transaction ({@link RegistrationWriter}). Phương thức này cố ý
 * <b>không</b> {@code @Transactional}: băm BCrypt chậm nên không giữ kết nối DB trong lúc băm. Không audit đăng ký thất
 * bại. Không bao giờ log mật khẩu hay bản băm.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AuthRegistrationService {

    UserRepository users;
    RoleRepository roles;
    PasswordEncoder passwordEncoder;
    RegistrationWriter writer;
    RegisterMapper mapper;

    /**
     * Đăng ký một tài khoản CUSTOMER mới.
     *
     * @param request dữ liệu đã qua validation cấu trúc (đã cắt khoảng trắng các trường hồ sơ)
     * @param client  thông tin client để ghi nhật ký bảo mật
     * @return thông tin tài khoản vừa tạo (không có dữ liệu nhạy cảm)
     * @throws ApiException {@code PASSWORD_MISMATCH}, {@code USERNAME_ALREADY_EXISTS}, {@code EMAIL_ALREADY_EXISTS}
     *                      hoặc {@code INTERNAL_SERVER_ERROR} khi thiếu cấu hình vai trò CUSTOMER
     */
    public RegisterResponse register(RegisterRequest request, ClientContext client) {
        // So khớp chính xác (không trim): chỉ xét sau khi cấu trúc đã hợp lệ vì validation chạy ở controller.
        if (!request.password().equals(request.confirmPassword())) {
            throw new ApiException(ErrorCode.PASSWORD_MISMATCH);
        }
        if (users.existsUsernameIncludingDeleted(request.username())) {
            throw new ApiException(ErrorCode.USERNAME_ALREADY_EXISTS);
        }
        if (users.existsEmailIncludingDeleted(request.email())) {
            throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }
        // Kiểm vai trò trước khi băm và trước khi tạo user: thiếu cấu hình thì không tốn CPU và không để lại user mồ côi.
        Role customer = roles.findByCodeAndDeletedAtIsNull(SystemRole.CUSTOMER.getCode())
                .filter(Role::isAssignable)
                .orElseThrow(() -> {
                    log.error("Cấu hình sai: vai trò {} thiếu, đã bị xóa mềm hoặc không được phép gán; không thể đăng ký",
                            SystemRole.CUSTOMER.getCode());
                    return new ApiException(ErrorCode.INTERNAL_SERVER_ERROR);
                });
        String passwordHash = passwordEncoder.encode(request.password());
        User created = writer.register(request, passwordHash, customer, client);
        log.info("Đăng ký tài khoản thành công: userId={}", created.getId());
        return mapper.toRegisterResponse(created, List.of(customer.getCode()));
    }
}
