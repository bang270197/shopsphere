package com.shopsphere.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Đơn vị cho {@link StrictUuid} (ticket 0039, UD-09, UD-24): chỉ nhận dạng 8-4-4-4-12 chữ số hex, không nới như {@code UUID.fromString}. */
class StrictUuidTest {

    /** UUID hợp lệ chữ thường và chữ hoa đều được nhận và cho cùng giá trị. */
    @Test
    void acceptsLowerAndUpperCase() {
        String lower = "550e8400-e29b-41d4-a716-446655440000";

        assertThat(StrictUuid.parse(lower)).isEqualTo(UUID.fromString(lower));
        assertThat(StrictUuid.parse(lower.toUpperCase())).isEqualTo(UUID.fromString(lower));
    }

    /** Mọi chuỗi sai dạng (kể cả dạng {@code UUID.fromString} chấp nhận) bị từ chối bằng INVALID_UUID. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "123", "550e8400-e29b-41d4-a716-44665544000", "550e8400-e29b-41d4-a716-4466554400000",
            "550e8400e29b41d4a716446655440000", "{550e8400-e29b-41d4-a716-446655440000}", " 550e8400-e29b-41d4-a716-446655440000",
            "550e8400-e29b-41d4-a716-446655440000 ", "550e8400-e29b-41d4-a716-44665544000g", "1-1-1-1-1", "-1-1-1-1-1",
            "550e8400-e29b-41d4-a716-446655440000\n", "550e8400-e29b-41d4-a716-44665544000٠", "   ", "\u0000"})
    void rejectsMalformed(String value) {
        assertThatThrownBy(() -> StrictUuid.parse(value)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.INVALID_UUID);
    }
}
