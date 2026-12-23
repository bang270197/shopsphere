package com.shopsphere.identity.dto.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * Kiểm tra họ và tên (ticket 0028 Phase 2-3): không rỗng sau khi cắt (khoảng trắng Unicode, gồm NBSP, được coi là
 * trống), 1 đến 150 <b>code point</b> (emoji ngoài BMP đếm là 1), không chứa surrogate lẻ, ký tự điều khiển ISO (NUL,
 * xuống dòng, tab, DEL, nhóm C1), dấu tách dòng/đoạn (U+2028, U+2029) hay ký tự định dạng tàng hình
 * ({@code Character.FORMAT}: U+200B, U+FEFF, U+202E, U+00AD, U+2060, thẻ emoji...). Ngoại lệ có chủ đích: ZWJ (U+200D,
 * cần cho emoji ghép và chữ Ấn) và ZWNJ (U+200C, cần cho tên Ba Tư) được nhận <b>chỉ khi nối hai ký tự nhìn thấy</b>
 * (không ở đầu/cuối, không liền nhau hay cạnh khoảng trắng). NUL bị chặn vì Postgres không nhận byte 0x00; surrogate
 * lẻ bị chặn vì mã hóa UTF-8 sẽ đổi nó thành {@code ?} một cách thầm lặng. Giá trị đã được cắt ở {@code RegisterRequest}.
 */
public class FullNameValidator implements ConstraintValidator<ValidFullName, String> {

    private static final int MAX_CODE_POINTS = 150;
    private static final int ZWJ = 0x200D;
    private static final int ZWNJ = 0x200C;

    /**
     * {@inheritDoc} {@code null} hợp lệ ({@code @NotBlank} lo phần thiếu). Chuỗi rỗng/toàn khoảng trắng Unicode báo
     * {@code FIELD_REQUIRED} để thông điệp không phụ thuộc thứ tự ràng buộc; còn lại dùng thông điệp mặc định.
     */
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        if (UnicodeText.isBlank(value)) {
            if (context != null) {
                context.disableDefaultConstraintViolation();
                context.buildConstraintViolationWithTemplate("FIELD_REQUIRED").addConstraintViolation();
            }
            return false;
        }
        if (UnicodeText.hasLoneSurrogate(value) || value.codePointCount(0, value.length()) > MAX_CODE_POINTS) {
            return false;
        }
        int[] cps = value.codePoints().toArray();
        for (int i = 0; i < cps.length; i++) {
            if (!isAllowed(cps, i)) {
                return false;
            }
        }
        return true;
    }

    /** Code point thứ {@code i} có được phép không (xem Javadoc lớp); ZWJ/ZWNJ cần hai bên là ký tự nhìn thấy. */
    private static boolean isAllowed(int[] cps, int i) {
        int cp = cps[i];
        if (Character.isISOControl(cp)) {
            return false;
        }
        int type = Character.getType(cp);
        if (type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR) {
            return false;
        }
        if (type != Character.FORMAT) {
            return true;
        }
        return (cp == ZWJ || cp == ZWNJ) && i > 0 && i < cps.length - 1 && isVisible(cps[i - 1]) && isVisible(cps[i + 1]);
    }

    /** Ký tự nhìn thấy: không phải khoảng trắng và không phải ký tự định dạng. */
    private static boolean isVisible(int cp) {
        return !UnicodeText.isSpace(cp) && Character.getType(cp) != Character.FORMAT;
    }
}
