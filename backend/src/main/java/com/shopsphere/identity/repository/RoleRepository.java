package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.Role;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy cập bảng {@code roles}; chỉ trả vai trò chưa xóa mềm. */
public interface RoleRepository extends JpaRepository<Role, UUID> {

    /** Tìm vai trò chưa xóa theo id (ticket 0045: sửa vai trò; xóa mềm → rỗng → 404). */
    Optional<Role> findByIdAndDeletedAtIsNull(UUID id);

    /** Tìm vai trò chưa xóa theo mã (CUSTOMER, STAFF, ADMIN...). */
    Optional<Role> findByCodeAndDeletedAtIsNull(String code);

    /**
     * Mã các vai trò hiệu lực của người dùng, sắp xếp theo mã. Lọc {@code deleted_at IS NULL} tường minh ở người dùng,
     * mapping {@code user_roles} và vai trò (như {@code PermissionRepository.findEffectiveCodesByUserId}); không có vai
     * trò thì trả danh sách rỗng, không bao giờ null.
     */
    @Query("""
            select distinct r.code
            from User u, UserRole ur, Role r
            where u.id = :userId and u.deletedAt is null
              and ur.userId = u.id and ur.deletedAt is null
              and r.id = ur.roleId and r.deletedAt is null
            order by r.code
            """)
    List<String> findEffectiveCodesByUserId(@Param("userId") UUID userId);

    /**
     * Vai trò hiệu lực của nhiều người dùng trong <b>một</b> truy vấn (ticket 0038, tránh N+1): chỉ liên kết
     * {@code user_roles} chưa thu hồi với vai trò chưa xóa mềm, sắp theo mã. Người dùng không có vai trò không có dòng
     * nào; {@code userIds} không được rỗng.
     */
    @Query("""
            select new com.shopsphere.identity.repository.UserRoleCode(ur.userId, r.code)
            from UserRole ur, Role r
            where ur.userId in :userIds and ur.deletedAt is null
              and r.id = ur.roleId and r.deletedAt is null
            order by r.code
            """)
    List<UserRoleCode> findEffectiveCodesByUserIds(@Param("userIds") Collection<UUID> userIds);

    /**
     * Mã đã được dùng bởi bất kỳ vai trò nào, <b>kể cả đã xóa mềm</b>, không phân biệt hoa/thường (ticket 0044, ADR 0030 điểm 1).
     * Dùng truy vấn native vì {@code @SQLRestriction} của {@code Role} sẽ giấu các dòng đã xóa mềm khỏi JPQL; điều kiện khớp đúng
     * chỉ mục {@code uq_roles_code ON (upper(code))} của migration V7.
     */
    @Query(value = "select exists (select 1 from identity.roles where upper(code) = upper(:code))", nativeQuery = true)
    boolean existsByCodeIgnoreCaseIncludingDeleted(@Param("code") String code);

    /**
     * Toàn bộ vai trò chưa xóa mềm cho {@code GET /roles} (ticket 0043, ADR 0029) trong <b>một</b> truy vấn: chỉ tám cột cần
     * thiết (không JOIN quyền, không N+1), sắp cố định {@code created_at ASC, code ASC}; rỗng thì trả danh sách rỗng.
     */
    @Query("""
            select new com.shopsphere.identity.repository.RoleSummary(r.id, r.code, r.name, r.description,
                r.system, r.assignable, r.createdAt, r.updatedAt)
            from Role r
            where r.deletedAt is null
            order by r.createdAt asc, r.code asc
            """)
    List<RoleSummary> findAllSummaries();

    /**
     * Tải vai trò chưa xóa mềm và <b>khóa dòng</b> ({@code SELECT ... FOR UPDATE}, {@code PESSIMISTIC_WRITE}) tới hết transaction
     * (ticket 0046, ADR 0032 điểm 4, 9): đây là khóa chung của Delete và (sau này) Assign role. Request đến sau chờ khóa rồi, ở
     * {@code READ COMMITTED}, đánh giá lại điều kiện {@code deleted_at IS NULL} nên thấy vai trò đã xóa mềm → rỗng. Phải gọi trong
     * transaction; đặt {@link #setLocalLockTimeout} trước để thời gian chờ khóa hữu hạn.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Role r where r.id = :id")
    Optional<Role> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Đặt {@code lock_timeout} <b>chỉ cho transaction hiện tại</b> ({@code set_config(..., is_local = true)}); hết thời gian chờ khóa
     * dòng thì Postgres báo SQLSTATE 55P03 (Spring: {@code PessimisticLockingFailureException}). Hibernate với Postgres bỏ qua gợi ý
     * {@code jakarta.persistence.lock.timeout} dương, nên dùng cách này. Phải gọi trong transaction, trước khi khóa.
     *
     * @param timeout giá trị Postgres hiểu được, ví dụ {@code 3s}
     * @return giá trị vừa đặt (chỉ để truy vấn có kết quả)
     */
    @Query(value = "select set_config('lock_timeout', :timeout, true)", nativeQuery = true)
    String setLocalLockTimeout(@Param("timeout") String timeout);

    /**
     * Xóa mềm vai trò (ticket 0046, ADR 0032 điểm 6): đặt {@code deleted_at}, {@code updated_at} <b>cùng một giá trị</b> và tăng
     * {@code version} (để một PATCH đang chạy nhận {@code ROLE_UPDATE_CONFLICT} thay vì ghi vào dòng đã xóa). Viết native thay vì
     * sửa entity vì {@code @PreUpdate} của entity đặt {@code updated_at = Instant.now()} và làm lệch {@code deleted_at}. Chỉ xóa
     * vai trò tùy chỉnh chưa xóa mềm; trả 0 nếu không khớp.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "update identity.roles set deleted_at = :now, updated_at = :now, version = version + 1 "
            + "where id = :id and deleted_at is null and is_system = false", nativeQuery = true)
    int softDelete(@Param("id") UUID id, @Param("now") Instant now);
}
