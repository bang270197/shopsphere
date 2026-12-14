import { describe, expect, it } from "vitest";
import type { StaffChange } from "@/lib/models/admin";
import { describeChange } from "./changeText";

const base = { id: "sc1", staffId: "s002", at: "2026-12-12T03:00:00.000Z", byId: "s001", byName: "Lê Hoàng Nam" } as const;

describe("describeChange", () => {
  it("writes each kind in Vietnamese without raw codes", () => {
    const role: StaffChange = { ...base, kind: "ROLE", fromRole: "STAFF", toRole: "ADMIN", added: ["staff.view", "staff.manage"], removed: [] };
    expect(describeChange(role)).toEqual({ headline: "Đổi vai trò từ Nhân viên thành Quản trị viên", details: ["Cấp thêm: Xem nhân viên, Quản lý nhân viên và phân quyền"] });
    const perms: StaffChange = { ...base, kind: "PERMISSIONS", added: ["inventory.adjust"], removed: ["fulfilment.manage"] };
    expect(describeChange(perms).details).toEqual(["Cấp thêm: Điều chỉnh tồn kho", "Gỡ: Xử lý giao hàng"]);
    expect(describeChange({ ...base, kind: "STATUS", active: false }).headline).toBe("Vô hiệu hóa tài khoản");
    expect(describeChange({ ...base, kind: "STATUS", active: true }).headline).toBe("Kích hoạt lại tài khoản");
    expect(describeChange({ ...base, kind: "PROFILE", fields: ["name", "phone"] }).headline).toBe("Cập nhật họ tên, số điện thoại");
    for (const change of [role, perms]) expect(JSON.stringify(describeChange(change))).not.toMatch(/[a-z]+\.(view|manage|adjust)|ADMIN|STAFF/);
  });
});
