import { describe, expect, it } from "vitest";
import type { OrderStatus } from "@/lib/models/order";
import type { Permission } from "@/lib/models/staff";
import { fulfilmentActions } from "./fulfilmentActions";

const STATUSES: OrderStatus[] = ["PENDING_INVENTORY", "PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED", "EXPIRED", "REJECTED_OUT_OF_STOCK"];
const ids = (status: OrderStatus, permissions: Permission[], active = true) => fulfilmentActions({ status }, { active, permissions }).map((a) => a.id);

describe("fulfilmentActions: status x permission truth table", () => {
  const expected: Record<OrderStatus, string[]> = {
    PENDING_INVENTORY: [],
    PENDING_PAYMENT: [],
    CONFIRMED: ["start"],
    PROCESSING: ["handover"],
    SHIPPED: ["complete", "edit-shipping"],
    COMPLETED: [],
    CANCELLED: [],
    EXPIRED: [],
    REJECTED_OUT_OF_STOCK: [],
  };

  it.each(STATUSES)("%s with fulfilment.manage", (status) => {
    expect(ids(status, ["fulfilment.manage"])).toEqual(expected[status]);
  });

  it.each(STATUSES)("%s without fulfilment.manage offers nothing, even with every order permission", (status) => {
    expect(ids(status, ["dashboard.view", "orders.view", "orders.manage", "inventory.adjust"])).toEqual([]);
  });

  it("offers nothing to a deactivated account or no account", () => {
    expect(ids("CONFIRMED", ["fulfilment.manage"], false)).toEqual([]);
    expect(fulfilmentActions({ status: "CONFIRMED" }, null)).toEqual([]);
    expect(fulfilmentActions({ status: "CONFIRMED" }, undefined)).toEqual([]);
  });

  it("one primary action per state; editing shipping is quiet and only while shipped", () => {
    for (const status of STATUSES) {
      const actions = fulfilmentActions({ status }, { active: true, permissions: ["fulfilment.manage"] });
      expect(actions.filter((a) => a.emphasis === "primary").length).toBe(actions.length > 0 ? 1 : 0);
    }
    expect(fulfilmentActions({ status: "SHIPPED" }, { active: true, permissions: ["fulfilment.manage"] }).find((a) => a.id === "edit-shipping")?.emphasis).toBe("quiet");
  });

  it("labels are the agreed Vietnamese wording, never codes", () => {
    const labels = (status: OrderStatus) => fulfilmentActions({ status }, { active: true, permissions: ["fulfilment.manage"] }).map((a) => a.label);
    expect(labels("CONFIRMED")).toEqual(["Bắt đầu chuẩn bị"]);
    expect(labels("PROCESSING")).toEqual(["Xác nhận bàn giao"]);
    expect(labels("SHIPPED")).toEqual(["Giao hàng thành công", "Sửa thông tin vận chuyển"]);
  });
});
