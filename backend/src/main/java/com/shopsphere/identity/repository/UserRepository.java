package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.User;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Truy cập bảng {@code users}. Email và username so sánh không phân biệt hoa/thường và chỉ xét tài khoản
 * chưa xóa mềm ({@code deleted_at IS NULL}, thể hiện ngay trong tên phương thức). Các truy vấn "chưa xóa" này dùng cho
 * đăng nhập/tra cứu; KHÔNG dùng để kiểm trùng khi đăng ký vì username/email của tài khoản đã xóa mềm vẫn bị giữ
 * (ADR 0015). Không được gọi {@code delete*} trên repository này: user chỉ xóa mềm (ArchUnit canh).
 */
public interface UserRepository extends JpaRepository<User, UUID> {

    /**
     * Tìm tài khoản theo id, <b>loại tài khoản đã xóa mềm</b> (ticket 0039): điều kiện {@code deleted_at IS NULL} nằm tường
     * minh trong tên phương thức, thêm một lớp phòng thủ bên cạnh {@code @SQLRestriction} trên {@link User}. Không lọc
     * theo {@code status}: {@code LOCKED} và {@code DISABLED} vẫn được trả. Truy vấn đọc thường, không khóa.
     */
    Optional<User> findByIdAndDeletedAtIsNull(UUID id);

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

    /**
     * Tìm tài khoản chưa xóa theo identifier đăng nhập: username <b>hoặc</b> email, so sánh bằng (không {@code LIKE}, nên
     * {@code %} và {@code _} không phải ký tự đại diện) và không phân biệt hoa/thường, khớp hai unique index
     * {@code LOWER(...)}. Username không chứa {@code @} còn email luôn có nên một identifier không thể khớp hai người.
     * Xóa mềm do {@code @SQLRestriction} trên {@link User} tự lọc. Truy vấn đọc thường, không khóa.
     */
    @Query("select u from User u where lower(u.username) = lower(:identifier) or lower(u.email) = lower(:identifier)")
    Optional<User> findByIdentifier(@Param("identifier") String identifier);

    /**
     * Tìm tài khoản chưa xóa theo id và <b>khóa dòng</b> ({@code SELECT ... FOR UPDATE}) tới hết transaction: các
     * request đăng nhập đồng thời của cùng một tài khoản được xếp hàng nên bộ đếm sai và quyết định khóa không bị mất
     * lượt (ADR 0019 điểm 11). Phải gọi trong transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Tìm tài khoản theo id <b>kể cả đã xóa mềm</b> (ticket 0033, ADR 0021 điểm 1): {@code GET /auth/me} phải phân biệt
     * "không có bản ghi" (401) với "có bản ghi nhưng đã xóa mềm hoặc không {@code ACTIVE}" (403). Cố ý viết native vì
     * {@code @SQLRestriction("deleted_at IS NULL")} trên {@link User} làm mọi truy vấn JPQL không thấy tài khoản đã xóa.
     * Người gọi tự kiểm {@code deletedAt} và {@code status}. Truy vấn đọc thường, không khóa.
     */
    @Query(value = "select * from identity.users where id = :id", nativeQuery = true)
    Optional<User> findByIdIncludingDeleted(@Param("id") UUID id);

    /**
     * Tìm tài khoản theo id <b>kể cả đã xóa mềm</b> và <b>khóa dòng</b> ({@code SELECT ... FOR UPDATE}) tới hết
     * transaction (ticket 0034, ADR 0022 điểm 6): đổi mật khẩu phải phân biệt không có bản ghi (401), đã xóa mềm hoặc không
     * {@code ACTIVE} (403), và hai request đổi mật khẩu đồng thời của cùng tài khoản phải được xếp hàng để request sau kiểm
     * lại mật khẩu hiện tại trên bản băm mới. Viết native vì {@code @SQLRestriction} làm JPQL không thấy dòng đã xóa mềm.
     * Phải gọi trong transaction.
     */
    @Query(value = "select * from identity.users where id = :id for update", nativeQuery = true)
    Optional<User> findByIdIncludingDeletedForUpdate(@Param("id") UUID id);

    /**
     * Username đã bị <b>user khác</b> dùng chưa, kể cả đã xóa mềm, không phân biệt hoa/thường (ticket 0040). Như
     * {@link #existsUsernameIncludingDeleted(String)} nhưng loại trừ chính user đang cập nhật nên đổi cách viết hoa/thường
     * username của chính mình không bị coi là trùng. Native vì {@code @SQLRestriction} làm JPQL không thấy dòng đã xóa mềm.
     */
    @Query(value = "select exists (select 1 from identity.users where lower(username) = lower(:username) and id <> :excludeId)",
            nativeQuery = true)
    boolean existsUsernameIncludingDeletedExcluding(@Param("username") String username, @Param("excludeId") UUID excludeId);

    /** Như {@link #existsUsernameIncludingDeletedExcluding(String, UUID)} nhưng cho email (ticket 0040). */
    @Query(value = "select exists (select 1 from identity.users where lower(email) = lower(:email) and id <> :excludeId)",
            nativeQuery = true)
    boolean existsEmailIncludingDeletedExcluding(@Param("email") String email, @Param("excludeId") UUID excludeId);

    /**
     * Số ADMIN đang hoạt động, <b>không tính</b> user {@code excludeId} (ticket 0040, ADR 0026 điểm 9, design 4.4): user
     * {@code status = ACTIVE}, chưa xóa mềm, có liên kết {@code user_roles} chưa thu hồi tới vai trò {@code ADMIN} chưa xóa mềm.
     * Truy vấn đọc không khóa: người gọi phải đã giữ khóa {@link #lockAdminInvariant(long)} thì kết quả mới đáng tin.
     */
    @Query(value = """
            select count(*) from identity.users u
            where u.status = 'ACTIVE' and u.deleted_at is null and u.id <> :excludeId
              and exists (select 1 from identity.user_roles ur
                          join identity.roles r on r.id = ur.role_id
                          where ur.user_id = u.id and ur.deleted_at is null
                            and r.deleted_at is null and r.code = 'ADMIN')
            """, nativeQuery = true)
    long countActiveAdminsExcluding(@Param("excludeId") UUID excludeId);

    /**
     * Lấy khóa advisory <b>theo transaction</b> ({@code pg_advisory_xact_lock}) dùng chung để tuần tự hóa mọi thao tác có thể
     * làm giảm số ADMIN hoạt động; tự nhả khi commit/rollback. Chặn tới khi giành được khóa. Phải gọi trong transaction.
     * Trả 1 (giá trị giả: hàm của Postgres trả {@code void}).
     */
    @Query(value = "select 1 from (select pg_advisory_xact_lock(:key)) as locked", nativeQuery = true)
    int lockAdminInvariant(@Param("key") long key);

    /**
     * Xóa mềm user (ticket 0042, ADR 0028): <b>một câu</b> {@code UPDATE} đặt {@code deleted_at} và {@code updated_at} bằng đúng
     * cùng một mốc {@code now} (nên response, hai cột và sự kiện khớp nhau tuyệt đối; không qua {@code @PreUpdate}). Điều kiện
     * {@code deleted_at IS NULL} làm hai lần xóa không thể cùng thành công. Trả số dòng đổi (0 nghĩa là đã bị xóa trước đó).
     * Không phải xóa vật lý: tên cố ý không bắt đầu bằng {@code delete} để ArchUnit {@code UserHardDeleteRuleTest} giữ nguyên
     * nghĩa. Xóa persistence context sau khi chạy để entity đã nạp không còn cũ. Người gọi phải đã khóa dòng ({@code FOR UPDATE}).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "update identity.users set deleted_at = :now, updated_at = :now where id = :id and deleted_at is null",
            nativeQuery = true)
    int softDelete(@Param("id") UUID id, @Param("now") Instant now);
}
