package com.shopsphere.identity.mapper;

import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.repository.RoleSummary;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Ánh xạ {@link RoleSummary} sang {@link RoleResponse} (ticket 0043). Đích chỉ có các trường của hợp đồng nên quyền,
 * mốc xóa mềm và version không thể lộ.
 */
@Mapper
public interface RoleMapper {

    /** Dựng một phần tử danh sách; {@code system}/{@code assignable} của nguồn thành {@code isSystem}/{@code isAssignable}. */
    @Mapping(target = "isSystem", source = "system")
    @Mapping(target = "isAssignable", source = "assignable")
    RoleResponse toResponse(RoleSummary summary);

    /** Dựng phản hồi của {@code POST /roles} (ticket 0044) từ entity vừa lưu; cùng tám trường với phần tử danh sách. */
    @Mapping(target = "isSystem", source = "system")
    @Mapping(target = "isAssignable", source = "assignable")
    RoleResponse toResponse(Role role);

    /** Dựng cả danh sách, giữ nguyên thứ tự. */
    List<RoleResponse> toResponses(List<RoleSummary> summaries);
}
