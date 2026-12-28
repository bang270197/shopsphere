package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.SystemRole;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserRole;
import com.shopsphere.identity.domain.UserStatus;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/**
 * Điều kiện lọc danh sách user (ticket 0038, ADR 0024). Mọi giá trị đi qua tham số của câu lệnh, không nối chuỗi SQL.
 * Các bộ lọc ghép bằng AND; điều kiện nào {@code null} thì bỏ qua.
 */
public final class UserSpecifications {

    /** Ký tự thoát của LIKE. */
    private static final char ESCAPE = '\\';

    /** Lớp tiện ích chỉ có hàm tĩnh. */
    private UserSpecifications() {
    }

    /**
     * Ghép các bộ lọc: chưa xóa mềm, keyword (contains, không phân biệt hoa/thường, trên username hoặc email), status
     * (theo cột {@code status}, ADR 0024 điểm 3) và vai trò (liên kết còn hiệu lực với vai trò chưa xóa mềm).
     *
     * @param keyword từ khóa đã cắt khoảng trắng, {@code null} nếu không lọc
     * @param status  trạng thái, {@code null} nếu không lọc
     * @param role    vai trò hệ thống, {@code null} nếu không lọc
     */
    public static Specification<User> matching(String keyword, UserStatus status, SystemRole role) {
        return (root, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            all.add(cb.isNull(root.get("deletedAt")));
            if (keyword != null) {
                String pattern = containsPattern(keyword);
                all.add(cb.or(
                        cb.like(cb.lower(root.get("username")), pattern, ESCAPE),
                        cb.like(cb.lower(root.get("email")), pattern, ESCAPE)));
            }
            if (status != null) {
                all.add(cb.equal(root.get("status"), status));
            }
            if (role != null) {
                Subquery<Integer> assigned = query.subquery(Integer.class);
                var userRole = assigned.from(UserRole.class);
                var roleRoot = assigned.from(Role.class);
                assigned.select(cb.literal(1)).where(
                        cb.equal(userRole.get("userId"), root.get("id")),
                        cb.isNull(userRole.get("deletedAt")),
                        cb.equal(roleRoot.get("id"), userRole.get("roleId")),
                        cb.isNull(roleRoot.get("deletedAt")),
                        cb.equal(roleRoot.get("code"), role.getCode()));
                all.add(cb.exists(assigned));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    /**
     * Mẫu LIKE kiểu "chứa": chữ thường, thoát {@code \}, {@code %}, {@code _} để chúng là ký tự thường, bọc bằng
     * {@code %...%}. So với {@code lower(cột)} ở DB.
     */
    static String containsPattern(String keyword) {
        StringBuilder sb = new StringBuilder("%");
        for (char c : keyword.toLowerCase(Locale.ROOT).toCharArray()) {
            if (c == ESCAPE || c == '%' || c == '_') {
                sb.append(ESCAPE);
            }
            sb.append(c);
        }
        return sb.append('%').toString();
    }
}
