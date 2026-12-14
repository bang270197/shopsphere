import { describe, expect, it } from "vitest";
import { defaultPermissions } from "@/lib/permissions";
import { ADMIN_NAV, adminSignInHref, firstAllowedHref, navItemFor, permissionForPath, safeAdminNext, visibleNav } from "./adminNav";

const staff = { active: true, permissions: defaultPermissions("STAFF") };
const admin = { active: true, permissions: defaultPermissions("ADMIN") };

describe("admin nav", () => {
  it("maps every path of a section (and its children) to that section's permission", () => {
    expect(permissionForPath("/admin")).toBe("dashboard.view");
    expect(permissionForPath("/admin/san-pham/p001")).toBe("products.view");
    // The create page changes data, so it needs the manage permission (0019).
    expect(permissionForPath("/admin/san-pham/moi")).toBe("products.manage");
    expect(permissionForPath("/admin/don-hang/SS202612120001")).toBe("orders.view");
    expect(permissionForPath("/admin/nhan-vien/s002")).toBe("staff.view");
    expect(permissionForPath("/admin/xu-ly-giao-hang")).toBe("fulfilment.manage");
    expect(permissionForPath("/admin/khong-co")).toBeUndefined();
    expect(navItemFor("/admin/don-hang-khac")).toBeUndefined();
  });

  it("filters the menu by permission", () => {
    expect(visibleNav(admin)).toHaveLength(ADMIN_NAV.length);
    expect(visibleNav(staff).map((i) => i.label)).not.toContain("Nhân viên & phân quyền");
    expect(visibleNav({ active: false, permissions: admin.permissions })).toEqual([]);
  });

  it("lands on the first permitted section", () => {
    expect(firstAllowedHref(admin)).toBe("/admin");
    expect(firstAllowedHref({ active: true, permissions: ["orders.view"] })).toBe("/admin/don-hang");
    expect(firstAllowedHref({ active: true, permissions: [] })).toBe("/admin");
  });

  it("accepts only same-site /admin paths as next", () => {
    expect(safeAdminNext("/admin/don-hang?trang=2")).toBe("/admin/don-hang?trang=2");
    for (const bad of [undefined, "", "/", "/tai-khoan", "//admin", "/admin\\x", "https://x.vn/admin", "/administrator", "/admin/dang-nhap", "/admin/dang-nhap?next=/admin", "/admin/\u0000"]) {
      expect(safeAdminNext(bad)).toBeUndefined();
    }
  });

  it("builds the sign-in link with next and reason", () => {
    expect(adminSignInHref("/admin")).toBe("/admin/dang-nhap");
    expect(adminSignInHref("/admin/don-hang")).toBe("/admin/dang-nhap?next=%2Fadmin%2Fdon-hang");
    expect(adminSignInHref("/admin", "disabled")).toBe("/admin/dang-nhap?ly-do=vo-hieu");
    expect(adminSignInHref("/admin/ton-kho", "expired")).toBe("/admin/dang-nhap?next=%2Fadmin%2Fton-kho&ly-do=het-han");
  });
});
