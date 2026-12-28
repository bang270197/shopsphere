package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.User;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.Repository;

/**
 * Tìm kiếm có phân trang trên bảng {@code users} cho {@code GET /users} (ticket 0038). Tách khỏi {@code UserRepository}
 * để không mở thêm method ghi/xóa (User chỉ xóa mềm, ADR 0015); chỉ dùng {@code findAll(Specification, Pageable)} với
 * {@link UserSpecifications}. {@code @SQLRestriction} trên {@link User} đã loại user xóa mềm, specification lọc lại tường minh.
 */
public interface UserSearchRepository extends Repository<User, UUID>, JpaSpecificationExecutor<User> {
}
