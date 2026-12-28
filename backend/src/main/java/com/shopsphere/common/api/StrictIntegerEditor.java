package com.shopsphere.common.api;

import java.beans.PropertyEditorSupport;
import java.util.regex.Pattern;

/**
 * Bộ chuyển chuỗi query sang {@link Integer} <b>chặt</b> cho tham số phân trang (ticket 0038): chỉ nhận số thập phân
 * ASCII có thể có dấu {@code -} ({@code ^-?[0-9]{1,10}$}) và nằm trong phạm vi {@code int}. Khác bộ chuyển mặc định của
 * Spring vốn chấp nhận {@code 0x1}, {@code #1}, {@code +1}. Chuỗi rỗng coi như vắng mặt ({@code null}). Sai định dạng
 * ném {@link IllegalArgumentException} để lớp bind báo lỗi trường (thành {@code 400 VALIDATION_ERROR}); thông điệp không
 * chứa giá trị người dùng nhập.
 */
public class StrictIntegerEditor extends PropertyEditorSupport {

    private static final Pattern DECIMAL = Pattern.compile("-?[0-9]{1,10}");

    /** Chuyển chuỗi sang Integer hoặc {@code null} nếu rỗng. */
    @Override
    public void setAsText(String text) {
        if (text == null || text.isEmpty()) {
            setValue(null);
            return;
        }
        if (!DECIMAL.matcher(text).matches()) {
            throw new IllegalArgumentException("Không phải số nguyên");
        }
        try {
            setValue(Integer.valueOf(text));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Số nguyên ngoài phạm vi");
        }
    }
}
