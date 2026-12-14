import { describe, expect, it } from "vitest";
import { FIXTURE_NOW, ORDER_FIXTURES } from "@/lib/mock/order-fixtures";
import type { Order } from "@/lib/models/order";
import { orderListSearchParams, listSearchOf, trackingHref } from "./orderListUrl";
import { trackingViewModel } from "./trackingViewModel";

const order = (id: string): Order => ORDER_FIXTURES.find((f) => f.id === id)!.order;
const vm = (id: string, now = FIXTURE_NOW) => trackingViewModel(order(id), now);
const states = (id: string) => vm(id).steps?.map((s) => s.state);

describe("trackingViewModel: delivery progress only when it is real", () => {
  it.each(["awaiting-mock", "failed-mock", "expired-mock", "confirmed-cod", "confirmed-mock", "cancelled-cod", "cancelled-mock-refunded"])("%s: no steps at all, a plain history instead", (id) => {
    const m = vm(id);
    expect(m.steps).toBeUndefined();
    expect(m.terminal).toBeUndefined();
    expect(m.history?.length).toBeGreaterThan(0);
  });

  it("the history is the order's own status history, labelled and timed, ending in the terminal entry", () => {
    const m = vm("cancelled-cod");
    expect(m.history).toEqual([
      { label: "Đang kiểm tra tồn kho", at: order("cancelled-cod").statusHistory[0].at },
      { label: "Đã xác nhận", at: order("cancelled-cod").statusHistory[1].at },
      { label: "Đã hủy", at: order("cancelled-cod").statusHistory[2].at },
    ]);
    expect(vm("expired-mock").history?.at(-1)?.label).toBe("Đã hết hạn");
  });

  it("every stage is drawn for processing, shipped and completed orders", () => {
    expect(states("processing-cod")).toEqual(["done", "current", "upcoming", "upcoming"]);
    expect(states("shipped-cod")).toEqual(["done", "done", "current", "upcoming"]);
    expect(states("shipped-mock")).toEqual(["done", "done", "current", "upcoming"]);
    expect(states("completed-cod")).toEqual(["done", "done", "done", "done"]);
    expect(vm("processing-cod").history).toBeUndefined();
  });

  it("stages carry the Owner's names and short descriptions", () => {
    const steps = vm("completed-mock").steps!;
    expect(steps.map((s) => s.label)).toEqual(["Đơn hàng đã được xác nhận", "Đang chuẩn bị hàng", "Đang giao hàng", "Giao hàng thành công"]);
    expect(steps.map((s) => s.description)).toEqual([
      "Cửa hàng đã tiếp nhận và xác nhận đơn hàng của bạn.",
      "Cửa hàng đang kiểm tra, đóng gói sản phẩm.",
      "Đơn hàng đã được bàn giao cho đơn vị vận chuyển.",
      "Bạn đã nhận được hàng. Cảm ơn bạn đã mua sắm!",
    ]);
    expect(vm("shipped-cod").steps!.map((s) => s.stateLabel)).toEqual(["Đã hoàn thành", "Đã hoàn thành", "Đang diễn ra", "Chưa diễn ra"]);
  });

  it("times come from the status history only; a stage not reached has no time", () => {
    const o = order("shipped-cod");
    const at = (status: string) => o.statusHistory.find((h) => h.status === status)?.at;
    const steps = vm("shipped-cod").steps!;
    expect(steps.map((s) => s.at)).toEqual([at("CONFIRMED"), at("PROCESSING"), at("SHIPPED"), undefined]);
    expect(vm("processing-mock").steps!.map((s) => s.at)).toEqual([order("processing-mock").statusHistory[2].at, order("processing-mock").statusHistory[3].at, undefined, undefined]);
  });

  it("payment never drives delivery: a COD order shipped or completed with payment pending still shows its delivery steps", () => {
    expect(order("shipped-cod").payment.status).toBe("PENDING");
    expect(order("completed-cod").payment.status).toBe("PENDING");
    expect(states("completed-cod")).toEqual(["done", "done", "done", "done"]);
    // and a paid order that has not entered processing shows none
    expect(order("confirmed-mock").payment.status).toBe("SUCCEEDED");
    expect(vm("confirmed-mock").steps).toBeUndefined();
  });
});

describe("trackingViewModel: cancelled and expired orders", () => {
  it("cancelled during processing: only the steps reached, then one terminal node; no upcoming step", () => {
    const m = vm("cancelled-staff-processing");
    expect(m.steps!.map((s) => s.stage)).toEqual([1, 2]);
    expect(m.steps!.every((s) => s.state === "done")).toBe(true);
    expect(m.steps!.some((s) => s.state === "upcoming" || s.state === "current")).toBe(false);
    expect(m.terminal).toMatchObject({ kind: "cancelled", label: "Đã hủy", who: "Cửa hàng đã hủy đơn hàng", reason: "Sản phẩm bị lỗi khi kiểm tra", at: order("cancelled-staff-processing").cancelledAt });
    expect(m.history).toBeUndefined();
  });

  it("names who cancelled", () => {
    const o = { ...order("cancelled-staff-processing"), cancelledBy: "customer" as const, cancelReason: undefined };
    expect(trackingViewModel(o, FIXTURE_NOW).terminal).toMatchObject({ who: "Bạn đã hủy đơn hàng" });
    expect(trackingViewModel(o, FIXTURE_NOW).terminal?.reason).toBeUndefined();
  });

  it("an expired order explains itself and offers no way to pay again", () => {
    const m = vm("expired-mock");
    expect(m.banner.notes).toEqual(["Lý do: Hết thời gian giữ hàng mà chưa thanh toán.", "Đơn hàng không còn hiệu lực nên không thể thanh toán lại."]);
    expect(m.banner.actions).toEqual([]);
    expect(m.banner.countdown).toBeUndefined();
  });
});

describe("trackingViewModel: pending Mock Payment", () => {
  it("shows the remaining hold and offers 'Thanh toán ngay' while it is valid", () => {
    const m = vm("awaiting-mock");
    expect(m.banner.countdown?.remainingMs).toBe(10 * 60_000);
    expect(m.banner.actions.map((a) => a.label)).toEqual(["Thanh toán ngay"]);
  });

  it("failed with the hold still valid: 'Thanh toán lại'", () => {
    const m = vm("failed-mock");
    expect(m.banner.state).toBe("payment-failed");
    expect(m.banner.actions.map((a) => a.label)).toEqual(["Thanh toán lại"]);
  });

  it("after the hold ends the pay action is gone even before the order is re-read", () => {
    expect(vm("awaiting-mock", FIXTURE_NOW + 11 * 60_000).banner.actions).toEqual([]);
    expect(vm("failed-mock", FIXTURE_NOW + 7 * 60_000).banner.actions).toEqual([]);
  });

  it("offers nothing but paying (no track, cancel or shopping link)", () => {
    for (const f of ORDER_FIXTURES) expect(trackingViewModel(f.order, FIXTURE_NOW).banner.actions.every((a) => a.id === "pay")).toBe(true);
  });
});

describe("trackingViewModel: order status and payment status stay separate", () => {
  it("COD confirmed and shipped with payment still pending", () => {
    for (const id of ["confirmed-cod", "shipped-cod"]) {
      const m = vm(id);
      expect(m.banner.paymentNotes).toContain("Thanh toán khi nhận hàng — số tiền cần thanh toán: 1.237.000₫.");
      expect(order(id).payment.status).toBe("PENDING");
    }
  });

  it("COD completed but not yet collected, and collected only when recorded", () => {
    expect(vm("completed-cod").banner.paymentNotes).toContain("Cửa hàng chưa ghi nhận khoản thu tiền khi nhận hàng.");
    const collected: Order = { ...order("completed-cod"), payment: { ...order("completed-cod").payment, status: "SUCCEEDED", paidAt: "2026-12-12T02:00:00.000Z" } };
    expect(trackingViewModel(collected, FIXTURE_NOW).banner.paymentNotes[0]).toMatch(/^Đã thu tiền khi nhận hàng lúc /);
  });

  it("refunds appear in the payment notes of a refunded cancelled order", () => {
    expect(vm("cancelled-mock-refunded").banner.paymentNotes.some((n) => /Đã hoàn 1\.237\.000₫/.test(n))).toBe(true);
  });
});

describe("trackingViewModel: shipping information is never invented", () => {
  it("no shipping card before the order is processing", () => {
    for (const id of ["awaiting-mock", "confirmed-cod", "cancelled-cod", "expired-mock", "processing-cod", "cancelled-staff-processing"]) expect(vm(id).shipping, id).toBeUndefined();
  });

  it("shipped with staff-entered data: exactly those fields, the tracking code copyable", () => {
    expect(vm("shipped-cod").shipping?.rows).toEqual([
      { label: "Đơn vị vận chuyển", value: "Giao Hàng Nhanh" },
      { label: "Mã vận đơn", value: "GHN260612345", copyable: true },
      { label: "Dự kiến giao", value: "14/12/2026" },
    ]);
  });

  it("shipped with nothing entered: the card exists but has no rows", () => {
    expect(vm("shipped-mock").shipping).toEqual({ rows: [] });
    expect(vm("completed-cod").shipping?.rows).toHaveLength(3);
  });

  it("only the entered fields are listed", () => {
    const o: Order = { ...order("shipped-mock"), shipping: { method: "Giao hàng tiêu chuẩn", carrier: "Viettel Post" } };
    expect(trackingViewModel(o, FIXTURE_NOW).shipping?.rows).toEqual([{ label: "Đơn vị vận chuyển", value: "Viettel Post" }]);
  });

  it("processing shows the card only if data exists", () => {
    const o: Order = { ...order("processing-cod"), shipping: { method: "Giao hàng tiêu chuẩn", trackingCode: "ABC1" } };
    expect(trackingViewModel(o, FIXTURE_NOW).shipping?.rows.map((r) => r.value)).toEqual(["ABC1"]);
  });
});

describe("trackingViewModel: announcement and links", () => {
  it("names the current stage, so a change can be announced", () => {
    expect(vm("processing-cod").announcement).toBe("Đơn hàng đã chuyển sang bước: Đang chuẩn bị hàng.");
    expect(vm("shipped-cod").announcement).toBe("Đơn hàng đã chuyển sang bước: Đang giao hàng.");
    expect(vm("confirmed-cod").announcement).not.toBe(vm("shipped-cod").announcement);
  });

  it("the tracking link carries the list filters like the detail link does", () => {
    const search = orderListSearchParams({ tab: "SHIPPED", page: 2, dateRangeInvalid: false }).toString();
    expect(trackingHref("SS1", search)).toBe(`/don-hang/SS1/theo-doi?from=${encodeURIComponent(search)}`);
    expect(trackingHref("SS1")).toBe("/don-hang/SS1/theo-doi");
    expect(listSearchOf("/don-hang?tab=dang-giao-hang&trang=2")).toBe("tab=dang-giao-hang&trang=2");
    expect(listSearchOf("/don-hang")).toBeUndefined();
  });
});
