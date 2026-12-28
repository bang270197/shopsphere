package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.LoginRequest;
import com.shopsphere.identity.dto.LoginResponse;
import com.shopsphere.identity.dto.LoginResult;
import com.shopsphere.identity.dto.LoginUserResponse;
import com.shopsphere.identity.mapper.LoginMapper;
import com.shopsphere.identity.repository.UserRepository;
import jakarta.annotation.PostConstruct;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import lombok.extern.log4j.Log4j2;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Điều phối đăng nhập (ticket 0031, ADR 0019; Login v2.0 ticket 0035, ADR 0023). Thứ tự cố định: (1) cấu trúc đã được kiểm ở controller; (1b) xác thực và tiêu thụ CAPTCHA; (2) tìm user theo
 * identifier; (3) BCrypt <b>ngoài transaction</b> (so với bản băm thật, hoặc bản băm giả khi không tìm thấy để thời gian
 * phản hồi không lộ tài khoản có tồn tại hay không); (4) {@link LoginWriter} khóa dòng, kiểm lại trạng thái và quyết
 * định trong transaction ngắn; (5) phát access token. Phương thức này cố ý <b>không</b> {@code @Transactional} để không
 * giữ kết nối DB trong lúc băm. Mọi thất bại xác thực (không có user, sai mật khẩu, xóa mềm, {@code DISABLED}, đang khóa
 * mà sai mật khẩu) cùng một lỗi {@code INVALID_CREDENTIALS}. Không bao giờ log mật khẩu, bản băm, token hay identifier;
 * log chỉ có mã lý do và {@code userId} khi đã biết.
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AuthLoginService {

    UserRepository users;
    PasswordEncoder passwordEncoder;
    LoginWriter writer;
    JwtTokenService jwtTokens;
    LoginMapper mapper;
    CaptchaService captchaService;

    /** Bản băm BCrypt giả (cùng cost với bản thật) dùng khi không tìm thấy user; tính một lần lúc khởi động. */
    @NonFinal
    String dummyHash;

    /** Tính bản băm giả của một chuỗi ngẫu nhiên bằng chính {@link PasswordEncoder} (cùng cost) để so sánh giả. */
    @PostConstruct
    void init() {
        dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * Đăng nhập bằng identifier và mật khẩu.
     *
     * @param request dữ liệu đã qua validation cấu trúc (identifier đã cắt khoảng trắng)
     * @param client  thông tin client để ghi nhật ký bảo mật và refresh token
     * @return access token và thông tin người dùng (JSON), kèm refresh token thô cho cookie
     * @throws ApiException {@code CAPTCHA_REQUIRED}/{@code CAPTCHA_INVALID} (400), {@code INVALID_CREDENTIALS} (401), {@code ACCOUNT_TEMPORARILY_LOCKED} (423) hoặc
     *                      {@code SERVICE_UNAVAILABLE} (503) khi DB tạm thời không dùng được
     */
    public LoginResult login(LoginRequest request, ClientContext client) {
        try {
            return authenticate(request, client);
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                | TransientDataAccessException e) {
            // Chỉ ghi loại lỗi: thông điệp của exception hạ tầng có thể chứa địa chỉ/URL hay dữ liệu của câu lệnh.
            log.error("Đăng nhập không thực hiện được vì cơ sở dữ liệu tạm thời không khả dụng: {}",
                    e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    /** Luồng xác thực chính, xem Javadoc lớp. */
    private LoginResult authenticate(LoginRequest request, ClientContext client) {
        // CAPTCHA kiểm và tiêu thụ TRƯỚC khi đụng DB người dùng (ADR 0023 điểm 8): sai không tăng đếm sai, không khóa,
        // không ghi sự kiện, nên không dùng CAPTCHA sai để khóa tài khoản người khác.
        captchaService.verifyAndConsume(request.captchaId(), request.captchaAnswer());
        Optional<User> found = users.findByIdentifier(request.identifier());
        if (found.isEmpty()) {
            passwordEncoder.matches(request.password(), dummyHash); // chỉ để cân bằng thời gian; kết quả bỏ đi
            log.warn("Đăng nhập thất bại: lý do=USER_NOT_FOUND");
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        User user = found.get();
        boolean passwordMatches = passwordEncoder.matches(request.password(), user.getPasswordHash());
        LoginOutcome outcome = writer.apply(user.getId(), passwordMatches, client);
        switch (outcome.kind()) {
            case SUCCESS -> {
                return success(outcome);
            }
            case ACCOUNT_LOCKED -> {
                log.warn("Đăng nhập thất bại: lý do=LOCKED, userId={}", user.getId());
                throw new ApiException(ErrorCode.ACCOUNT_TEMPORARILY_LOCKED);
            }
            default -> {
                log.warn("Đăng nhập thất bại: lý do=REJECTED, userId={}", user.getId());
                throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
            }
        }
    }

    /** Dựng kết quả thành công: phát access token từ vai trò/quyền đã nạp trong transaction, ánh xạ user sang DTO. */
    private LoginResult success(LoginOutcome outcome) {
        User user = outcome.user();
        JwtTokenService.AccessToken token = jwtTokens.issue(user.getId(), outcome.roles(), outcome.permissions());
        LoginUserResponse userResponse = mapper.toLoginUserResponse(user, outcome.roles());
        LoginResponse body = new LoginResponse(token.value(), LoginResponse.BEARER, token.expiresInSeconds(),
                userResponse);
        return new LoginResult(body, outcome.refreshToken().rawToken(), outcome.refreshToken().lifetime());
    }
}
