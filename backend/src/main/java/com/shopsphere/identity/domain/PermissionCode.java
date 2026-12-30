package com.shopsphere.identity.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * 14 mã quyền được seed sẵn trong bảng {@code permissions}, dạng {@code resource:action}: 12 mã của mục 3.3 thiết kế v1.0 (migration V2),
 * {@code user:delete} thêm bằng migration V5 (ticket 0042, ADR 0028) và {@code role:read} thêm bằng migration V6 (ticket 0043, ADR 0029).
 * Mã chuỗi ổn định nằm ở {@link #getCode()} (dùng cho {@code hasAuthority('order:update')}), không dựa vào {@code name()}.
 * {@code Permission.code} vẫn là {@code String} vì module khác sẽ thêm quyền mới bằng migration riêng.
 */
public enum PermissionCode {
    /** Xem sản phẩm. */
    PRODUCT_READ("product", "read"),
    /** Quản lý sản phẩm. */
    PRODUCT_MANAGE("product", "manage"),
    /** Tạo đơn hàng. */
    ORDER_CREATE("order", "create"),
    /** Xem đơn hàng của chính mình. */
    ORDER_READ_OWN("order", "read_own"),
    /** Xem mọi đơn hàng. */
    ORDER_READ("order", "read"),
    /** Cập nhật đơn hàng. */
    ORDER_UPDATE("order", "update"),
    /** Quản lý toàn bộ đơn hàng. */
    ORDER_MANAGE("order", "manage"),
    /** Quản lý tồn kho. */
    INVENTORY_MANAGE("inventory", "manage"),
    /** Xem người dùng. */
    USER_READ("user", "read"),
    /** Cập nhật người dùng. */
    USER_UPDATE("user", "update"),
    /** Xóa mềm người dùng (ticket 0042, migration V5; cấp cho ADMIN). */
    USER_DELETE("user", "delete"),
    /** Quản lý vai trò. */
    ROLE_MANAGE("role", "manage"),
    /** Xem danh sách vai trò (ticket 0043, migration V6; cấp cho ADMIN, độc lập với {@code role:manage}). */
    ROLE_READ("role", "read"),
    /** Quản lý quyền. */
    PERMISSION_MANAGE("permission", "manage");

    private final String resource;
    private final String action;
    private final String code;

    /** Ghép mã quyền từ tài nguyên và hành động để mã luôn khớp {@code resource:action}. */
    PermissionCode(String resource, String action) {
        this.resource = resource;
        this.action = action;
        this.code = resource + ":" + action;
    }

    /** Mã quyền {@code resource:action}, đúng như cột {@code permissions.code}. */
    public String getCode() {
        return code;
    }

    /** Tài nguyên, ví dụ {@code order}. */
    public String getResource() {
        return resource;
    }

    /** Hành động, ví dụ {@code read_own}. */
    public String getAction() {
        return action;
    }

    /**
     * Quyền chỉ-ADMIN (ADR 0013, nguyên tắc 1): {@code role:manage} và {@code permission:manage}; service từ chối gán
     * các quyền này cho bất kỳ vai trò nào khác {@code ADMIN}. Quyền gán vai trò cho user sẽ được thêm vào đây khi có.
     */
    public boolean isAdminOnly() {
        return this == ROLE_MANAGE || this == PERMISSION_MANAGE;
    }

    /** So sánh một mã quyền dạng chuỗi (ví dụ {@code Permission.getCode()}) với quyền này. */
    public boolean matches(String otherCode) {
        return code.equals(otherCode);
    }

    /** Tìm quyền theo mã chuỗi; rỗng nếu mã không thuộc 14 quyền seed. */
    public static Optional<PermissionCode> fromCode(String code) {
        return Arrays.stream(values()).filter(p -> p.matches(code)).findFirst();
    }
}
