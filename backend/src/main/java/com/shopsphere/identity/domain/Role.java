package com.shopsphere.identity.domain;

import com.shopsphere.common.persistence.SoftDeletableAuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.SQLRestriction;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;

/**
 * Một vai trò (bảng {@code identity.roles}). Không giữ quan hệ JPA tới quyền: việc gán quyền là bản ghi
 * {@code RolePermission} có xóa mềm, nên đọc qua {@code RolePermissionRepository} (một {@code @ManyToMany} sẽ bỏ qua {@code deleted_at}).
 * {@code code} là chuỗi (không phải enum) vì vai trò có thể tạo động; ba vai trò hệ thống xem {@link SystemRole}.
 * <p>
 * Entity cố ý <b>không</b> tự cấm xóa hay đổi mã vai trò hệ thống: các quy tắc bảo vệ đó nằm ở service
 * (xem cột {@code is_system}); {@link #updateDetails} chỉ đổi tên và mô tả, còn {@code code}/{@code system} bất biến.
 */
@Entity
@Table(schema = "identity", name = "roles")
@SQLRestriction("deleted_at IS NULL")
@DynamicUpdate
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Role extends SoftDeletableAuditableEntity {

    /** Mã định danh ổn định (CUSTOMER, STAFF, ADMIN...), duy nhất trong các vai trò chưa xóa. */
    @Column(nullable = false)
    private String code;

    /** Tên hiển thị. */
    @Column(nullable = false)
    private String name;

    /** Mô tả; có thể null. */
    @Column
    private String description;

    /** Vai trò hệ thống: không được xóa hay đổi mã (được bảo vệ ở service, không chỉ ở cột này). */
    @Column(name = "is_system", nullable = false)
    private boolean system;

    /** Vai trò có được phép gán cho người dùng hay không. */
    @Column(name = "is_assignable", nullable = false)
    private boolean assignable;

    /**
     * Số phiên bản cho khóa lạc quan (cột {@code version}, migration V8, ticket 0045): JPA tăng mỗi lần ghi thật; ghi từ trạng thái
     * cũ → {@code ObjectOptimisticLockingFailureException}. Không bao giờ ra response. {@code @DynamicUpdate} để UPDATE chỉ chứa cột đổi
     * (không ghi đè {@code deleted_at} do transaction khác vừa đặt).
     */
    @Version
    @Column(nullable = false)
    private Long version;

    /** Tạo vai trò mới; {@code code} và {@code name} bắt buộc, {@code description} có thể null. */
    public Role(@NonNull String code, @NonNull String name, String description, boolean system, boolean assignable) {
        this.code = code;
        this.name = name;
        this.description = description;
        this.system = system;
        this.assignable = assignable;
    }

    /** Đúng khi {@code code} khớp vai trò hệ thống {@link SystemRole#ADMIN} (phân biệt hoa/thường). */
    public boolean isSystemAdmin() {
        return SystemRole.ADMIN.matches(code);
    }

    /** Đổi tên hiển thị và mô tả (không đổi mã, không đổi cờ hệ thống). */
    public void updateDetails(@NonNull String name, String description) {
        this.name = name;
        this.description = description;
    }

    /** Đổi tên hiển thị (ticket 0045); không đổi mã, không đổi cờ hệ thống. */
    public void rename(@NonNull String name) {
        this.name = name;
    }

    /** Đổi mô tả (ticket 0045); {@code null} xóa mô tả. */
    public void changeDescription(String description) {
        this.description = description;
    }

    /** Bật/tắt khả năng gán vai trò này cho người dùng. */
    public void changeAssignable(boolean assignable) {
        this.assignable = assignable;
    }
}
