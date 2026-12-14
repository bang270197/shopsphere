import { describe, expect, it } from "vitest";
import { FIXTURE_NOW, ORDER_FIXTURES } from "@/lib/mock/order-fixtures";
import type { Order, OrderStatus, PaymentMethod, PaymentStatus } from "@/lib/models/order";
import { availableActions } from "./orderStateViewModel";

/**
 * Truth table for `availableActions(order, now)` (ticket 0014): every order status x payment method x hold (none, live,
 * exactly lapsed, long lapsed) x attempts (none, some) x payment status. The expectations are written from the Owner's
 * rules, not from the implementation.
 */
const base = ORDER_FIXTURES.find((f) => f.id === "awaiting-mock")!.order;
const STATUSES: OrderStatus[] = ["PENDING_INVENTORY", "PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED", "EXPIRED", "REJECTED_OUT_OF_STOCK"];
const METHODS: PaymentMethod[] = ["COD", "MOCK_PAYMENT"];
const PAYMENTS: PaymentStatus[] = ["PENDING", "SUCCEEDED", "EXPIRED", "REFUNDED", "PARTIALLY_REFUNDED"];
const NOW = FIXTURE_NOW;
const HOLDS: [string, string | undefined][] = [
  ["no hold", undefined],
  ["live hold", new Date(NOW + 60_000).toISOString()],
  ["hold ends exactly now", new Date(NOW).toISOString()],
  ["lapsed hold", new Date(NOW - 60_000).toISOString()],
];
const ATTEMPTS: [string, Order["payment"]["attempts"]][] = [
  ["no attempt", []],
  ["one failed attempt", [{ at: new Date(NOW - 120_000).toISOString(), result: "FAILED" }]],
];

function make(status: OrderStatus, method: PaymentMethod, payment: PaymentStatus, expiresAt: string | undefined, attempts: Order["payment"]["attempts"]): Order {
  return { ...base, status, expiresAt, payment: { ...base.payment, method, status: payment, attempts } };
}

describe("availableActions truth table", () => {
  for (const status of STATUSES) {
    for (const method of METHODS) {
      it(`${status} / ${method}: every payment status, hold and attempt combination`, () => {
        for (const [holdName, expiresAt] of HOLDS) {
          for (const [attemptName, attempts] of ATTEMPTS) {
            for (const payment of PAYMENTS) {
              const order = make(status, method, payment, expiresAt, attempts);
              const holdLive = expiresAt !== undefined && Date.parse(expiresAt) > NOW;
              const label = `${status} / ${method} / payment ${payment} / ${holdName} / ${attemptName}`;
              const actions = availableActions(order, NOW);
              const ids = actions.map((a) => a.id);
              const canPay = status === "PENDING_PAYMENT" && payment === "PENDING" && method === "MOCK_PAYMENT" && holdLive;
              const canCancel = status === "CONFIRMED" || (status === "PENDING_PAYMENT" && holdLive);
              const canTrack = status !== "PENDING_INVENTORY" && status !== "REJECTED_OUT_OF_STOCK";
              expect(ids.includes("pay"), label).toBe(canPay);
              expect(ids.includes("cancel"), label).toBe(canCancel);
              expect(ids.includes("track"), label).toBe(canTrack);
              expect(ids.includes("back-to-cart"), label).toBe(status === "REJECTED_OUT_OF_STOCK");
              expect(ids.filter((id) => id === "back-to-orders"), label).toHaveLength(1);
              if (canPay) expect(actions.find((a) => a.id === "pay")?.label, label).toBe(attempts.length > 0 ? "Thanh toán lại" : "Thanh toán ngay");
              // a button is hidden, never offered disabled: nothing outside the allowed set may appear, and nothing twice
              expect(new Set(ids).size, label).toBe(ids.length);
              for (const id of ids) expect(["pay", "cancel", "track", "back-to-cart", "back-to-orders", "continue-shopping"], label).toContain(id);
            }
          }
        }
      });
    }
  }

  it("pay goes to the gateway of this order and disappears the instant the hold reaches zero", () => {
    const order = make("PENDING_PAYMENT", "MOCK_PAYMENT", "PENDING", new Date(NOW + 1000).toISOString(), []);
    expect(availableActions(order, NOW).find((a) => a.id === "pay")).toMatchObject({ href: `/thanh-toan/cong-thanh-toan/${order.code}`, label: "Thanh toán ngay" });
    expect(availableActions(order, NOW + 999).some((a) => a.id === "pay")).toBe(true);
    expect(availableActions(order, NOW + 1000).some((a) => a.id === "pay")).toBe(false);
    expect(availableActions(order, NOW + 1000).some((a) => a.id === "cancel")).toBe(false);
  });

  it("the track action goes to the tracking screen of this order", () => {
    const order = make("SHIPPED", "COD", "PENDING", undefined, []);
    expect(availableActions(order, NOW).find((a) => a.id === "track")).toMatchObject({ kind: "link", href: `/don-hang/${order.code}/theo-doi`, label: "Theo dõi đơn hàng" });
  });

  it("cancel is a button (it opens the confirmation), the rest are links", () => {
    const actions = availableActions(make("CONFIRMED", "COD", "PENDING", undefined, []), NOW);
    expect(actions.find((a) => a.id === "cancel")?.kind).toBe("button");
    expect(actions.filter((a) => a.id !== "cancel").every((a) => a.kind === "link" && a.href)).toBe(true);
  });

  it("'back to the list' keeps the filters it is given and defaults to the plain list", () => {
    const order = make("COMPLETED", "COD", "SUCCEEDED", undefined, []);
    expect(availableActions(order, NOW).find((a) => a.id === "back-to-orders")?.href).toBe("/don-hang");
    expect(availableActions(order, NOW, { listHref: "/don-hang?tab=da-hoan-thanh&trang=2" }).find((a) => a.id === "back-to-orders")?.href).toBe("/don-hang?tab=da-hoan-thanh&trang=2");
  });
});
