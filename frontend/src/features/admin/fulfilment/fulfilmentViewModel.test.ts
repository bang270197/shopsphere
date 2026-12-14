import { describe, expect, it } from "vitest";
import { fulfilmentBoard, sinceOf } from "@/lib/api/fulfilmentBoard";
import type { AdminOrder } from "@/lib/models/admin";
import type { Order, OrderStatus } from "@/lib/models/order";
import { TAB_PARAM, fulfilmentHref, parseFulfilmentTab, tabForStatus } from "./fulfilmentUrl";
import { shippingSummary, urgencyOf, waitingText } from "./fulfilmentViewModel";

const NOW = Date.UTC(2026, 11, 12, 3, 0, 0);
const ago = (ms: number) => new Date(NOW - ms).toISOString();
const MIN = 60_000;
const HOUR = 60 * MIN;
const DAY = 24 * HOUR;

describe("waitingText", () => {
  it.each([
    [10_000, "Vừa xong"],
    [MIN, "1 phút"],
    [59 * MIN, "59 phút"],
    [HOUR, "1 giờ"],
    [2 * HOUR + 15 * MIN, "2 giờ 15 phút"],
    [23 * HOUR + 59 * MIN, "23 giờ 59 phút"],
    [DAY, "1 ngày"],
    [3 * DAY + 4 * HOUR + 30 * MIN, "3 ngày 4 giờ"],
    [-5 * MIN, "Vừa xong"],
  ])("%d ms reads %s", (ms, text) => {
    expect(waitingText(ago(ms), NOW)).toBe(text);
  });
});

describe("urgencyOf", () => {
  it("is normal under a day, late from a day, overdue from two, and never for the finished list", () => {
    expect(urgencyOf("prepare", ago(23 * HOUR), NOW)).toBe("normal");
    expect(urgencyOf("prepare", ago(DAY), NOW)).toBe("late");
    expect(urgencyOf("shipping", ago(2 * DAY), NOW)).toBe("overdue");
    expect(urgencyOf("recent", ago(5 * DAY), NOW)).toBe("normal");
  });
});

describe("shippingSummary", () => {
  it("returns only what staff typed, dates written dd/mm/yyyy, and nothing for nothing", () => {
    expect(shippingSummary({ shipping: { method: "Giao hàng tiêu chuẩn" } })).toEqual([]);
    expect(shippingSummary({})).toEqual([]);
    expect(shippingSummary({ shipping: { method: "x", carrier: "A", trackingCode: "B", estimatedDelivery: "2026-12-20", note: "nội bộ" } })).toEqual([
      { label: "Đơn vị vận chuyển", value: "A" },
      { label: "Mã vận đơn", value: "B" },
      { label: "Dự kiến giao", value: "20/12/2026" },
    ]);
  });
});

describe("fulfilmentUrl", () => {
  it("round-trips the tabs and falls back to the first on anything unknown", () => {
    for (const [tab, param] of Object.entries(TAB_PARAM)) {
      expect(parseFulfilmentTab(new URLSearchParams(`tab=${param}`))).toBe(tab);
      expect(parseFulfilmentTab(new URLSearchParams(fulfilmentHref(tab as keyof typeof TAB_PARAM).split("?")[1] ?? ""))).toBe(tab);
    }
    expect(parseFulfilmentTab(new URLSearchParams("tab=CONFIRMED"))).toBe("prepare");
    expect(parseFulfilmentTab(new URLSearchParams())).toBe("prepare");
    expect(fulfilmentHref("prepare")).toBe("/admin/xu-ly-giao-hang");
    expect(fulfilmentHref("shipping")).toBe("/admin/xu-ly-giao-hang?tab=dang-giao");
  });

  it("maps statuses to the tab they are worked in", () => {
    expect(tabForStatus("CONFIRMED")).toBe("prepare");
    expect(tabForStatus("PROCESSING")).toBe("processing");
    expect(tabForStatus("SHIPPED")).toBe("shipping");
    expect(tabForStatus("COMPLETED")).toBe("recent");
    expect(tabForStatus("PENDING_PAYMENT")).toBeUndefined();
  });
});

function row(code: string, status: OrderStatus, enteredAgo: number, extra: Partial<Order> = {}): AdminOrder {
  const order = {
    code,
    status,
    placedAt: ago(10 * DAY),
    statusHistory: [{ status: "PENDING_INVENTORY", at: ago(10 * DAY) }, { status: "CONFIRMED", at: ago(9 * DAY) }, { status, at: ago(enteredAgo) }],
    payment: { method: "COD", status: "PENDING", amount: 1, attempts: [] },
    ...extra,
  } as unknown as Order;
  return { order, customer: { name: "Khách", phone: "0900000000" } };
}

describe("fulfilmentBoard / sinceOf", () => {
  it("sinceOf is when the order entered its current status, falling back to placement", () => {
    expect(sinceOf({ status: "PROCESSING", placedAt: "p", statusHistory: [{ status: "CONFIRMED", at: "a" }, { status: "PROCESSING", at: "b" }] })).toBe("b");
    expect(sinceOf({ status: "PROCESSING", placedAt: "p", statusHistory: [] })).toBe("p");
  });

  it("sorts each working list oldest first and the finished list newest first; unconfirmed orders are on no list", () => {
    const rows = [
      row("B", "CONFIRMED", 1 * HOUR),
      row("A", "CONFIRMED", 5 * HOUR),
      row("C", "CONFIRMED", 3 * HOUR),
      row("P", "PENDING_PAYMENT", 9 * HOUR, { payment: { method: "MOCK_PAYMENT", status: "PENDING", amount: 1, attempts: [] } }),
      row("X", "CANCELLED", 1 * HOUR),
      row("D1", "COMPLETED", 2 * DAY),
      row("D2", "COMPLETED", 1 * DAY),
      row("D0", "COMPLETED", 8 * DAY),
    ];
    const board = fulfilmentBoard(rows, NOW);
    expect(board.lists.prepare.map((i) => i.order.code)).toEqual(["A", "C", "B"]);
    expect(board.lists.recent.map((i) => i.order.code)).toEqual(["D2", "D1"]);
    expect(board.counts).toEqual({ prepare: 3, processing: 0, shipping: 0, recent: 2 });
    expect(Object.values(board.lists).flat().some((i) => ["P", "X", "D0"].includes(i.order.code))).toBe(false);
    expect(board.asOf).toBe(NOW);
  });
});
