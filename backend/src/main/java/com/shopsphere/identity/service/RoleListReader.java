package com.shopsphere.identity.service;

import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.mapper.RoleMapper;
import com.shopsphere.identity.repository.RoleRepository;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phần đọc DB của {@code GET /roles} (ticket 0043, ADR 0029), gói trong <b>một transaction chỉ đọc</b>. Tách khỏi
 * {@link RoleListService} để việc đổi lỗi hạ tầng sang 503 nằm ngoài transaction (cùng mẫu {@link UserDetailReader}).
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoleListReader {

    RoleRepository roles;
    RoleMapper mapper;

    /** Đọc mọi vai trò chưa xóa mềm theo {@code created_at, code} tăng dần; không có vai trò thì trả danh sách rỗng. */
    @Transactional(readOnly = true)
    public List<RoleResponse> readAll() {
        return mapper.toResponses(roles.findAllSummaries());
    }
}
