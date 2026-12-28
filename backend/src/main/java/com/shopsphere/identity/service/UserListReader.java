package com.shopsphere.identity.service;

import com.shopsphere.common.api.PagedResponse;
import com.shopsphere.common.api.Pagination;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.dto.UserListItemResponse;
import com.shopsphere.identity.dto.UserListQuery;
import com.shopsphere.identity.mapper.UserListMapper;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.UserRoleCode;
import com.shopsphere.identity.repository.UserSearchRepository;
import com.shopsphere.identity.repository.UserSpecifications;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phần đọc DB của {@code GET /users} (ticket 0038, ADR 0024), gói trong <b>một transaction chỉ đọc</b> để danh sách,
 * tổng và vai trò nhất quán với nhau. Tách khỏi {@link UserListService} để việc đổi lỗi hạ tầng sang 503 nằm ngoài
 * transaction (cùng mẫu {@link CurrentUserReader}). Thứ tự cố định {@code createdAt DESC, id DESC}; client không chọn
 * được cột sắp xếp. Vai trò của cả trang lấy bằng đúng một truy vấn gộp (không N+1).
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class UserListReader {

    /** Thứ tự duy nhất: mới nhất trước, {@code id} giảm dần làm tiêu chí phụ để ổn định khi trùng {@code createdAt}. */
    static final Sort ORDER = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    UserSearchRepository search;
    RoleRepository roles;
    UserListMapper mapper;

    /**
     * Lấy một trang user theo bộ lọc.
     *
     * @param query tham số đã được validate (page ≥ 0, 1 ≤ size ≤ 100)
     * @return {@code items} (rỗng nếu trang vượt cuối) và {@code pagination} tính sau mọi bộ lọc
     */
    @Transactional(readOnly = true)
    public PagedResponse<UserListItemResponse> read(UserListQuery query) {
        Specification<User> filter = UserSpecifications.matching(query.keyword(), query.status(), query.role());
        // Vị trí bắt đầu vượt phạm vi int (OFFSET của JDBC): chắc chắn đã quá trang cuối, chỉ cần đếm tổng.
        if ((long) query.page() * query.size() > Integer.MAX_VALUE) {
            return PagedResponse.of(List.of(), Pagination.of(query.page(), query.size(), search.count(filter)));
        }
        Page<User> page = search.findAll(filter, PageRequest.of(query.page(), query.size(), ORDER));
        Map<UUID, List<String>> rolesByUser = rolesOf(page.getContent());
        List<UserListItemResponse> items = page.getContent().stream()
                .map(user -> mapper.toItem(user, rolesByUser.getOrDefault(user.getId(), List.of())))
                .toList();
        return PagedResponse.of(items, Pagination.of(query.page(), query.size(), page.getTotalElements()));
    }

    /** Gom vai trò hiệu lực của các user trong trang bằng một truy vấn; trang rỗng thì không truy vấn. */
    private Map<UUID, List<String>> rolesOf(List<User> users) {
        if (users.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<String>> byUser = new HashMap<>();
        for (UserRoleCode row : roles.findEffectiveCodesByUserIds(users.stream().map(User::getId).toList())) {
            byUser.computeIfAbsent(row.userId(), id -> new ArrayList<>()).add(row.code());
        }
        return byUser;
    }
}
