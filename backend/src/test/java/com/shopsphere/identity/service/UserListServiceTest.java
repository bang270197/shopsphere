package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shopsphere.common.api.PagedResponse;
import com.shopsphere.common.api.Pagination;
import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.PermissionCode;
import com.shopsphere.identity.dto.UserListItemResponse;
import com.shopsphere.identity.dto.UserListQuery;
import com.shopsphere.support.LogCapture;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.CannotCreateTransactionException;

/** Đơn vị cho {@link UserListService} (ticket 0038): chuyển kết quả, 503 cho lỗi hạ tầng tạm thời, quyền khai báo đúng, log sạch. UL-32, UL-33. */
class UserListServiceTest {

    private final UserListReader reader = mock(UserListReader.class);
    private final UserListService service = new UserListService(reader);
    private final UserListQuery query = new UserListQuery(null, null, "secret-keyword", null, null);

    /** Trả nguyên kết quả của reader. */
    @Test
    void returnsReaderResult() {
        PagedResponse<UserListItemResponse> expected = PagedResponse.of(List.of(), Pagination.of(0, 20, 0));
        when(reader.read(query)).thenReturn(expected);

        assertThat(service.list(query)).isSameAs(expected);
    }

    /** Hạ tầng DB tạm thời không dùng được → 503; log chỉ có loại lỗi, không lộ thông điệp exception hay từ khóa. */
    @Test
    void transientInfrastructureFailureBecomes503() {
        try (LogCapture logs = new LogCapture()) {
            for (RuntimeException failure : new RuntimeException[] {new CannotCreateTransactionException("jdbc:secret-url"),
                    new DataAccessResourceFailureException("password=hunter2"), new QueryTimeoutException("slow")}) {
                doThrow(failure).when(reader).read(any());
                assertThatThrownBy(() -> service.list(query)).isInstanceOf(ApiException.class)
                        .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
            }
            assertThat(logs.allText()).doesNotContain("secret-url").doesNotContain("hunter2")
                    .doesNotContain("secret-keyword");
        }
    }

    /** Lỗi không phải hạ tầng tạm thời đi qua nguyên vẹn (thành 500 ở GlobalExceptionHandler). */
    @Test
    void otherFailuresPropagateUnchanged() {
        DataIntegrityViolationException failure = new DataIntegrityViolationException("boom");
        doThrow(failure).when(reader).read(any());

        assertThatThrownBy(() -> service.list(query)).isSameAs(failure);
    }

    /** Lời gọi thành công ghi log chỉ có page/size/số lượng, không có từ khóa. */
    @Test
    void successLogHasNoKeyword() {
        when(reader.read(query)).thenReturn(PagedResponse.of(List.of(), Pagination.of(0, 20, 0)));
        try (LogCapture logs = new LogCapture()) {
            service.list(query);
            assertThat(logs.allText()).doesNotContain("secret-keyword");
        }
    }

    /** Quyền khai báo ở method khớp mã quyền user:read của PermissionCode (không lệch chuỗi). */
    @Test
    void preAuthorizeMatchesPermissionCode() throws Exception {
        PreAuthorize pre = UserListService.class.getMethod("list", UserListQuery.class).getAnnotation(PreAuthorize.class);

        assertThat(pre).isNotNull();
        assertThat(pre.value()).isEqualTo("hasAuthority('" + PermissionCode.USER_READ.getCode() + "')");
    }
}
