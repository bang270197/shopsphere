import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { PRODUCTS } from "../mock/catalog-data";
import type { Product } from "../models/catalog";
import { ORDER_TRANSITIONS, STAFF_TRANSITIONS, canTransition, HOLD_DURATION_MS, INVENTORY_CHECK_LATENCY_MS } from "./orderEngine";
import { getAvailableUnits } from "./availability";
import { onHandUnits } from "./inventory";
import { listAddresses, signOut } from "./identity";
import { readDb, writeDb, DB_STORAGE_KEY } from "./mockDb";
import {
  advanceOrder,
  cancelOrder,
  fastForward,
  getOrder,
  markCodPaid,
  placeOrder,
  quoteOrder,
  refundOrder,
  reportPaymentResult,
  switchToCod,
} from "./orders";
import { setCatalog } from "./runtime";
import { T0, setup, teardown, type Fixture } from "./testkit";
import type { Order, OrderLineInput, OrderStatus, PaymentMethod } from "../models/order";

const MIN = 60_000;
const product = (id: string) => PRODUCTS.find((p) => p.id === id) as Product;
const BIG: OrderLineInput[] = [{ productId: "p004", quantity: 2 }]; // plenty of stock, sale price
const FEW: OrderLineInput[] = [{ productId: "p010", quantity: 3 }]; // 4 on hand

let fx: Fixture;
beforeEach(async () => void (fx = await setup()));
afterEach(teardown);

async function place(lines: OrderLineInput[] = BIG, method: PaymentMethod = "COD", extra: { quoteToken?: string; idempotencyKey?: string } = {}): Promise<Order> {
  const [address] = await listAddresses();
  return placeOrder({ lines, addressId: address.id, paymentMethod: method, ...extra });
}

/** Places an order and lets the inventory check finish. */
async function placed(lines: OrderLineInput[] = BIG, method: PaymentMethod = "COD"): Promise<Order> {
  const order = await place(lines, method);
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
  return getOrder(order.code);
}

/** Drives a fresh order to the requested status through legal steps only. */
async function orderAt(status: OrderStatus): Promise<Order> {
  switch (status) {
    case "PENDING_INVENTORY":
      return place(BIG, "COD");
    case "PENDING_PAYMENT":
      return placed(BIG, "MOCK_PAYMENT");
    case "CONFIRMED":
      return placed(BIG, "COD");
    case "PROCESSING": {
      const o = await placed();
      return advanceOrder(o.code, "PROCESSING");
    }
    case "SHIPPED": {
      const o = await placed();
      await advanceOrder(o.code, "PROCESSING");
      return advanceOrder(o.code, "SHIPPED");
    }
    case "COMPLETED": {
      const o = await orderAt("SHIPPED");
      return advanceOrder(o.code, "COMPLETED");
    }
    case "CANCELLED": {
      const o = await placed();
      return cancelOrder(o.code);
    }
    case "EXPIRED": {
      const o = await placed(BIG, "MOCK_PAYMENT");
      fx.advance(HOLD_DURATION_MS);
      return getOrder(o.code);
    }
    case "REJECTED_OUT_OF_STOCK": {
      await place(FEW, "COD");
      const second = await place(FEW, "COD");
      fx.advance(INVENTORY_CHECK_LATENCY_MS);
      return getOrder(second.code);
    }
  }
}

describe("placeOrder", () => {
  it("stores the order in PENDING_INVENTORY with payment PENDING, a price snapshot and the first history entry", async () => {
    const quote = await quoteOrder({ lines: BIG });
    const order = await place(BIG, "COD", { quoteToken: quote.quoteToken });
    expect(order.status).toBe("PENDING_INVENTORY");
    expect(order.payment).toMatchObject({ method: "COD", status: "PENDING", amount: quote.total, attempts: [] });
    expect(order.statusHistory).toEqual([{ status: "PENDING_INVENTORY", at: new Date(T0).toISOString(), by: "Khách hàng" }]);
    expect(order.lines).toEqual(quote.lines);
    expect(order).toMatchObject({ subtotal: quote.subtotal, shippingFee: quote.shippingFee, discount: 0, total: quote.total, currency: "VND" });
    expect(order.shipping).toEqual({ method: "Giao hàng tiêu chuẩn" });
    expect(order.reservation).toBe("NONE");
    const [address] = await listAddresses();
    expect(order.shippingAddress).toMatchObject({ recipient: address.recipient, phone: address.phone, province: address.province });
    expect(order.shippingAddress.fullAddress).toBe([address.street, address.ward, address.district, address.province].join(", "));
  });

  it("numbers orders SS + yyyymmdd (Vietnam date) + 4 digits, one sequence per day", async () => {
    const a = await place();
    const b = await place();
    expect(a.code).toBe("SS202612120001");
    expect(b.code).toBe("SS202612120002");
    fx.at(14 * 3_600_000); // 17:00 UTC = 00:00 next day in Vietnam
    expect((await place()).code).toBe("SS202612130001");
    expect(a.code).toMatch(/^SS\d{8}\d{4}$/);
  });

  it("requires sign-in, a payment method and one of the user's own addresses", async () => {
    const [address] = await listAddresses();
    await expect(placeOrder({ lines: BIG, addressId: "addr-404", paymentMethod: "COD" })).rejects.toMatchObject({ code: "INVALID_ADDRESS" });
    await expect(placeOrder({ lines: BIG, addressId: address.id, paymentMethod: "BITCOIN" as PaymentMethod })).rejects.toMatchObject({ code: "INVALID_PAYMENT_METHOD" });
    await signOut();
    await expect(placeOrder({ lines: BIG, addressId: address.id, paymentMethod: "COD" })).rejects.toMatchObject({ code: "UNAUTHENTICATED", status: 401 });
  });

  it("is idempotent for a repeated idempotency key", async () => {
    const a = await place(BIG, "COD", { idempotencyKey: "k1" });
    const b = await place(BIG, "COD", { idempotencyKey: "k1" });
    expect(b.code).toBe(a.code);
    expect(readDb().orders).toHaveLength(1);
  });

  it("returns OUT_OF_STOCK with the offending lines (requested vs available)", async () => {
    await expect(place([{ productId: "p010", quantity: 5 }])).rejects.toMatchObject({
      code: "OUT_OF_STOCK",
      details: { lines: [{ productId: "p010", name: product("p010").name, requested: 5, available: 4 }] },
    });
    await expect(place([{ productId: "p007", quantity: 1 }])).rejects.toMatchObject({
      code: "OUT_OF_STOCK",
      details: { lines: [expect.objectContaining({ requested: 1, available: 0 })] },
    });
    await expect(quoteOrder({ lines: [{ productId: "p010", quantity: 5 }] })).rejects.toMatchObject({ code: "OUT_OF_STOCK" });
    expect(readDb().orders).toHaveLength(0);
  });
});

describe("PRICE_CHANGED", () => {
  it("returns the new quote when the recomputed price differs from the one the customer saw, and nothing is stored", async () => {
    const seen = await quoteOrder({ lines: BIG });
    setCatalog({ getProduct: (id) => (id === "p004" ? { ...product("p004"), salePrice: 400000 } : undefined) });
    await expect(place(BIG, "COD", { quoteToken: seen.quoteToken })).rejects.toMatchObject({
      code: "PRICE_CHANGED",
      status: 409,
      details: { quote: { total: 800000 } },
    });
    expect(readDb().orders).toHaveLength(0);
    // The customer reviews the new quote and confirms again with its token.
    const fresh = await quoteOrder({ lines: BIG });
    const order = await place(BIG, "COD", { quoteToken: fresh.quoteToken });
    expect(order.total).toBe(800000);
  });
});

describe("tamper-proofing", () => {
  it("ignores price-like fields on client lines in quotes and orders", async () => {
    const clean = await quoteOrder({ lines: BIG });
    const evil = [{ productId: "p004", quantity: 2, price: 1, unitPrice: 1, lineTotal: 2, total: 1 }] as unknown as OrderLineInput[];
    expect(await quoteOrder({ lines: evil })).toEqual(clean);
    const order = await place(evil);
    expect(order.total).toBe(clean.total);
    expect(order.lines[0].unitPrice).toBe(449000);
    expect(order.lines[0].lineTotal).toBe(898000);
  });

  it("detects an edited snapshot in storage instead of rendering it", async () => {
    const order = await placed();
    const raw = JSON.parse(fx.storage.getItem(DB_STORAGE_KEY)!);
    raw.orders[0].total = 1;
    fx.storage.setItem(DB_STORAGE_KEY, JSON.stringify(raw));
    await expect(getOrder(order.code)).rejects.toMatchObject({ code: "SNAPSHOT_TAMPERED" });

    raw.orders[0].total = order.total;
    raw.orders[0].lines[0].unitPrice = 1;
    fx.storage.setItem(DB_STORAGE_KEY, JSON.stringify(raw));
    await expect(getOrder(order.code)).rejects.toMatchObject({ code: "SNAPSHOT_TAMPERED" });
  });
});

describe("snapshot", () => {
  it("never changes after placement: not with a catalog price change, nor an address edit or delete", async () => {
    const order = await placed();
    const before = JSON.stringify(await getOrder(order.code));
    setCatalog({ getProduct: (id) => ({ ...product(id), price: 1, salePrice: undefined, name: "Đổi tên" }) });
    for (const a of await listAddresses()) {
      const { deleteAddress } = await import("./identity");
      await deleteAddress(a.id);
    }
    expect(JSON.stringify(await getOrder(order.code))).toBe(before);
  });

  it("is only readable by its owner", async () => {
    const order = await place();
    await expect(getOrder("SS000000000000")).rejects.toMatchObject({ code: "ORDER_NOT_FOUND", status: 404 });
    await signOut();
    await expect(getOrder(order.code)).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
  });
});

describe("asynchronous inventory check", () => {
  it("keeps the order PENDING_INVENTORY until the simulated latency has passed", async () => {
    const order = await place(BIG, "COD");
    fx.advance(INVENTORY_CHECK_LATENCY_MS - 1);
    expect((await getOrder(order.code)).status).toBe("PENDING_INVENTORY");
    fx.advance(1);
    expect((await getOrder(order.code)).status).toBe("CONFIRMED");
  });

  it("COD: CONFIRMED with a non-expiring hold and payment still PENDING", async () => {
    const o = await placed(BIG, "COD");
    expect(o).toMatchObject({ status: "CONFIRMED", reservation: "HELD" });
    expect(o.expiresAt).toBeUndefined();
    expect(o.payment.status).toBe("PENDING");
    expect(o.statusHistory.map((h) => h.status)).toEqual(["PENDING_INVENTORY", "CONFIRMED"]);
  });

  it("Mock Payment: PENDING_PAYMENT with a hold that expires 15 minutes after creation", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    expect(o).toMatchObject({ status: "PENDING_PAYMENT", reservation: "HELD" });
    expect(o.expiresAt).toBe(new Date(T0 + 15 * MIN).toISOString());
    expect(o.payment.status).toBe("PENDING");
  });

  it("rejects an order whose stock was taken meanwhile, keeping nothing held and showing requested vs available", async () => {
    const o = await orderAt("REJECTED_OUT_OF_STOCK");
    expect(o.status).toBe("REJECTED_OUT_OF_STOCK");
    expect(o.reservation).toBe("NONE");
    expect(o.payment.status).toBe("PENDING");
    expect(o.shortages).toEqual([{ productId: "p010", name: product("p010").name, requested: 3, available: 1 }]);
    expect(o.statusHistory.map((h) => h.status)).toEqual(["PENDING_INVENTORY", "REJECTED_OUT_OF_STOCK"]);
    expect(getAvailableUnits(product("p010"))).toBe(1); // only the first order holds stock
  });

  it("is evaluated on read even when time jumps far ahead (check, then expiry, in order)", async () => {
    const o = await place(BIG, "MOCK_PAYMENT");
    fx.advance(HOLD_DURATION_MS + 5 * MIN);
    const read = await getOrder(o.code);
    expect(read.status).toBe("EXPIRED");
    expect(read.statusHistory.map((h) => h.status)).toEqual(["PENDING_INVENTORY", "PENDING_PAYMENT", "EXPIRED"]);
  });
});

describe("reservation-aware stock", () => {
  it("available = onHand - active reservations; onHand is untouched until SHIPPED", async () => {
    const p = product("p010");
    expect(getAvailableUnits(p)).toBe(4);
    const o = await placed(FEW, "COD");
    expect(onHandUnits(readDb(), p)).toBe(4);
    expect(getAvailableUnits(p)).toBe(1);
    await advanceOrder(o.code, "PROCESSING");
    expect(onHandUnits(readDb(), p)).toBe(4);
    expect(getAvailableUnits(p)).toBe(1);
    const shipped = await advanceOrder(o.code, "SHIPPED");
    expect(shipped.reservation).toBe("CONVERTED");
    expect(onHandUnits(readDb(), p)).toBe(1);
    expect(getAvailableUnits(p)).toBe(1);
    await advanceOrder(o.code, "COMPLETED");
    expect(onHandUnits(readDb(), p)).toBe(1);
  });

  it("does not hold stock before the inventory check has finished", async () => {
    await place(FEW, "COD");
    expect(getAvailableUnits(product("p010"))).toBe(4);
  });

  it("works per variant, and a product with variants sums its variants", async () => {
    const p = product("p022");
    const total = getAvailableUnits(p);
    await placed([{ productId: "p022", variantSku: "LAV-00022-02", quantity: 1 }], "COD");
    expect(getAvailableUnits(p, "LAV-00022-02")).toBe(1);
    expect(getAvailableUnits(p)).toBe(total - 1);
  });

  it("releases the hold on CANCELLED, EXPIRED and REJECTED (nothing was held)", async () => {
    const p = product("p010");
    const a = await placed(FEW, "COD");
    expect(getAvailableUnits(p)).toBe(1);
    await cancelOrder(a.code);
    expect(getAvailableUnits(p)).toBe(4);
    expect((await getOrder(a.code)).reservation).toBe("RELEASED");

    const b = await placed(FEW, "MOCK_PAYMENT");
    expect(getAvailableUnits(p)).toBe(1);
    fx.advance(HOLD_DURATION_MS);
    expect((await getOrder(b.code)).status).toBe("EXPIRED");
    expect(getAvailableUnits(p)).toBe(4);
  });

  it("lets a waiting customer buy the stock once an unpaid hold has lapsed", async () => {
    await placed(FEW, "MOCK_PAYMENT");
    await expect(place(FEW)).rejects.toMatchObject({ code: "OUT_OF_STOCK" });
    fx.advance(HOLD_DURATION_MS);
    expect((await placed(FEW, "COD")).status).toBe("CONFIRMED");
  });

  it("a staff cancel before shipping releases the hold; after shipping nothing can be cancelled", async () => {
    const o = await placed(FEW, "COD");
    await advanceOrder(o.code, "PROCESSING");
    await advanceOrder(o.code, "CANCELLED", { reason: "Hết hàng thực tế" });
    expect(getAvailableUnits(product("p010"))).toBe(4);
    const shipped = await orderAt("SHIPPED");
    await expect(advanceOrder(shipped.code, "CANCELLED")).rejects.toMatchObject({ code: "ILLEGAL_TRANSITION" });
  });
});

describe("Mock Payment outcomes", () => {
  it("success inside the window confirms the order, stops the clock and logs the attempt", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    fx.advance(5 * MIN);
    const paid = await reportPaymentResult(o.code, "success");
    expect(paid).toMatchObject({ status: "CONFIRMED", payment: { status: "SUCCEEDED", attempts: [{ result: "SUCCEEDED" }] }, reservation: "HELD" });
    expect(paid.expiresAt).toBeUndefined();
    expect(paid.payment.paidAt).toBeDefined();
    fx.advance(60 * MIN);
    expect((await getOrder(o.code)).status).toBe("CONFIRMED");
  });

  it("failure keeps the order PENDING_PAYMENT and the payment PENDING; retry works while the hold lasts and the hold is never extended", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    const first = await reportPaymentResult(o.code, "failure");
    expect(first).toMatchObject({ status: "PENDING_PAYMENT", payment: { status: "PENDING", attempts: [{ result: "FAILED" }] } });
    fx.advance(4 * MIN);
    await reportPaymentResult(o.code, "failure");
    fx.advance(4 * MIN);
    const done = await reportPaymentResult(o.code, "success");
    expect(done.payment.attempts.map((a) => a.result)).toEqual(["FAILED", "FAILED", "SUCCEEDED"]);
    expect(done.status).toBe("CONFIRMED");
    expect(first.expiresAt).toBe(o.expiresAt);
  });

  it("failure then window lapse: EXPIRED with both statuses expired and the reason recorded", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    await reportPaymentResult(o.code, "failure");
    fx.advance(HOLD_DURATION_MS);
    const expired = await getOrder(o.code);
    expect(expired).toMatchObject({ status: "EXPIRED", expiredReason: "HOLD_LAPSED", reservation: "RELEASED", payment: { status: "EXPIRED" } });
    expect(expired.expiresAt).toBeUndefined();
    expect(expired.statusHistory.at(-1)).toEqual({ status: "EXPIRED", at: new Date(T0 + HOLD_DURATION_MS).toISOString(), by: "Hệ thống" });
  });

  it("a late success never revives an expired order: it is logged LATE_IGNORED, once", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    fx.advance(HOLD_DURATION_MS + MIN);
    const late = await reportPaymentResult(o.code, "success");
    expect(late.status).toBe("EXPIRED");
    expect(late.payment.status).toBe("EXPIRED");
    expect(late.payment.attempts.map((a) => a.result)).toEqual(["LATE_IGNORED"]);
    expect(late.reservation).toBe("RELEASED");
    const again = await reportPaymentResult(o.code, "success");
    expect(again.payment.attempts).toHaveLength(1);
    expect((await reportPaymentResult(o.code, "failure")).payment.attempts).toHaveLength(1);
  });

  it("a late success after the customer cancelled is ignored too", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    await cancelOrder(o.code);
    const late = await reportPaymentResult(o.code, "success");
    expect(late.status).toBe("CANCELLED");
    expect(late.payment.status).toBe("PENDING");
    expect(late.payment.attempts.map((a) => a.result)).toEqual(["LATE_IGNORED"]);
  });

  it("is idempotent: reporting success twice leaves one SUCCEEDED attempt", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    await reportPaymentResult(o.code, "success");
    const again = await reportPaymentResult(o.code, "success");
    expect(again.payment.attempts).toHaveLength(1);
    expect(again.statusHistory.map((h) => h.status)).toEqual(["PENDING_INVENTORY", "PENDING_PAYMENT", "CONFIRMED"]);
  });

  it("refuses a payment report before the inventory check ends, or for a COD order", async () => {
    const early = await place(BIG, "MOCK_PAYMENT");
    await expect(reportPaymentResult(early.code, "success")).rejects.toMatchObject({ code: "ILLEGAL_TRANSITION" });
    const cod = await placed(BIG, "COD");
    await expect(reportPaymentResult(cod.code, "success")).rejects.toMatchObject({ code: "ILLEGAL_TRANSITION" });
  });
});

describe("switchToCod", () => {
  it("confirms the order, makes the hold non-expiring and leaves the payment PENDING", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    await reportPaymentResult(o.code, "failure");
    const switched = await switchToCod(o.code);
    expect(switched).toMatchObject({ status: "CONFIRMED", reservation: "HELD", payment: { method: "COD", status: "PENDING" } });
    expect(switched.expiresAt).toBeUndefined();
    expect(switched.payment.attempts.map((a) => a.result)).toEqual(["FAILED"]);
    fx.advance(HOLD_DURATION_MS * 4);
    expect((await getOrder(o.code)).status).toBe("CONFIRMED");
    expect((await switchToCod(o.code)).statusHistory).toEqual(switched.statusHistory);
  });

  it("is refused after expiry, or for an order that never waited for payment", async () => {
    const expired = await orderAt("EXPIRED");
    await expect(switchToCod(expired.code)).rejects.toMatchObject({ code: "ILLEGAL_TRANSITION" });
    const cod = await placed(BIG, "COD");
    await expect(switchToCod(cod.code)).rejects.toMatchObject({ code: "ILLEGAL_TRANSITION" });
  });
});

describe("COD payment", () => {
  it("stays PENDING through delivery and completion until staff record the cash", async () => {
    const o = await placed(BIG, "COD");
    expect((await advanceOrder(o.code, "PROCESSING")).payment.status).toBe("PENDING");
    await expect(markCodPaid(o.code)).rejects.toMatchObject({ code: "ILLEGAL_TRANSITION" });
    expect((await advanceOrder(o.code, "SHIPPED")).payment.status).toBe("PENDING");
    const done = await advanceOrder(o.code, "COMPLETED");
    expect(done.status).toBe("COMPLETED");
    expect(done.payment.status).toBe("PENDING");
    const paid = await markCodPaid(o.code);
    expect(paid.payment).toMatchObject({ status: "SUCCEEDED", method: "COD" });
    expect(paid.payment.paidAt).toBeDefined();
    expect((await markCodPaid(o.code)).payment.paidAt).toBe(paid.payment.paidAt);
  });

  it("can be recorded at delivery, before COMPLETED, and only for COD orders", async () => {
    const shipped = await orderAt("SHIPPED");
    expect((await markCodPaid(shipped.code)).payment.status).toBe("SUCCEEDED");
    const mock = await placed(BIG, "MOCK_PAYMENT");
    await expect(markCodPaid(mock.code)).rejects.toMatchObject({ code: "ILLEGAL_TRANSITION" });
  });

  it("no customer action changes it: cancelling a CONFIRMED COD order leaves it PENDING", async () => {
    const o = await placed(BIG, "COD");
    const cancelled = await cancelOrder(o.code, "Đổi ý");
    expect(cancelled.payment.status).toBe("PENDING");
    expect(cancelled.refunds).toEqual([]);
    expect(cancelled).toMatchObject({ cancelledBy: "customer", cancelReason: "Đổi ý" });
    expect(cancelled.cancelledAt).toBeDefined();
  });
});

describe("state machine", () => {
  const ALL = Object.keys(ORDER_TRANSITIONS) as OrderStatus[];

  it("matches the Owner's table", () => {
    expect(ORDER_TRANSITIONS).toEqual({
      PENDING_INVENTORY: ["PENDING_PAYMENT", "CONFIRMED", "REJECTED_OUT_OF_STOCK"],
      PENDING_PAYMENT: ["CONFIRMED", "EXPIRED", "CANCELLED"],
      CONFIRMED: ["PROCESSING", "CANCELLED"],
      PROCESSING: ["SHIPPED", "CANCELLED"],
      SHIPPED: ["COMPLETED"],
      COMPLETED: [],
      CANCELLED: [],
      EXPIRED: [],
      REJECTED_OUT_OF_STOCK: [],
    });
    for (const from of ALL) for (const to of ALL) expect(canTransition(from, to)).toBe(ORDER_TRANSITIONS[from].includes(to));
  });

  it("staff drive CONFIRMED -> PROCESSING -> SHIPPED -> COMPLETED and may cancel (also while awaiting payment) until shipping; the rest is system or customer driven", () => {
    expect(STAFF_TRANSITIONS).toEqual({ PENDING_PAYMENT: ["CANCELLED"], CONFIRMED: ["PROCESSING", "CANCELLED"], PROCESSING: ["SHIPPED", "CANCELLED"], SHIPPED: ["COMPLETED"] });
  });

  // Every (status, target) pair through the public staff API: legal ones move, everything else is ILLEGAL_TRANSITION and changes nothing.
  for (const from of ALL) {
    for (const to of ALL) {
      const legal = STAFF_TRANSITIONS[from]?.includes(to) ?? false;
      if (from === to) continue;
      it(`advanceOrder ${from} -> ${to} is ${legal ? "allowed" : "rejected"}`, async () => {
        const order = await orderAt(from);
        if (legal) {
          expect((await advanceOrder(order.code, to)).status).toBe(to);
        } else {
          await expect(advanceOrder(order.code, to)).rejects.toMatchObject({ code: "ILLEGAL_TRANSITION", status: 409, details: { from, to } });
          expect((await getOrder(order.code)).status).toBe(from);
        }
      });
    }
  }

  it.each(ALL)("customer cancel from %s", async (from) => {
    const order = await orderAt(from);
    const allowed = from === "PENDING_PAYMENT" || from === "CONFIRMED";
    if (allowed) {
      const cancelled = await cancelOrder(order.code);
      expect(cancelled.status).toBe("CANCELLED");
      expect((await cancelOrder(order.code)).statusHistory).toEqual(cancelled.statusHistory);
    } else if (from === "CANCELLED") {
      expect((await cancelOrder(order.code)).status).toBe("CANCELLED");
    } else {
      await expect(cancelOrder(order.code)).rejects.toMatchObject({ code: "ILLEGAL_TRANSITION" });
    }
  });

  it("advancing to the current status is a no-op (idempotent)", async () => {
    const o = await orderAt("PROCESSING");
    const again = await advanceOrder(o.code, "PROCESSING");
    expect(again.statusHistory).toEqual(o.statusHistory);
  });

  it("records every status change in statusHistory with timestamps in order", async () => {
    const o = await orderAt("COMPLETED");
    expect(o.statusHistory.map((h) => h.status)).toEqual(["PENDING_INVENTORY", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED"]);
    const times = o.statusHistory.map((h) => Date.parse(h.at));
    expect([...times].sort((a, b) => a - b)).toEqual(times);
  });
});

describe("shipping data: nothing is generated", () => {
  it("stores carrier, tracking code and estimate only when staff supply them", async () => {
    const o = await placed();
    await advanceOrder(o.code, "PROCESSING");
    const bare = await advanceOrder(o.code, "SHIPPED");
    expect(bare.shipping).toEqual({ method: "Giao hàng tiêu chuẩn" });
    expect(Object.keys(bare.shipping!)).toEqual(["method"]);

    const o2 = await placed();
    await advanceOrder(o2.code, "PROCESSING");
    const full = await advanceOrder(o2.code, "SHIPPED", { carrier: " Giao Hàng Nhanh ", trackingCode: "GHN123456", estimatedDelivery: "2026-12-15" });
    expect(full.shipping).toEqual({ method: "Giao hàng tiêu chuẩn", carrier: "Giao Hàng Nhanh", trackingCode: "GHN123456", estimatedDelivery: "2026-12-15" });
  });

  it("treats blank input as absent and rejects a malformed date", async () => {
    const o = await placed();
    await advanceOrder(o.code, "PROCESSING");
    await expect(advanceOrder(o.code, "SHIPPED", { estimatedDelivery: "15/12/2026" })).rejects.toMatchObject({ code: "VALIDATION_FAILED" });
    expect((await getOrder(o.code)).status).toBe("PROCESSING");
    const shipped = await advanceOrder(o.code, "SHIPPED", { carrier: "  ", trackingCode: "", estimatedDelivery: "" });
    expect(shipped.shipping).toEqual({ method: "Giao hàng tiêu chuẩn" });
  });
});

describe("refunds", () => {
  it("cancelling an order whose payment succeeded refunds it fully (simulated)", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    await reportPaymentResult(o.code, "success");
    const cancelled = await cancelOrder(o.code, "Đặt nhầm");
    expect(cancelled.payment.status).toBe("REFUNDED");
    expect(cancelled.refunds).toEqual([{ at: expect.any(String), amount: o.total, reason: "Hủy đơn hàng" }]);
    expect(cancelled.reservation).toBe("RELEASED");
  });

  it("refundOrder appends to refunds[]: partial first, then REFUNDED once everything is returned", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    await reportPaymentResult(o.code, "success");
    const partial = await refundOrder(o.code, 100000, "Hoàn một phần");
    expect(partial.payment.status).toBe("PARTIALLY_REFUNDED");
    expect(partial.refunds).toEqual([{ at: expect.any(String), amount: 100000, reason: "Hoàn một phần" }]);
    const rest = await refundOrder(o.code, o.total - 100000);
    expect(rest.payment.status).toBe("REFUNDED");
    expect(rest.refunds.map((r) => r.amount)).toEqual([100000, o.total - 100000]);
    await expect(refundOrder(o.code, 1)).rejects.toMatchObject({ code: "INVALID_REFUND" });
  });

  it("refuses over-refunds, non-integers and refunds of unpaid orders", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    await expect(refundOrder(o.code, 1000)).rejects.toMatchObject({ code: "INVALID_REFUND" });
    await reportPaymentResult(o.code, "success");
    await expect(refundOrder(o.code, o.total + 1)).rejects.toMatchObject({ code: "INVALID_REFUND", details: { remaining: o.total } });
    await expect(refundOrder(o.code, 0)).rejects.toMatchObject({ code: "INVALID_REFUND" });
    await expect(refundOrder(o.code, 10.5)).rejects.toMatchObject({ code: "INVALID_REFUND" });
  });
});

describe("simulation clock", () => {
  it("fastForward moves the adapter clock so a hold can be lapsed without waiting", async () => {
    const o = await placed(BIG, "MOCK_PAYMENT");
    await fastForward(15 * MIN);
    expect((await getOrder(o.code)).status).toBe("EXPIRED");
  });
});

describe("persistence", () => {
  it("survives a reload: the order, hold and address book come back from storage", async () => {
    const o = await placed(FEW, "COD");
    const raw = fx.storage.getItem(DB_STORAGE_KEY)!;
    writeDb(JSON.parse(raw));
    expect((await getOrder(o.code)).status).toBe("CONFIRMED");
    expect(getAvailableUnits(product("p010"))).toBe(1);
  });

  it("falls back to a fresh seeded state when storage holds garbage", async () => {
    fx.storage.setItem(DB_STORAGE_KEY, "{not json");
    expect(readDb().orders).toEqual([]);
    expect(readDb().session).toBeNull();
  });
});
