package com.shopsphere.identity.domain;

import com.shopsphere.common.persistence.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import lombok.ToString;

/**
 * Một refresh token đã phát hành (bảng {@code identity.refresh_tokens}, ADR 0013). Chỉ giữ bản băm SHA-256 của token
 * ({@code tokenHash}); việc băm do service làm. Các token cùng một chuỗi xoay vòng chung {@code familyId}.
 * <p>
 * Không xóa mềm và không có {@code @SQLRestriction}: token bị vô hiệu bằng {@code revokedAt}, và các bản ghi đã thu hồi
 * phải còn đọc được để phát hiện việc dùng lại token đã bị thay thế. {@code replacedBy} là tham chiếu logic, không FK.
 * Thời điểm hiện tại luôn do người gọi truyền vào.
 */
@Entity
@Table(schema = "identity", name = "refresh_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@ToString(callSuper = true, onlyExplicitlyIncluded = true)
public class RefreshToken extends CreatedAtEntity {

    /** Id người dùng sở hữu token (FK tới {@code users}). */
    @Column(name = "user_id", nullable = false, updatable = false)
    @ToString.Include
    private UUID userId;

    /** Id chuỗi xoay vòng; mọi token sinh ra từ cùng một lần đăng nhập có cùng giá trị. */
    @Column(name = "family_id", nullable = false, updatable = false)
    @ToString.Include
    private UUID familyId;

    /** Bản băm SHA-256 (hex, 64 ký tự) của token; nhạy cảm nên không được in ra {@code toString}. */
    @Column(name = "token_hash", nullable = false, updatable = false)
    private String tokenHash;

    /** Mốc hết hạn; đúng bằng mốc này đã coi là hết hạn. */
    @Column(name = "expires_at", nullable = false, updatable = false)
    @ToString.Include
    private Instant expiresAt;

    /** Mốc thu hồi; null nghĩa là chưa thu hồi. */
    @Column(name = "revoked_at")
    @ToString.Include
    private Instant revokedAt;

    /** Id token thay thế khi xoay vòng (tham chiếu logic, không FK); null nếu chưa bị thay thế. */
    @Column(name = "replaced_by")
    @ToString.Include
    private UUID replacedBy;

    /** Địa chỉ IP lúc phát hành; có thể null. Không in ra {@code toString}. */
    @Column(name = "ip_address", updatable = false)
    private String ipAddress;

    /** Trình duyệt/thiết bị lúc phát hành; có thể null. Không in ra {@code toString}. */
    @Column(name = "user_agent", updatable = false)
    private String userAgent;

    /** Tạo token mới chưa thu hồi; bốn tham số đầu bắt buộc, {@code ipAddress} và {@code userAgent} có thể null. */
    public RefreshToken(@NonNull UUID userId, @NonNull UUID familyId, @NonNull String tokenHash,
            @NonNull Instant expiresAt, String ipAddress, String userAgent) {
        this.userId = userId;
        this.familyId = familyId;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.ipAddress = ipAddress;
        this.userAgent = userAgent;
    }

    /** Còn dùng được: chưa thu hồi và {@code expiresAt} sau {@code now} (đúng bằng {@code expiresAt} là hết hạn). */
    public boolean isUsable(@NonNull Instant now) {
        return revokedAt == null && expiresAt.isAfter(now);
    }

    /** Thu hồi tại {@code now}; idempotent: gọi lại không ghi đè mốc thu hồi đầu tiên. */
    public void revoke(@NonNull Instant now) {
        if (revokedAt == null) {
            revokedAt = now;
        }
    }

    /** Xoay vòng: thu hồi token này tại {@code now} và ghi id token thay thế. */
    public void rotate(@NonNull UUID replacedById, @NonNull Instant now) {
        revoke(now);
        this.replacedBy = replacedById;
    }

    /** Đã bị thay thế bởi một token khác (dùng lại token loại này là dấu hiệu bị đánh cắp). */
    public boolean isReplaced() {
        return replacedBy != null;
    }
}
