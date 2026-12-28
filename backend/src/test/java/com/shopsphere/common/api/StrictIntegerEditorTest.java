package com.shopsphere.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Đơn vị cho {@link StrictIntegerEditor} (ticket 0038, UL-07/08): chỉ số thập phân ASCII trong phạm vi int. */
class StrictIntegerEditorTest {

    private final StrictIntegerEditor editor = new StrictIntegerEditor();

    /** Số thập phân hợp lệ, kể cả âm (để validation báo VALIDATION_ERROR riêng) và biên int. */
    @Test
    void acceptsPlainDecimals() {
        for (String s : new String[] {"0", "7", "-1", "007", "2147483647", "-2147483648"}) {
            editor.setAsText(s);
            assertThat(editor.getValue()).isEqualTo(Integer.valueOf(s));
        }
    }

    /** Rỗng là vắng mặt. */
    @Test
    void emptyIsNull() {
        editor.setAsText("");
        assertThat(editor.getValue()).isNull();
    }

    /** Hex, dấu cộng, thập phân, khoa học, khoảng trắng, chữ số không phải ASCII, ngoài phạm vi, quá dài → từ chối. */
    @ParameterizedTest
    @ValueSource(strings = {"0x1", "#1", "+1", "1.5", "1e2", " 1", "1 ", "abc", "-", "--1", "٣", "2147483648",
            "99999999999", "12345678901"})
    void rejectsEverythingElse(String text) {
        assertThatThrownBy(() -> editor.setAsText(text)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(text.isBlank() ? "\u0000" : text);
    }
}
