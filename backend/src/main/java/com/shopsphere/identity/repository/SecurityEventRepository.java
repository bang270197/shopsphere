package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.SecurityEvent;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Truy cập bảng {@code user_security_events} (nhật ký bảo mật chỉ ghi thêm). */
public interface SecurityEventRepository extends JpaRepository<SecurityEvent, UUID> {

    /** Liệt kê sự kiện của một người dùng, mới nhất trước, có phân trang. */
    Page<SecurityEvent> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);
}
