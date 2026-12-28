package com.shopsphere.common.api;

import java.util.List;

/**
 * Khối {@code data} chuẩn của các API danh sách phân trang: {@code items} và {@code pagination} (ticket 0038).
 * {@code items} luôn không null (rỗng khi hết dữ liệu) và bất biến.
 *
 * @param items      các phần tử của trang hiện tại
 * @param pagination thông tin phân trang
 * @param <T>        kiểu phần tử response
 */
public record PagedResponse<T>(List<T> items, Pagination pagination) {

    /** Dựng từ danh sách (sao chép bất biến) và thông tin phân trang. */
    public static <T> PagedResponse<T> of(List<T> items, Pagination pagination) {
        return new PagedResponse<>(List.copyOf(items), pagination);
    }
}
