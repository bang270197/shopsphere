package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.RefreshToken;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Truy cập bảng {@code refresh_tokens}. Bảng không xóa mềm nên mọi token (kể cả đã thu hồi) đều tra được,
 * phục vụ việc phát hiện dùng lại token đã bị thay thế.
 */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    /** Tìm token theo bản băm SHA-256 của nó. */
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /** Liệt kê mọi token (kể cả đã thu hồi) của một chuỗi xoay vòng. */
    List<RefreshToken> findAllByFamilyId(UUID familyId);

    /**
     * Thu hồi mọi token chưa thu hồi của một người dùng tại {@code now}; token đã thu hồi giữ nguyên mốc cũ.
     * Trả số token vừa thu hồi. Xóa persistence context sau khi chạy để entity đã nạp không còn cũ.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.revokedAt is null")
    int revokeAllActiveByUserId(@Param("userId") UUID userId, @Param("now") Instant now);

    /**
     * Thu hồi mọi token chưa thu hồi của một chuỗi xoay vòng tại {@code now} (khi phát hiện dùng lại token đã thay thế).
     * Trả số token vừa thu hồi.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.familyId = :familyId and t.revokedAt is null")
    int revokeFamily(@Param("familyId") UUID familyId, @Param("now") Instant now);
}
