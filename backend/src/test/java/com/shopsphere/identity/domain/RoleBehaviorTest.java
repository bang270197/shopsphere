package com.shopsphere.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Unit test thuần cho {@link Role}: tạo, sửa chi tiết, đổi cờ gán được (TC-25, TC-26). */
class RoleBehaviorTest {

    /** TC-25: constructor đặt đúng các trường. */
    @Test
    void constructorSetsFields() {
        Role role = new Role("SUPPORT", "Hỗ trợ", "Mô tả", false, true);

        assertThat(role.getCode()).isEqualTo("SUPPORT");
        assertThat(role.getName()).isEqualTo("Hỗ trợ");
        assertThat(role.getDescription()).isEqualTo("Mô tả");
        assertThat(role.isSystem()).isFalse();
        assertThat(role.isAssignable()).isTrue();
    }

    /** TC-25: code và name null thì NullPointerException; description được null. */
    @Test
    void constructorRejectsNullCodeAndName() {
        assertThatThrownBy(() -> new Role(null, "n", null, false, true)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Role("C", null, null, false, true)).isInstanceOf(NullPointerException.class);
        assertThat(new Role("C", "n", null, false, true).getDescription()).isNull();
    }

    /** TC-26: updateDetails và changeAssignable đổi đúng; code và system không đổi. */
    @Test
    void updateDetailsAndChangeAssignableKeepCodeAndSystem() {
        Role role = new Role("SUPPORT", "Hỗ trợ", "Mô tả", false, true);

        role.updateDetails("Tên mới", "Mô tả mới");
        role.changeAssignable(false);

        assertThat(role.getName()).isEqualTo("Tên mới");
        assertThat(role.getDescription()).isEqualTo("Mô tả mới");
        assertThat(role.isAssignable()).isFalse();
        assertThat(role.getCode()).isEqualTo("SUPPORT");
        assertThat(role.isSystem()).isFalse();
    }

    /** TC-26: tên mới không được null. */
    @Test
    void updateDetailsRejectsNullName() {
        Role role = new Role("SUPPORT", "Hỗ trợ", null, false, true);

        assertThatThrownBy(() -> role.updateDetails(null, "x")).isInstanceOf(NullPointerException.class);
        assertThat(role.getName()).isEqualTo("Hỗ trợ");
    }

    /** 0045: rename và changeDescription đổi đúng (null xóa mô tả); code, system, assignable giữ nguyên; rename không nhận null. */
    @Test
    void renameAndChangeDescription() {
        Role role = new Role("SUPPORT", "Hỗ trợ", "Mô tả", false, true);

        role.rename("Tên mới");
        role.changeDescription(null);

        assertThat(role.getName()).isEqualTo("Tên mới");
        assertThat(role.getDescription()).isNull();
        assertThat(role.getCode()).isEqualTo("SUPPORT");
        assertThat(role.isSystem()).isFalse();
        assertThat(role.isAssignable()).isTrue();
        assertThatThrownBy(() -> role.rename(null)).isInstanceOf(NullPointerException.class);
    }
}
