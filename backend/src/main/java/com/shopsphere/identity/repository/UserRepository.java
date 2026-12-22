package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.User;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Truy cập bảng {@code users}. Email và username so sánh không phân biệt hoa/thường và chỉ xét tài khoản
 * chưa xóa mềm ({@code deleted_at IS NULL}, thể hiện ngay trong tên phương thức).
 */
public interface UserRepository extends JpaRepository<User, UUID> {

    /** Tìm tài khoản chưa xóa theo email, không phân biệt hoa/thường. */
    Optional<User> findByEmailIgnoreCaseAndDeletedAtIsNull(String email);

    /** Tìm tài khoản chưa xóa theo username, không phân biệt hoa/thường. */
    Optional<User> findByUsernameIgnoreCaseAndDeletedAtIsNull(String username);

    /** Kiểm tra email đã được tài khoản chưa xóa dùng chưa, không phân biệt hoa/thường. */
    boolean existsByEmailIgnoreCaseAndDeletedAtIsNull(String email);

    /** Kiểm tra username đã được tài khoản chưa xóa dùng chưa, không phân biệt hoa/thường. */
    boolean existsByUsernameIgnoreCaseAndDeletedAtIsNull(String username);
}
