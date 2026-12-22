package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.Role;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Truy cập bảng {@code roles}; chỉ trả vai trò chưa xóa mềm. */
public interface RoleRepository extends JpaRepository<Role, UUID> {

    /** Tìm vai trò chưa xóa theo mã (CUSTOMER, STAFF, ADMIN...). */
    Optional<Role> findByCodeAndDeletedAtIsNull(String code);
}
