import { describe, expect, it } from "vitest";
import { FIXTURE_NOW, ORDER_FIXTURES } from "@/lib/mock/order-fixtures";
import type { Order, OrderStatus, PaymentAttempt, PaymentMethod, PaymentStatus } from "@/lib/models/order";
import { FORBIDDEN_FEATURES } from "./orderTestKit";
import { canTrackOrder } from "@/lib/orderRules";
import { ORDER_STATE_NUMBER, availableActions, deliverySteps, hasEnteredProcessing, orderStateViewModel, type OrderStateId } from "./orderStateViewModel";

const fixture = (id: string): Order => ORDER_FIXTURES.find((f) => f.id === id)!.order;
const vm = (id: string, now = FIXTURE_NOW) => orderStateViewModel(fixture(id), now);
const ids = (order: Order, now = FIXTURE_NOW) => availableActions(order, now).map((a) => a.id);
const MIN = 60_000;

const STATUSES: OrderStatus[] = ["PENDING_INVENTORY", "PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED", "EXPIRED", "REJECTED_OUT_OF_STOCK"];
const PAYMENTS: PaymentStatus[] = ["PENDING", "SUCCEEDED", "EXPIRED", "REFUNDED", "PARTIALLY_REFUNDED"];
const METHODS: PaymentMethod[] = ["COD", "MOCK_PAYMENT"];
const ATTEMPTS: PaymentAttempt[][] = [[], [{ at: "2026-12-12T02:58:00.000Z", result: "FAILED" }], [{ at: "2026-12-12T03:01:00.000Z", result: "LATE_IGNORED" }]];
const HOLDS: (string | undefined)[] = [undefined, "2026-12-12T03:10:00.000Z", "2026-12-12T02:50:00.000Z"]; // none, valid, lapsed

/** Every order x payment x method x attempts x hold combination, history consistent with the status. */
function* combinations(): Generator<Order> {
  const base = fixture("confirmed-cod");
  const history: Record<OrderStatus, OrderStatus[]> = {
    PENDING_INVENTORY: ["PENDING_INVENTORY"],
    PENDING_PAYMENT: ["PENDING_INVENTORY", "PENDING_PAYMENT"],
    CONFIRMED: ["PENDING_INVENTORY", "CONFIRMED"],
    PROCESSING: ["PENDING_INVENTORY", "CONFIRMED", "PROCESSING"],
    SHIPPED: ["PENDING_INVENTORY", "CONFIRMED", "PROCESSING", "SHIPPED"],
    COMPLETED: ["PENDING_INVENTORY", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED"],
    CANCELLED: ["PENDING_INVENTORY", "CONFIRMED", "CANCELLED"],
    EXPIRED: ["PENDING_INVENTORY", "PENDING_PAYMENT", "EXPIRED"],
    REJECTED_OUT_OF_STOCK: ["PENDING_INVENTORY", "REJECTED_OUT_OF_STOCK"],
  };
  for (const status of STATUSES) for (const payment of PAYMENTS) for (const method of METHODS) for (const attempts of ATTEMPTS) for (const expiresAt of HOLDS) {
    yield {
      ...base,
      status,
      statusHistory: history[status].map((s, i) => ({ status: s, at: new Date(Date.UTC(2026, 11, 12, 2, i)).toISOString() })),
      payment: { ...base.payment, method, status: payment, attempts },
      expiresAt,
      shortages: status === "REJECTED_OUT_OF_STOCK" ? [{ productId: "x", name: "Ấm siêu tốc", requested: 3, available: 1 }] : undefined,
    };
  }
}

describe("the ten-state catalogue", () => {
  const expected: [string, OrderStateId, number][] = [
    ["checking-cod", "checking-stock", 1],
    ["checking-mock", "checking-stock", 1],
    ["awaiting-mock", "awaiting-payment", 2],
    ["failed-mock", "payment-failed", 3],
    ["expired-mock", "expired", 4],
    ["rejected-cod", "rejected", 5],
    ["confirmed-cod", "confirmed", 6],
    ["confirmed-mock", "confirmed", 6],
    ["processing-cod", "processing", 7],
    ["shipped-cod", "shipped", 8],
    ["completed-mock", "completed", 9],
    ["cancelled-cod", "cancelled", 10],
  ];
  it.each(expected)("%s is state %s (number %i)", (id, state, number) => {
    const model = vm(id);
    expect(model.state).toBe(state);
    expect(model.number).toBe(number);
    expect(ORDER_STATE_NUMBER[state]).toBe(number);
  });

  it("every fixture maps to the state it declares, and all ten states are covered", () => {
    for (const f of ORDER_FIXTURES) expect(orderStateViewModel(f.order, FIXTURE_NOW).state, f.id).toBe(f.state);
    expect(new Set(ORDER_FIXTURES.map((f) => f.state)).size).toBe(10);
  });

  it("state 1: spinner, neutral, honest wording, no success, no countdown, no actions besides navigation", () => {
    const m = vm("checking-cod");
    expect(m).toMatchObject({ icon: "spinner", tone: "neutral", headline: "Đang kiểm tra tồn kho" });
    expect(m.detail).toBe("Chúng tôi đang kiểm tra và giữ hàng cho bạn. Vui lòng chờ trong giây lát.");
    expect(m.countdown).toBeUndefined();
    expect(ids(fixture("checking-cod"))).toEqual(["back-to-orders", "continue-shopping"]);
    expect(JSON.stringify(m)).not.toMatch(/thành công/);
  });

  it("state 2: hourglass, amber, a mm:ss hold, the order is not confirmed yet; pay and cancel", () => {
    const m = vm("awaiting-mock");
    expect(m).toMatchObject({ icon: "hourglass", tone: "amber", headline: "Đơn hàng đang chờ thanh toán" });
    expect(m.countdown).toEqual({ expiresAt: fixture("awaiting-mock").expiresAt, remainingMs: 10 * MIN });
    expect(m.detail).toMatch(/chỉ được xác nhận sau khi thanh toán thành công/);
    expect(availableActions(fixture("awaiting-mock"), FIXTURE_NOW).map((a) => [a.id, a.label])).toEqual([
      ["pay", "Thanh toán ngay"],
      ["track", "Theo dõi đơn hàng"],
      ["cancel", "Hủy đơn hàng"],
      ["back-to-orders", "Quay lại danh sách đơn hàng"],
      ["continue-shopping", "Tiếp tục mua sắm"],
    ]);
  });

  it("state 3: warning, retry wording with the minutes still held, countdown, attempt time in the payment card", () => {
    const order = fixture("failed-mock");
    const m = orderStateViewModel(order, FIXTURE_NOW);
    expect(m).toMatchObject({ icon: "warning", tone: "red-soft", headline: "Thanh toán không thành công" });
    expect(m.detail).toBe("Đơn hàng vẫn được giữ trong 6 phút, bạn có thể thanh toán lại.");
    expect(m.countdown?.remainingMs).toBe(6 * MIN);
    expect(m.paymentNotes).toContain("Lần thanh toán gần nhất không thành công lúc 12/12/2026 10:02.");
    expect(availableActions(order, FIXTURE_NOW)[0]).toMatchObject({ id: "pay", label: "Thanh toán lại", href: `/thanh-toan/cong-thanh-toan/${order.code}` });
    expect(ids(order)).toContain("cancel");
    // the minutes shrink with the clock
    expect(orderStateViewModel(order, FIXTURE_NOW + 4 * MIN).detail).toBe("Đơn hàng vẫn được giữ trong 2 phút, bạn có thể thanh toán lại.");
  });

  it("state 4: clock-off, muted red, no countdown and no pay button, payment badge data stays EXPIRED; late payment is announced", () => {
    const plain = vm("expired-mock");
    expect(plain).toMatchObject({ icon: "clock-off", tone: "muted-red", headline: "Đơn hàng đã hết hạn", detail: "Thanh toán đã hết hạn. Hàng đã được nhả về kho." });
    expect(plain.countdown).toBeUndefined();
    expect(plain.latePaymentNotice).toBeUndefined();
    expect(ids(fixture("expired-mock"))).toEqual(["track", "back-to-orders", "continue-shopping"]);
    const late = vm("expired-late-mock");
    expect(late.latePaymentNotice).toMatch(/không được ghi nhận/);
    expect(late.latePaymentNotice).toMatch(/hoàn lại \(mô phỏng\)/);
    expect(late.state).toBe("expired");
  });

  it("state 5: box-x, red, a per-line reason (requested vs available), back to the cart, no payment", () => {
    const m = vm("rejected-cod");
    expect(m).toMatchObject({ icon: "box-x", tone: "red", headline: "Không thể đặt hàng do không đủ tồn kho" });
    expect(m.shortages).toEqual(fixture("rejected-cod").shortages);
    expect(m.shortages).toHaveLength(2);
    expect(availableActions(fixture("rejected-cod"), FIXTURE_NOW)[0]).toMatchObject({ id: "back-to-cart", label: "Quay lại giỏ hàng", href: "/gio-hang" });
    expect(ids(fixture("rejected-cod"))).not.toContain("pay");
  });

  it("state 6: check, lagoon; COD says pay on delivery, a paid Mock order says thanks; track and cancel; no delivery progress", () => {
    const cod = vm("confirmed-cod");
    expect(cod).toMatchObject({ icon: "check", tone: "lagoon", headline: "Đặt hàng thành công", detail: "Bạn sẽ thanh toán khi nhận hàng" });
    expect(cod.notes).toEqual(["Cửa hàng sẽ sớm bắt đầu xử lý đơn hàng."]);
    expect(cod.deliveryProgress).toBeUndefined();
    expect(vm("confirmed-mock").detail).toBe("Thanh toán thành công — cảm ơn bạn");
    expect(ids(fixture("confirmed-cod")).slice(0, 2)).toEqual(["track", "cancel"]);
  });

  it("state 7: package, lagoon, delivery progress with stage 2 current; only track", () => {
    const m = vm("processing-cod");
    expect(m).toMatchObject({ icon: "package", tone: "lagoon", headline: "Đơn hàng đang được xử lý" });
    expect(m.deliveryProgress?.map((s) => s.state)).toEqual(["done", "current", "upcoming", "upcoming"]);
    expect(ids(fixture("processing-cod"))).toEqual(["track", "back-to-orders", "continue-shopping"]);
  });

  it("state 8: truck, stage 3 current, shipping info only as staff entered it, COD payment stays pending with its note", () => {
    const withInfo = vm("shipped-cod");
    expect(withInfo).toMatchObject({ icon: "truck", headline: "Đơn hàng đang được giao" });
    expect(withInfo.deliveryProgress?.map((s) => s.state)).toEqual(["done", "done", "current", "upcoming"]);
    expect(withInfo.shipping).toEqual({ carrier: "Giao Hàng Nhanh", trackingCode: "GHN260612345", estimatedDelivery: "2026-12-14" });
    expect(withInfo.paymentNotes[0]).toMatch(/^Thanh toán khi nhận hàng — số tiền cần thanh toán: 1\.237\.000₫\.$/);
    expect(vm("shipped-mock").shipping).toEqual({});
  });

  it("state 9: check-double, lagoon-deep, every stage done, payment exactly as stored (COD pending stays pending)", () => {
    const m = vm("completed-cod");
    expect(m).toMatchObject({ icon: "check-double", tone: "lagoon-deep", headline: "Đơn hàng đã hoàn thành" });
    expect(m.deliveryProgress?.map((s) => s.state)).toEqual(["done", "done", "done", "done"]);
    expect(fixture("completed-cod").payment.status).toBe("PENDING");
    expect(m.paymentNotes).toEqual(["Cửa hàng chưa ghi nhận khoản thu tiền khi nhận hàng."]);
    expect(ids(fixture("completed-cod"))).toEqual(["track", "back-to-orders", "continue-shopping"]);
  });

  it("state 10: x-circle, neutral red, who / when / why; before processing a plain history and never a delivery progress", () => {
    const m = vm("cancelled-cod");
    expect(m).toMatchObject({ icon: "x-circle", tone: "neutral-red", headline: "Đơn hàng đã hủy", detail: "Bạn đã hủy đơn hàng lúc 12/12/2026 09:30." });
    expect(m.notes).toEqual(["Lý do: Đổi ý, không còn nhu cầu mua"]);
    expect(m.deliveryProgress).toBeUndefined();
    expect(m.history?.map((h) => h.label)).toEqual(["Đang kiểm tra tồn kho", "Đã xác nhận", "Đã hủy"]);
    expect(ids(fixture("cancelled-cod"))).toEqual(["track", "back-to-orders", "continue-shopping"]);
    expect(vm("cancelled-mock-refunded").paymentNotes).toContain("Đã hoàn 1.237.000₫ lúc 12/12/2026 09:30 (mô phỏng).");
  });

  it("state 10 after processing began: only the steps actually reached, none upcoming, and the staff as the actor", () => {
    const m = vm("cancelled-staff-processing");
    expect(m.detail).toBe("Cửa hàng đã hủy đơn hàng lúc 12/12/2026 09:45.");
    expect(m.deliveryProgress?.map((s) => [s.stage, s.state])).toEqual([[1, "done"], [2, "done"]]);
    expect(m.history).toBeUndefined();
  });
});

describe("Owner rules", () => {
  it("rule 3: delivery progress only for orders that really entered processing, across every combination", () => {
    for (const order of combinations()) {
      const m = orderStateViewModel(order, FIXTURE_NOW);
      const key = `${order.status}/${order.payment.method}/${order.payment.status}/${order.payment.attempts[0]?.result ?? "-"}/${order.expiresAt ?? "-"}`;
      const allowed = order.status === "PROCESSING" || order.status === "SHIPPED" || order.status === "COMPLETED";
      expect(m.deliveryProgress !== undefined, key).toBe(allowed);
      // a cancelled order never entered processing here, so it shows history, not progress
      if (order.status === "CANCELLED") expect(m.history, key).toBeDefined();
      expect(hasEnteredProcessing(order), key).toBe(allowed);
    }
  });

  it("rule 3: a cancelled order shows delivery steps only when its history reached PROCESSING", () => {
    const processed = fixture("cancelled-staff-processing");
    expect(hasEnteredProcessing(processed)).toBe(true);
    expect(deliverySteps(processed)).toHaveLength(2);
    expect(hasEnteredProcessing(fixture("cancelled-cod"))).toBe(false);
    expect(deliverySteps(fixture("cancelled-cod"))).toBeUndefined();
    expect(deliverySteps(fixture("confirmed-cod"))).toBeUndefined();
    expect(deliverySteps(fixture("expired-mock"))).toBeUndefined();
    expect(deliverySteps(fixture("rejected-cod"))).toBeUndefined();
  });

  it("rule 2: a paid CONFIRMED order shows no delivery progress or shipping wording; payment never decides delivery", () => {
    const paid = vm("confirmed-mock");
    expect(fixture("confirmed-mock").payment.status).toBe("SUCCEEDED");
    expect(paid.deliveryProgress).toBeUndefined();
    expect(paid.shipping).toBeUndefined();
    expect(JSON.stringify(paid)).not.toMatch(/đang giao|giao hàng thành công|vận chuyển/i);
    // flipping only the payment status never changes the state or the delivery decision
    for (const status of PAYMENTS) {
      for (const base of ["confirmed-cod", "processing-cod", "shipped-cod", "completed-cod"]) {
        const order = { ...fixture(base), payment: { ...fixture(base).payment, status } };
        const before = orderStateViewModel(fixture(base), FIXTURE_NOW);
        const after = orderStateViewModel(order, FIXTURE_NOW);
        expect(after.state, `${base}/${status}`).toBe(before.state);
        expect(after.deliveryProgress, `${base}/${status}`).toEqual(before.deliveryProgress);
      }
    }
  });

  it("rule 2: COMPLETED with COD says nothing about the payment being done", () => {
    const m = vm("completed-cod");
    expect(JSON.stringify(m)).not.toMatch(/thanh toán thành công|đã thu tiền/i);
  });

  it("rule 4: no review, return, complaint or reorder wording anywhere in any state, action or note", () => {
    for (const order of combinations()) {
      const m = orderStateViewModel(order, FIXTURE_NOW);
      const text = JSON.stringify({ ...m, actions: m.actions.map((a) => a.label) });
      expect(text).not.toMatch(FORBIDDEN_FEATURES);
    }
    for (const f of ORDER_FIXTURES) expect(JSON.stringify(orderStateViewModel(f.order, FIXTURE_NOW))).not.toMatch(FORBIDDEN_FEATURES);
  });

  it("every combination maps to exactly one of the ten states, and only the allowed actions ever appear", () => {
    const allowed = new Set(["pay", "cancel", "track", "back-to-cart", "back-to-orders", "continue-shopping"]);
    for (const order of combinations()) {
      const m = orderStateViewModel(order, FIXTURE_NOW);
      expect(Object.keys(ORDER_STATE_NUMBER)).toContain(m.state);
      for (const a of m.actions) expect(allowed.has(a.id), a.id).toBe(true);
      expect(new Set(m.actions.map((a) => a.id)).size).toBe(m.actions.length);
    }
  });
});

describe("availableActions: hidden, never disabled", () => {
  const pending = fixture("awaiting-mock");
  it("pay needs a pending Mock Payment order with a live hold; once the hold lapses pay and cancel disappear (track stays)", () => {
    expect(ids(pending)).toContain("pay");
    const lapsed = Date.parse(pending.expiresAt!) + 1;
    expect(ids(pending, lapsed)).toEqual(["track", "back-to-orders", "continue-shopping"]);
    expect(ids({ ...pending, payment: { ...pending.payment, method: "COD" } })).not.toContain("pay");
  });
  it("the label is 'Thanh toán ngay' before the first attempt and 'Thanh toán lại' after one", () => {
    expect(availableActions(pending, FIXTURE_NOW).find((a) => a.id === "pay")?.label).toBe("Thanh toán ngay");
    expect(availableActions(fixture("failed-mock"), FIXTURE_NOW).find((a) => a.id === "pay")?.label).toBe("Thanh toán lại");
  });
  it("cancel exists only while the customer may cancel (a live hold, or CONFIRMED)", () => {
    for (const status of STATUSES) {
      const order = { ...pending, status, expiresAt: status === "PENDING_PAYMENT" ? pending.expiresAt : undefined };
      expect(ids(order).includes("cancel"), status).toBe(status === "PENDING_PAYMENT" || status === "CONFIRMED");
    }
  });
  it("track follows the shared canTrackOrder: every status except PENDING_INVENTORY and REJECTED_OUT_OF_STOCK", () => {
    for (const status of STATUSES) {
      const order = { ...pending, status, expiresAt: undefined };
      expect(ids(order).includes("track"), status).toBe(canTrackOrder(order));
      expect(ids(order).includes("track"), status).toBe(!["PENDING_INVENTORY", "REJECTED_OUT_OF_STOCK"].includes(status));
    }
  });
});
