package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.User;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Truy cập bảng {@code users}. Email và username so sánh không phân biệt hoa/thường và chỉ xét tài khoản
 * chưa xóa mềm ({@code deleted_at IS NULL}, thể hiện ngay trong tên phương thức). Các truy vấn "chưa xóa" này dùng cho
 * đăng nhập/tra cứu; KHÔNG dùng để kiểm trùng khi đăng ký vì username/email của tài khoản đã xóa mềm vẫn bị giữ
 * (ADR 0015). Không được gọi {@code delete*} trên repository này: user chỉ xóa mềm (ArchUnit canh).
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

    /**
     * Username đã được dùng chưa, <b>kể cả tài khoản đã xóa mềm</b>, không phân biệt hoa/thường. Cố ý viết native:
     * {@code @SQLRestriction("deleted_at IS NULL")} trên {@link User} làm mọi truy vấn JPA/JPQL (kể cả
     * {@code existsBy...}) không thấy tài khoản đã xóa, trong khi unique index {@code ux_users_username_lower} không có
     * điều kiện xóa mềm (ADR 0015) nên username đó vẫn bị giữ. Dùng cho kiểm trùng khi đăng ký.
     */
    @Query(value = "select exists (select 1 from identity.users where lower(username) = lower(:username))",
            nativeQuery = true)
    boolean existsUsernameIncludingDeleted(@Param("username") String username);

    /**
     * Email đã được dùng chưa, <b>kể cả tài khoản đã xóa mềm</b>, không phân biệt hoa/thường. Native vì cùng lý do
     * {@code @SQLRestriction} như {@link #existsUsernameIncludingDeleted(String)}; khớp unique index
     * {@code ux_users_email_lower}.
     */
    @Query(value = "select exists (select 1 from identity.users where lower(email) = lower(:email))",
            nativeQuery = true)
    boolean existsEmailIncludingDeleted(@Param("email") String email);
}
