import { describe, expect, it } from "vitest";
import { FIXTURE_NOW, ORDER_FIXTURES } from "@/lib/mock/order-fixtures";
import type { Order, OrderStatus, PaymentMethod, PaymentStatus } from "@/lib/models/order";
import { REFUND_NONE_RECORDED, SHIPPING_MISSING_NOTE, SHIPPING_PENDING_NOTE, orderDetailViewModel } from "./orderDetailViewModel";
import { FORBIDDEN_FEATURES, RAW_CODES } from "./orderTestKit";

const fixture = (id: string): Order => ORDER_FIXTURES.find((f) => f.id === id)!.order;
const detail = (id: string, now = FIXTURE_NOW) => orderDetailViewModel(fixture(id), now);

const STATUSES: OrderStatus[] = ["PENDING_INVENTORY", "PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED", "EXPIRED", "REJECTED_OUT_OF_STOCK"];
const PAYMENTS: PaymentStatus[] = ["PENDING", "SUCCEEDED", "EXPIRED", "REFUNDED", "PARTIALLY_REFUNDED"];
const METHODS: PaymentMethod[] = ["COD", "MOCK_PAYMENT"];

function* combinations(): Generator<Order> {
  const base = fixture("confirmed-cod");
  for (const status of STATUSES) for (const payment of PAYMENTS) for (const method of METHODS) {
    yield {
      ...base,
      status,
      payment: { ...base.payment, method, status: payment },
      refunds: payment === "REFUNDED" ? [{ at: base.placedAt, amount: base.total, reason: "Hủy đơn hàng" }] : payment === "PARTIALLY_REFUNDED" ? [{ at: base.placedAt, amount: 100000, reason: "Hoàn tiền một phần" }] : [],
      expiresAt: status === "PENDING_PAYMENT" ? "2026-12-12T03:10:00.000Z" : undefined,
      shortages: status === "REJECTED_OUT_OF_STOCK" ? [{ productId: "x", name: "Ấm siêu tốc", requested: 3, available: 1 }] : undefined,
    };
  }
}

describe("orderDetailViewModel: group 1, general information", () => {
  it("carries the code, the order date and the two statuses separately", () => {
    const o = fixture("confirmed-cod");
    const m = detail("confirmed-cod");
    expect(m.general).toEqual({ code: o.code, placedAt: o.placedAt, status: "CONFIRMED", payment: { kind: "status", status: "PENDING" } });
  });

  it("order status and payment status stay independent for every reachable combination", () => {
    for (const order of combinations()) {
      const m = orderDetailViewModel(order, FIXTURE_NOW);
      expect(m.general.status).toBe(order.status);
      expect(m.general.payment).toEqual(m.payment.display);
    }
  });

  it("a cancelled or rejected order that never paid says no payment took place", () => {
    expect(detail("rejected-cod").general.payment).toEqual({ kind: "none" });
    expect(detail("cancelled-cod").general.payment).toEqual({ kind: "none" });
    expect(detail("cancelled-mock-refunded").general.payment).toEqual({ kind: "status", status: "REFUNDED" });
  });
});

describe("orderDetailViewModel: group 3, delivery", () => {
  it("shows the address snapshot and the shipping method", () => {
    const o = fixture("confirmed-cod");
    expect(detail("confirmed-cod").delivery).toMatchObject({
      recipient: o.shippingAddress.recipient,
      phone: o.shippingAddress.phone,
      address: o.shippingAddress.fullAddress,
      addressLabel: "Nhà riêng",
      method: "Giao hàng tiêu chuẩn",
    });
  });

  it("before shipping, no carrier, code or date is shown, only the Owner's note", () => {
    for (const id of ["checking-cod", "awaiting-mock", "confirmed-cod", "processing-cod"]) {
      const d = detail(id).delivery;
      expect(d.rows, id).toEqual([]);
      expect(d.note, id).toBe(SHIPPING_PENDING_NOTE);
    }
  });

  it("shows exactly the fields staff entered, with the estimate as a date", () => {
    expect(detail("shipped-cod").delivery.rows).toEqual([
      { label: "Đơn vị vận chuyển", value: "Giao Hàng Nhanh" },
      { label: "Mã vận đơn", value: "GHN260612345" },
      { label: "Dự kiến giao", value: "14/12/2026" },
    ]);
    expect(detail("shipped-cod").delivery.note).toBeUndefined();
    const partial = { ...fixture("shipped-cod"), shipping: { method: "Giao hàng tiêu chuẩn", trackingCode: "ABC123" } };
    expect(orderDetailViewModel(partial, FIXTURE_NOW).delivery.rows).toEqual([{ label: "Mã vận đơn", value: "ABC123" }]);
  });

  it("a shipped order whose shipping info staff never entered says so instead of inventing any", () => {
    const d = detail("shipped-mock").delivery;
    expect(d.rows).toEqual([]);
    expect(d.note).toBe(SHIPPING_MISSING_NOTE);
  });

  it("cancelled, expired and rejected orders do not promise a later shipping update", () => {
    for (const id of ["cancelled-cod", "expired-mock", "rejected-cod"]) expect(detail(id).delivery.note, id).toBeUndefined();
  });

  it("never fills carrier, tracking or date for any status when none were supplied", () => {
    for (const order of combinations()) {
      const m = orderDetailViewModel({ ...order, shipping: { method: "Giao hàng tiêu chuẩn" } }, FIXTURE_NOW);
      expect(m.delivery.rows).toEqual([]);
    }
  });
});

describe("orderDetailViewModel: group 4, payment", () => {
  it("states the method and the money breakdown as stored", () => {
    const o = fixture("confirmed-cod");
    const m = detail("confirmed-cod").payment;
    expect(m.methodLabel).toBe("Thanh toán khi nhận hàng (COD)");
    expect(m.totals).toEqual({ subtotal: o.subtotal, shippingFee: o.shippingFee, discount: o.discount, total: o.total });
    expect(detail("awaiting-mock").payment.methodLabel).toMatch(/Mock Payment/);
  });

  it("COD with payment still pending says how much is due on delivery", () => {
    expect(detail("confirmed-cod").payment.notes).toContain("Thanh toán khi nhận hàng — số tiền cần thanh toán: 1.237.000₫.");
    expect(detail("shipped-cod").payment.notes.join(" ")).toMatch(/số tiền cần thanh toán: 1\.237\.000₫/);
  });

  it("a paid order and a failed attempt keep their notes; refunds are not repeated as notes", () => {
    expect(detail("confirmed-mock").payment.notes.join(" ")).toMatch(/Thanh toán lúc 12\/12\/2026 10:01/);
    expect(detail("failed-mock").payment.notes.join(" ")).toMatch(/không thành công lúc 12\/12\/2026 10:02/);
    expect(detail("cancelled-mock-refunded").payment.notes.join(" ")).not.toMatch(/Đã hoàn/);
  });

  it("has no refund block for an order with no refund", () => {
    for (const id of ["confirmed-cod", "confirmed-mock", "awaiting-mock", "expired-mock", "rejected-cod", "cancelled-cod"]) expect(detail(id).payment.refund, id).toBeUndefined();
  });

  it("a full refund lists the refund, the total returned and nothing remaining", () => {
    const refund = detail("cancelled-mock-refunded").payment.refund!;
    expect(refund.entries).toEqual([{ at: fixture("cancelled-mock-refunded").refunds[0].at, amount: 1237000, reason: "Hủy đơn hàng" }]);
    expect(refund).toMatchObject({ totalRefunded: 1237000, remainingPaid: 0, missingRecords: false });
  });

  it("a partial refund lists every refund, the total returned and the remaining paid amount", () => {
    const base = fixture("completed-mock");
    const order: Order = {
      ...base,
      payment: { ...base.payment, status: "PARTIALLY_REFUNDED" },
      refunds: [
        { at: "2026-12-10T03:00:00.000Z", amount: 100000, reason: "Hoàn tiền một phần" },
        { at: "2026-12-11T03:00:00.000Z", amount: 37000, reason: "Hoàn tiền chênh lệch" },
      ],
    };
    const refund = orderDetailViewModel(order, FIXTURE_NOW).payment.refund!;
    expect(refund.entries).toHaveLength(2);
    expect(refund).toMatchObject({ totalRefunded: 137000, remainingPaid: 1100000, missingRecords: false });
  });

  it("a payment marked refunded with no refund record says so rather than inventing amounts", () => {
    const base = fixture("completed-mock");
    const refund = orderDetailViewModel({ ...base, payment: { ...base.payment, status: "REFUNDED" }, refunds: [] }, FIXTURE_NOW).payment.refund!;
    expect(refund).toMatchObject({ entries: [], missingRecords: true });
    expect(REFUND_NONE_RECORDED).toMatch(/Chưa có khoản hoàn tiền/);
  });
});

describe("orderDetailViewModel: group 5, actions", () => {
  const ids = (id: string, now = FIXTURE_NOW) => detail(id, now).actions.map((a) => a.id);

  it("offers only the Owner's actions: pay, track, cancel, back to the list (never shopping on)", () => {
    for (const order of combinations()) {
      for (const a of orderDetailViewModel(order, FIXTURE_NOW).actions) expect(["pay", "track", "cancel", "back-to-cart", "back-to-orders"]).toContain(a.id);
    }
  });

  it("a pending Mock Payment order within the hold: pay, track, cancel, back", () => {
    expect(ids("awaiting-mock")).toEqual(["pay", "track", "cancel", "back-to-orders"]);
  });

  it("the back link keeps the list filters when given", () => {
    const m = orderDetailViewModel(fixture("confirmed-cod"), FIXTURE_NOW, { listHref: "/don-hang?tab=da-xac-nhan" });
    expect(m.actions.find((a) => a.id === "back-to-orders")?.href).toBe("/don-hang?tab=da-xac-nhan");
    expect(detail("confirmed-cod").actions.find((a) => a.id === "back-to-orders")?.href).toBe("/don-hang");
  });

  it("an order still being checked or refused has only the way back (and the cart for a refused one)", () => {
    expect(ids("checking-cod")).toEqual(["back-to-orders"]);
    expect(ids("rejected-cod")).toEqual(["back-to-cart", "back-to-orders"]);
  });
});

describe("orderDetailViewModel: snapshot and wording", () => {
  it("is a pure function of the order: the live catalog, address book and clock are not inputs", () => {
    const o = fixture("confirmed-cod");
    expect(orderDetailViewModel(o, FIXTURE_NOW)).toEqual(orderDetailViewModel(structuredClone(o), FIXTURE_NOW));
  });

  it("never carries a raw status code or a forbidden feature, for every combination", () => {
    for (const order of combinations()) {
      const m = orderDetailViewModel(order, FIXTURE_NOW);
      const text = JSON.stringify({ delivery: m.delivery, payment: m.payment, actions: m.actions.map((a) => a.label), state: { ...m.state, actions: undefined } });
      expect(text.replace(/"(status|state|id|icon|tone|kind)":"[^"]*"/g, ""), `${order.status}/${order.payment.status}`).not.toMatch(RAW_CODES);
      expect(text).not.toMatch(FORBIDDEN_FEATURES);
    }
  });
});
