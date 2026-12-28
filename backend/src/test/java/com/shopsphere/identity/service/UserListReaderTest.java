package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shopsphere.common.api.PagedResponse;
import com.shopsphere.identity.domain.SystemRole;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.UserListItemResponse;
import com.shopsphere.identity.dto.UserListQuery;
import com.shopsphere.identity.mapper.UserListMapperImpl;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.UserRoleCode;
import com.shopsphere.identity.repository.UserSearchRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/**
 * Đơn vị cho {@link UserListReader} (ticket 0038): Pageable và thứ tự cố định, gộp vai trò bằng đúng một truy vấn,
 * phân trang suy ra từ tổng, transaction chỉ đọc. Ánh xạ UL-06, 17, 18, 20..22, 30, 31.
 */
class UserListReaderTest {

    private final UserSearchRepository search = mock(UserSearchRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final UserListReader reader = new UserListReader(search, roles, new UserListMapperImpl());

    private static User user(UUID id, String username) {
        User u = new User(username, username + "@example.com", "h", "Nguyễn Văn A", "0912345678");
        ReflectionTestUtils.setField(u, "id", id);
        ReflectionTestUtils.setField(u, "status", UserStatus.ACTIVE);
        return u;
    }

    @SuppressWarnings("unchecked")
    private Pageable capturedPageable() {
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(search).findAll(any(Specification.class), captor.capture());
        return captor.getValue();
    }

    /** UL-31: luôn sắp createdAt DESC, id DESC và đúng page/size, không phụ thuộc client. */
    @Test
    @SuppressWarnings("unchecked")
    void alwaysUsesFixedOrderAndRequestedPage() {
        when(search.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

        reader.read(new UserListQuery(3, 50, null, null, null));

        Pageable pageable = capturedPageable();
        assertThat(pageable.getPageNumber()).isEqualTo(3);
        assertThat(pageable.getPageSize()).isEqualTo(50);
        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
    }

    /** UL-17, UL-18: vai trò của cả trang lấy bằng đúng một truy vấn gộp; user không có vai trò nhận danh sách rỗng. */
    @Test
    @SuppressWarnings("unchecked")
    void rolesFetchedOnceForWholePage() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        List<User> content = List.of(user(a, "a"), user(b, "b"), user(c, "c"));
        when(search.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(content, org.springframework.data.domain.PageRequest.of(0, 20), 3));
        when(roles.findEffectiveCodesByUserIds(anyCollection())).thenReturn(List.of(new UserRoleCode(a, "ADMIN"),
                new UserRoleCode(a, "STAFF"), new UserRoleCode(c, "CUSTOMER")));

        PagedResponse<UserListItemResponse> r = reader.read(new UserListQuery(null, null, null, null, null));

        assertThat(r.items()).extracting(UserListItemResponse::username).containsExactly("a", "b", "c");
        assertThat(r.items().get(0).roles()).containsExactly("ADMIN", "STAFF");
        assertThat(r.items().get(1).roles()).isEmpty();
        assertThat(r.items().get(2).roles()).containsExactly("CUSTOMER");
        verify(roles, org.mockito.Mockito.times(1)).findEffectiveCodesByUserIds(anyCollection());
    }

    /** UL-20, UL-21: không có kết quả hay trang vượt cuối → items rỗng, không tra vai trò; tổng và trang giữ đúng. */
    @Test
    @SuppressWarnings("unchecked")
    void emptyPageSkipsRoleQueryAndKeepsTotals() {
        when(search.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(99, 20), 3));

        PagedResponse<UserListItemResponse> r = reader.read(new UserListQuery(99, 20, null, null, null));

        assertThat(r.items()).isEmpty();
        assertThat(r.pagination().page()).isEqualTo(99);
        assertThat(r.pagination().totalElements()).isEqualTo(3);
        assertThat(r.pagination().totalPages()).isEqualTo(1);
        assertThat(r.pagination().hasNext()).isFalse();
        assertThat(r.pagination().hasPrevious()).isTrue();
        verify(roles, never()).findEffectiveCodesByUserIds(anyCollection());
    }

    /** UL-30: trang giữa của 45 user với size 20 → totalPages 3, có trang kế và trang trước. */
    @Test
    @SuppressWarnings("unchecked")
    void paginationFieldsDerivedFromTotal() {
        List<User> content = java.util.stream.IntStream.range(0, 20).mapToObj(i -> user(UUID.randomUUID(), "u" + i)).toList();
        when(search.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(content, org.springframework.data.domain.PageRequest.of(1, 20), 45));
        when(roles.findEffectiveCodesByUserIds(anyCollection())).thenReturn(List.of());

        PagedResponse<UserListItemResponse> r = reader.read(new UserListQuery(1, 20, "u", UserStatus.ACTIVE, SystemRole.CUSTOMER));

        assertThat(r.pagination().totalElements()).isEqualTo(45);
        assertThat(r.pagination().totalPages()).isEqualTo(3);
        assertThat(r.pagination().hasNext()).isTrue();
        assertThat(r.pagination().hasPrevious()).isTrue();
    }

    /** Việc đọc chạy trong một transaction chỉ đọc. */
    @Test
    void readIsReadOnlyTransactional() throws Exception {
        Transactional tx = UserListReader.class.getMethod("read", UserListQuery.class).getAnnotation(Transactional.class);

        assertThat(tx).isNotNull();
        assertThat(tx.readOnly()).isTrue();
    }

    /** page * size vượt Integer.MAX_VALUE: không dùng OFFSET quá lớn, chỉ đếm tổng và trả items rỗng (UL-21). */
    @Test
    @SuppressWarnings("unchecked")
    void hugeOffsetOnlyCounts() {
        when(search.count(any(Specification.class))).thenReturn(7L);

        PagedResponse<UserListItemResponse> r = reader.read(new UserListQuery(Integer.MAX_VALUE, 100, null, null, null));

        assertThat(r.items()).isEmpty();
        assertThat(r.pagination().totalElements()).isEqualTo(7);
        assertThat(r.pagination().hasPrevious()).isTrue();
        verify(search, never()).findAll(any(Specification.class), any(Pageable.class));
        verify(roles, never()).findEffectiveCodesByUserIds(anyCollection());
    }
}
