package com.shopsphere.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Đơn vị cho kiểu phân trang dùng chung (ticket 0038, ADR 0024 điểm 5): công thức tổng trang, hasNext, hasPrevious. */
class PaginationTest {

    /** Không có kết quả: totalPages = 0 và không có trang kế/trước (UL-20). */
    @Test
    void emptyResultHasZeroPages() {
        Pagination p = Pagination.of(0, 20, 0);

        assertThat(p.totalElements()).isZero();
        assertThat(p.totalPages()).isZero();
        assertThat(p.hasNext()).isFalse();
        assertThat(p.hasPrevious()).isFalse();
    }

    /** Bảng giá trị: page, size, total → totalPages, hasNext, hasPrevious (UL-29, UL-30). */
    @ParameterizedTest
    @CsvSource({
            "0, 20, 45, 3, true,  false",
            "1, 20, 45, 3, true,  true",
            "2, 20, 45, 3, false, true",
            "0, 20, 20, 1, false, false",
            "0, 20, 21, 2, true,  false",
            "0, 1,  3,  3, true,  false",
            "99, 20, 3, 1, false, true",
            "1, 20, 20, 1, false, true"})
    void computesDerivedFields(int page, int size, long total, int pages, boolean next, boolean previous) {
        Pagination p = Pagination.of(page, size, total);

        assertThat(p.page()).isEqualTo(page);
        assertThat(p.size()).isEqualTo(size);
        assertThat(p.totalElements()).isEqualTo(total);
        assertThat(p.totalPages()).isEqualTo(pages);
        assertThat(p.hasNext()).isEqualTo(next);
        assertThat(p.hasPrevious()).isEqualTo(previous);
    }

    /** Tổng lớn hơn Integer.MAX_VALUE * size vẫn không tràn số: totalPages bị chặn ở Integer.MAX_VALUE. */
    @Test
    void hugeTotalDoesNotOverflow() {
        Pagination p = Pagination.of(0, 1, Long.MAX_VALUE);

        assertThat(p.totalPages()).isEqualTo(Integer.MAX_VALUE);
        assertThat(p.hasNext()).isTrue();
    }

    /** Tham số sai chữ ký (page âm, size < 1, total âm) là lỗi lập trình, không phải lỗi client. */
    @Test
    void rejectsIllegalArguments() {
        assertThatThrownBy(() -> Pagination.of(-1, 20, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Pagination.of(0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Pagination.of(0, 20, -1)).isInstanceOf(IllegalArgumentException.class);
    }

    /** PagedResponse giữ nguyên items và pagination, danh sách bất biến. */
    @Test
    void pagedResponseKeepsItemsAndPagination() {
        PagedResponse<String> r = PagedResponse.of(List.of("a", "b"), Pagination.of(0, 20, 2));

        assertThat(r.items()).containsExactly("a", "b");
        assertThat(r.pagination().totalElements()).isEqualTo(2);
        assertThatThrownBy(() -> r.items().add("c")).isInstanceOf(UnsupportedOperationException.class);
    }
}
