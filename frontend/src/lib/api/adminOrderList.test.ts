import { describe, expect, it } from "vitest";
import type { AdminOrder } from "../models/admin";
import type { Order, OrderStatus, PaymentMethod, PaymentStatus } from "../models/order";
import { adminOrderCounts, adminOrderListQuery } from "./adminOrderList";

let n = 0;
function row(patch: { status?: OrderStatus; method?: PaymentMethod; payment?: PaymentStatus; placedAt?: string; name?: string; phone?: string; recipient?: string; code?: string }): AdminOrder {
  n += 1;
  const code = patch.code ?? `SS20261212${String(n).padStart(4, "0")}`;
  const order = {
    code,
    status: patch.status ?? "CONFIRMED",
    placedAt: patch.placedAt ?? `2026-12-12T0${n % 10}:00:00.000Z`,
    shippingAddress: { recipient: patch.recipient ?? "Người Nhận", phone: "0911111111" },
    payment: { method: patch.method ?? "COD", status: patch.payment ?? "PENDING", amount: 1, attempts: [] },
  } as unknown as Order;
  return { order, customer: { name: patch.name ?? "Nguyễn Văn An", phone: patch.phone ?? "0901234567" } };
}

const rows = [
  row({ code: "SS202612110001", status: "COMPLETED", payment: "SUCCEEDED", placedAt: "2026-12-11T05:00:00.000Z", name: "Trần Thị Bích", phone: "0988777666" }),
  row({ code: "SS202612110002", status: "CANCELLED", payment: "PENDING", placedAt: "2026-12-11T06:00:00.000Z", name: "Lê Đức Anh", phone: "0977123456" }),
  row({ code: "SS202612120001", status: "PENDING_PAYMENT", method: "MOCK_PAYMENT", payment: "PENDING", placedAt: "2026-12-12T01:00:00.000Z", name: "Trần Thị Bích", phone: "0988777666" }),
  row({ code: "SS202612120002", status: "CONFIRMED", method: "MOCK_PAYMENT", payment: "SUCCEEDED", placedAt: "2026-12-12T02:00:00.000Z", name: "Phạm Quốc Việt", phone: "0933000111", recipient: "Phạm Hồng Nhung" }),
  row({ code: "SS202612120003", status: "CONFIRMED", placedAt: "2026-12-12T03:00:00.000Z", name: "Lê Đức Anh", phone: "0977123456" }),
];
const codes = (q: Parameters<typeof adminOrderListQuery>[1]) => adminOrderListQuery(rows, q).items.map((r) => r.order.code);

describe("adminOrderListQuery", () => {
  it("newest first, equal times by code", () => {
    expect(codes({})).toEqual(["SS202612120003", "SS202612120002", "SS202612120001", "SS202612110002", "SS202612110001"]);
  });

  it("searches code (partial, case, spaces), customer name and recipient name without diacritics, and phone digits", () => {
    expect(codes({ q: "ss20261212 0002" })).toEqual(["SS202612120002"]);
    expect(codes({ q: "bich" })).toEqual(["SS202612120001", "SS202612110001"]);
    expect(codes({ q: "duc anh" })).toEqual(["SS202612120003", "SS202612110002"]);
    expect(codes({ q: "hong nhung" })).toEqual(["SS202612120002"]);
    expect(codes({ q: "0977 123" })).toEqual(["SS202612120003", "SS202612110002"]);
    expect(codes({ q: "09" })).toEqual([]);
    expect(codes({ q: "   " })).toHaveLength(5);
  });

  it("filters status, payment status (as shown), method and day, all combined", () => {
    expect(codes({ status: "CONFIRMED" })).toEqual(["SS202612120003", "SS202612120002"]);
    expect(codes({ paymentStatus: "SUCCEEDED" })).toEqual(["SS202612120002", "SS202612110001"]);
    expect(codes({ paymentStatus: "PENDING" })).toEqual(["SS202612120003", "SS202612120001"]);
    expect(codes({ paymentMethod: "MOCK_PAYMENT" })).toEqual(["SS202612120002", "SS202612120001"]);
    expect(codes({ from: "2026-12-12" })).toHaveLength(3);
    expect(codes({ to: "2026-12-11" })).toEqual(["SS202612110002", "SS202612110001"]);
    expect(codes({ q: "le duc", status: "CONFIRMED", paymentMethod: "COD", paymentStatus: "PENDING", from: "2026-12-12", to: "2026-12-12" })).toEqual(["SS202612120003"]);
  });

  it("counts every status except under the status filter and keeps them in step with the other filters", () => {
    const page = adminOrderListQuery(rows, { status: "CANCELLED", paymentMethod: "COD" });
    expect(page.total).toBe(1);
    expect(page.counts.all).toBe(3);
    expect(page.counts.byStatus).toMatchObject({ CANCELLED: 1, CONFIRMED: 1, COMPLETED: 1, PENDING_PAYMENT: 0, SHIPPED: 0 });
    expect(Object.keys(adminOrderCounts(rows, {}).byStatus)).toHaveLength(9);
    expect(page.overall).toBe(5);
  });

  it("pages, and rejects bad ranges and paging", () => {
    expect(adminOrderListQuery(rows, { offset: 3, limit: 5 }).items).toHaveLength(2);
    expect(() => adminOrderListQuery(rows, { from: "2026-12-12", to: "2026-12-11" })).toThrow();
    expect(() => adminOrderListQuery(rows, { offset: -1 })).toThrow();
    expect(() => adminOrderListQuery(rows, { limit: 0 })).toThrow();
  });
});
