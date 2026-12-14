import { describe, expect, it } from "vitest";
import type { OrderStatus, PaymentMethod, PaymentStatus } from "@/lib/models/order";
import type { Permission } from "@/lib/models/staff";
import { adminOrderActions } from "./adminOrderActions";

const STATUSES: OrderStatus[] = ["PENDING_INVENTORY", "PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED", "EXPIRED", "REJECTED_OUT_OF_STOCK"];
const PAYMENTS: PaymentStatus[] = ["PENDING", "SUCCEEDED", "EXPIRED", "REFUNDED", "PARTIALLY_REFUNDED"];
const METHODS: PaymentMethod[] = ["COD", "MOCK_PAYMENT"];
const staffWith = (...permissions: Permission[]) => ({ active: true, permissions });
const ids = (status: OrderStatus, permissions: Permission[], active = true) => adminOrderActions({ status }, { active, permissions }).map((a) => a.id);

describe("adminOrderActions: status x permission truth table", () => {
  const manage: Permission[] = ["orders.view", "orders.manage"];
  const expected: Record<OrderStatus, string[]> = {
    PENDING_INVENTORY: [],
    PENDING_PAYMENT: ["cancel"],
    CONFIRMED: ["start-processing", "cancel"],
    PROCESSING: ["cancel"],
    SHIPPED: [],
    COMPLETED: [],
    CANCELLED: [],
    EXPIRED: [],
    REJECTED_OUT_OF_STOCK: [],
  };

  it.each(STATUSES)("%s with orders.manage", (status) => {
    expect(ids(status, manage)).toEqual(expected[status]);
  });

  it.each(STATUSES)("%s with orders.view only offers nothing to change", (status) => {
    expect(ids(status, ["orders.view"])).toEqual([]);
  });

  it("offers nothing to a missing, deactivated or unrelated account", () => {
    expect(adminOrderActions({ status: "CONFIRMED" }, null)).toEqual([]);
    expect(adminOrderActions({ status: "CONFIRMED" }, undefined)).toEqual([]);
    expect(ids("CONFIRMED", manage, false)).toEqual([]);
    expect(ids("CONFIRMED", ["products.view"])).toEqual([]);
  });

  it("never cancels after handover or on a terminal order", () => {
    for (const status of ["SHIPPED", "COMPLETED", "CANCELLED", "EXPIRED", "REJECTED_OUT_OF_STOCK"] as const) expect(ids(status, manage)).not.toContain("cancel");
  });

  it("start processing exists only for CONFIRMED, whatever the payment: it never depends on payment status or method", () => {
    for (const status of STATUSES) {
      for (const payment of PAYMENTS) {
        for (const method of METHODS) {
          const order = { status, payment: { status: payment, method } } as never;
          expect(adminOrderActions(order, staffWith(...manage)).some((a) => a.id === "start-processing")).toBe(status === "CONFIRMED");
        }
      }
    }
  });

  it("links to the fulfilment screen only for CONFIRMED, PROCESSING and SHIPPED and only with fulfilment.manage", () => {
    for (const status of STATUSES) {
      const withIt = ids(status, ["orders.view", "fulfilment.manage"]);
      expect(withIt.includes("to-fulfilment"), status).toBe(["CONFIRMED", "PROCESSING", "SHIPPED"].includes(status));
      expect(ids(status, ["orders.view"])).not.toContain("to-fulfilment");
    }
    const link = adminOrderActions({ status: "SHIPPED" }, staffWith("orders.view", "fulfilment.manage")).find((a) => a.id === "to-fulfilment");
    expect(link).toMatchObject({ kind: "link", href: "/admin/xu-ly-giao-hang?tab=dang-giao", label: "Đi tới xử lý giao hàng" });
    // The link lands on the tab the order is worked in.
    const hrefOf = (status: OrderStatus) => adminOrderActions({ status }, staffWith("fulfilment.manage")).find((a) => a.id === "to-fulfilment")?.href;
    expect(hrefOf("CONFIRMED")).toBe("/admin/xu-ly-giao-hang");
    expect(hrefOf("PROCESSING")).toBe("/admin/xu-ly-giao-hang?tab=dang-chuan-bi");
  });

  it("every action carries a Vietnamese label, never a code", () => {
    for (const status of STATUSES) for (const a of adminOrderActions({ status }, staffWith("orders.manage", "fulfilment.manage"))) expect(a.label).toMatch(/^[A-ZĐ][a-zà-ỹ ]+$/u);
  });
});
