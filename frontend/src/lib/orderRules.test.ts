import { describe, expect, it } from "vitest";
import type { Order, OrderStatus, PaymentStatus } from "./models/order";
import { ORDER_STATUSES } from "./api/orderList";
import { canTrackOrder, shownPaymentStatus } from "./orderRules";

describe("canTrackOrder", () => {
  const expected: Record<OrderStatus, boolean> = {
    PENDING_INVENTORY: false,
    PENDING_PAYMENT: true,
    CONFIRMED: true,
    PROCESSING: true,
    SHIPPED: true,
    COMPLETED: true,
    CANCELLED: true,
    EXPIRED: true,
    REJECTED_OUT_OF_STOCK: false,
  };
  it.each(ORDER_STATUSES.map((s) => [s]))("%s", (status) => {
    expect(canTrackOrder({ status })).toBe(expected[status]);
  });
});

describe("shownPaymentStatus", () => {
  const make = (status: OrderStatus, payStatus: PaymentStatus) => ({ status, payment: { status: payStatus } }) as Pick<Order, "status" | "payment">;
  it("is null for cancelled or rejected orders whose payment never happened", () => {
    expect(shownPaymentStatus(make("CANCELLED", "PENDING"))).toBeNull();
    expect(shownPaymentStatus(make("REJECTED_OUT_OF_STOCK", "PENDING"))).toBeNull();
  });
  it("otherwise is the stored payment status (an expired order keeps EXPIRED)", () => {
    expect(shownPaymentStatus(make("EXPIRED", "EXPIRED"))).toBe("EXPIRED");
    expect(shownPaymentStatus(make("CANCELLED", "REFUNDED"))).toBe("REFUNDED");
    expect(shownPaymentStatus(make("COMPLETED", "PENDING"))).toBe("PENDING");
  });
});
