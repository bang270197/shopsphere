package com.shopsphere.identity.domain;

import com.shopsphere.common.persistence.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Một dòng nhật ký bảo mật chỉ ghi thêm (bảng {@code identity.user_security_events}); không sửa, không xóa mềm.
 * {@code userId} và {@code actorUserId} là cột thường (tham chiếu logic, không khóa ngoại) và có thể null.
 * Id và mốc {@code createdAt} kế thừa từ {@code CreatedAtEntity}. Tạo bằng builder; không có setter.
 */
@Entity
@Table(schema = "identity", name = "user_security_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SecurityEvent extends CreatedAtEntity {

    /** Id người dùng chịu tác động hoặc phát sinh sự kiện; null khi không xác định (đăng nhập sai với tài khoản lạ). */
    @Column(name = "user_id")
    private UUID userId;

    /** Id người thực hiện hành động (ví dụ ADMIN gán vai trò), có thể null. */
    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false)
    private SecurityEventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SecurityEventResult result;

    @Column(name = "ip_address")
    private String ipAddress;

    @Column(name = "user_agent")
    private String userAgent;

    @Column
    private String description;

    /** Thông tin bổ sung không nhạy cảm dạng JSON (không bao giờ chứa mật khẩu, token hay bản băm). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> metadata = new HashMap<>();

    /**
     * Tạo sự kiện. {@code createdAt} null nghĩa là để lúc lưu tự đặt; chỉ truyền khi cần kiểm soát thứ tự thời gian (test).
     * {@code metadata} null được coi là rỗng.
     */
    @Builder
    private SecurityEvent(UUID userId, UUID actorUserId, @NonNull SecurityEventType eventType,
            @NonNull SecurityEventResult result, String ipAddress, String userAgent, String description,
            Map<String, Object> metadata, Instant createdAt) {
        super(createdAt);
        this.userId = userId;
        this.actorUserId = actorUserId;
        this.eventType = eventType;
        this.result = result;
        this.ipAddress = ipAddress;
        this.userAgent = userAgent;
        this.description = description;
        this.metadata = metadata == null ? new HashMap<>() : new HashMap<>(metadata);
    }
}
