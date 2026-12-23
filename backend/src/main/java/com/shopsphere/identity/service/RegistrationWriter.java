package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserRole;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.RegisterRequest;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import com.shopsphere.identity.repository.UserRoleRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phần ghi DB của đăng ký, gom trong <b>một transaction</b>: user, gán vai trò, sự kiện {@code USER_REGISTERED}. Tách
 * khỏi {@link AuthRegistrationService} để việc băm BCrypt (chậm) nằm ngoài transaction mà vẫn dùng được proxy
 * {@code @Transactional} (gọi nội bộ cùng class sẽ không qua proxy). Lỗi ở bất kỳ bước nào làm rollback toàn bộ.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RegistrationWriter {

    /** Tên unique index của username (V4); vi phạm nó nghĩa là username vừa bị request khác chiếm. */
    static final String USERNAME_INDEX = "ux_users_username_lower";

    /** Tên unique index của email (V4). */
    static final String EMAIL_INDEX = "ux_users_email_lower";

    /** Cột {@code user_security_events.user_agent} dài tối đa 500. */
    private static final int MAX_USER_AGENT_LENGTH = 500;

    UserRepository users;
    UserRoleRepository userRoles;
    SecurityEventRepository securityEvents;
    Clock clock;

    /**
     * Tạo user {@code ACTIVE} (đặt {@code passwordChangedAt} theo đồng hồ), gán vai trò (người gán rỗng) và ghi sự kiện
     * thành công. Dùng {@code saveAndFlush} để lỗi unique của DB lộ ra ngay tại đây và được dịch sang 409 theo tên chỉ
     * mục (lớp bảo vệ cuối khi hai request đồng thời cùng vượt qua bước kiểm trùng).
     *
     * @param passwordHash bản băm BCrypt đã tính ngoài transaction
     * @return tài khoản đã lưu
     */
    @Transactional
    public User register(RegisterRequest request, String passwordHash, Role role, ClientContext client) {
        User user = new User(request.username(), request.email(), passwordHash, request.fullName(), request.phone());
        user.changePassword(passwordHash, Instant.now(clock));
        try {
            user = users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw translate(e);
        }
        userRoles.save(new UserRole(user.getId(), role.getId(), null));
        securityEvents.save(SecurityEvent.builder()
                .userId(user.getId())
                .eventType(SecurityEventType.USER_REGISTERED)
                .result(SecurityEventResult.SUCCESS)
                .ipAddress(client.ipAddress())
                .userAgent(truncate(client.userAgent()))
                .metadata(metadata(role, client))
                .build());
        return user;
    }

    /**
     * Đổi lỗi toàn vẹn dữ liệu thành lỗi nghiệp vụ theo <b>tên chỉ mục</b> bị vi phạm; không nhận ra thì trả lại chính
     * lỗi gốc (sẽ thành 500 ở {@code GlobalExceptionHandler}). Ưu tiên tên ràng buộc do Hibernate cung cấp, nếu không có
     * thì tìm tên chỉ mục trong thông điệp của chuỗi nguyên nhân.
     */
    static RuntimeException translate(DataIntegrityViolationException e) {
        String index = null;
        for (Throwable t = e; t != null && index == null; t = t.getCause()) {
            if (t instanceof ConstraintViolationException cve && cve.getConstraintName() != null) {
                index = cve.getConstraintName();
            }
        }
        if (index == null) {
            for (Throwable t = e; t != null && index == null; t = t.getCause()) {
                String message = t.getMessage();
                if (message != null && message.contains(USERNAME_INDEX)) {
                    index = USERNAME_INDEX;
                } else if (message != null && message.contains(EMAIL_INDEX)) {
                    index = EMAIL_INDEX;
                }
            }
        }
        if (index != null && index.endsWith(USERNAME_INDEX)) {
            return new ApiException(ErrorCode.USERNAME_ALREADY_EXISTS);
        }
        if (index != null && index.endsWith(EMAIL_INDEX)) {
            return new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }
        return e;
    }

    /**
     * Metadata của sự kiện: {@code role} và {@code clientMessageId} của request (giá trị client hợp lệ do bộ lọc
     * đặt; request không có mã hợp lệ đã bị bộ lọc từ chối 400 nên không tới đây) <b>luôn có</b>; không ghi requestId. Nếu ngữ cảnh không đi qua bộ lọc
     * (không có mã) thì ghi {@code system}, cùng giá trị mặc định của mẫu log.
     */
    private static Map<String, Object> metadata(Role role, ClientContext client) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("role", role.getCode());
        metadata.put("clientMessageId", client.clientMessageId() != null ? client.clientMessageId()
                : CorrelationKeys.SYSTEM_CLIENT_MESSAGE_ID);
        return metadata;
    }

    /** Cắt user-agent còn tối đa 500 ký tự cho vừa cột; {@code null} giữ nguyên. */
    private static String truncate(String userAgent) {
        if (userAgent == null || userAgent.length() <= MAX_USER_AGENT_LENGTH) {
            return userAgent;
        }
        return userAgent.substring(0, MAX_USER_AGENT_LENGTH);
    }
}
