package com.shopsphere.common.api;

/**
 * Thông tin phân trang dùng chung cho mọi API danh sách (ticket 0038, ADR 0024 điểm 5): vị trí trang (bắt đầu từ 0),
 * kích thước, tổng phần tử sau mọi bộ lọc và các cờ suy ra. Dựng bằng {@link #of(int, int, long)}; các trường suy ra
 * không bao giờ do người gọi tự điền để không lệch nhau.
 *
 * @param page          trang hiện tại, bắt đầu từ 0
 * @param size          kích thước trang
 * @param totalElements tổng phần tử sau khi áp dụng bộ lọc
 * @param totalPages    tổng số trang; 0 khi không có kết quả (chặn ở {@link Integer#MAX_VALUE})
 * @param hasNext       còn trang phía sau
 * @param hasPrevious   có trang phía trước (trang vượt cuối vẫn là {@code true} nếu {@code page > 0})
 */
public record Pagination(int page, int size, long totalElements, int totalPages, boolean hasNext,
        boolean hasPrevious) {

    /**
     * Tính các trường suy ra từ vị trí trang, kích thước và tổng.
     *
     * @throws IllegalArgumentException nếu {@code page < 0}, {@code size < 1} hoặc {@code totalElements < 0}
     */
    public static Pagination of(int page, int size, long totalElements) {
        if (page < 0 || size < 1 || totalElements < 0) {
            throw new IllegalArgumentException("Tham số phân trang không hợp lệ");
        }
        long pages = totalElements / size + (totalElements % size == 0 ? 0 : 1);
        int totalPages = (int) Math.min(pages, Integer.MAX_VALUE);
        return new Pagination(page, size, totalElements, totalPages, page + 1L < totalPages, page > 0);
    }
}
