import { describe, expect, it } from "vitest";
import { ORDER_STATUSES } from "@/lib/api/orderList";
import { RAW_CODES } from "./orderTestKit";
import {
  ORDER_PAGE_SIZE,
  ORDER_TABS,
  PAYMENT_PARAM,
  STATUS_PARAM,
  activeFilterChips,
  activePreset,
  buildOrderListHref,
  dateRangeLabel,
  describeSearch,
  parseOrderListParams,
  parseOrderListSearch,
  presetRange,
  sheetFilterCount,
  tabLabel,
  toListQuery,
} from "./orderListUrl";

const NOW = Date.UTC(2026, 11, 12, 3, 0, 0);
const parse = (qs: string) => parseOrderListSearch(qs);

describe("order list URL", () => {
  it("defaults when empty and builds the bare path", () => {
    const s = parse("");
    expect(s).toMatchObject({ tab: "all", page: 1, dateRangeInvalid: false });
    expect(buildOrderListHref(s)).toBe("/don-hang");
  });

  it("round-trips every parameter", () => {
    const qs = "ma=SS2026&tab=cho-thanh-toan&tt_tt=thanh-cong&tu=2026-12-01&den=2026-12-10&trang=3";
    const s = parse(qs);
    expect(s).toMatchObject({ q: "SS2026", tab: "PENDING_PAYMENT", payment: "SUCCEEDED", from: "2026-12-01", to: "2026-12-10", page: 3 });
    expect(buildOrderListHref(s, { page: 3 })).toBe(`/don-hang?${qs}`);
    const all = parse("tt_don=het-han&tt_tt=hoan-mot-phan");
    expect(buildOrderListHref(all)).toBe("/don-hang?tt_don=het-han&tt_tt=hoan-mot-phan");
    expect(all.status).toBe("EXPIRED");
  });

  it("the tab fixes the status: tt_don is ignored on a tab and dropped when moving to one", () => {
    expect(parse("tab=da-huy&tt_don=het-han").status).toBeUndefined();
    const s = parse("tt_don=het-han");
    expect(buildOrderListHref(s, { tab: "CANCELLED" })).toBe("/don-hang?tab=da-huy");
  });

  it("the three statuses with no tab are not tabs, but exist as filters", () => {
    for (const status of ["PENDING_INVENTORY", "EXPIRED", "REJECTED_OUT_OF_STOCK"] as const) {
      expect(ORDER_TABS).not.toContain(status);
      expect(parse(`tab=${STATUS_PARAM[status]}`).tab).toBe("all");
      expect(parse(`tt_don=${STATUS_PARAM[status]}`).status).toBe(status);
    }
  });

  it("tabs map 1:1 to the six statuses plus all, and are labelled from the shared labels", () => {
    expect(ORDER_TABS).toHaveLength(7);
    expect(ORDER_TABS.map(tabLabel)).toEqual(["Tất cả", "Chờ thanh toán", "Đã xác nhận", "Đang xử lý", "Đang giao hàng", "Đã hoàn thành", "Đã hủy"]);
    for (const tab of ORDER_TABS.slice(1)) expect(toListQuery(parse(`tab=${STATUS_PARAM[tab as keyof typeof STATUS_PARAM]}`)).statuses).toEqual([tab]);
    expect(toListQuery(parse("")).statuses).toBeUndefined();
  });

  it("ignores unknown values and malformed dates; clamps the page", () => {
    const s = parse("tab=xyz&tt_tt=abc&tu=2026-13-45&den=nope&trang=-4");
    expect(s).toMatchObject({ tab: "all", payment: undefined, from: undefined, to: undefined, page: 1 });
    expect(parse("trang=9999").page).toBe(50);
  });

  it("an inverted range is ignored and flagged; a same-day range is valid", () => {
    expect(parse("tu=2026-12-10&den=2026-12-01")).toMatchObject({ from: undefined, to: undefined, dateRangeInvalid: true });
    expect(parse("tu=2026-12-05&den=2026-12-05")).toMatchObject({ from: "2026-12-05", to: "2026-12-05", dateRangeInvalid: false });
  });

  it("any change resets paging unless it sets the page", () => {
    const s = parse("trang=3&ma=A");
    expect(buildOrderListHref(s, { payment: "REFUNDED" })).toBe("/don-hang?ma=A&tt_tt=da-hoan-tien");
    expect(buildOrderListHref(s, { page: 4 })).toBe("/don-hang?ma=A&trang=4");
  });

  it("paging shows the first N x 10 orders", () => {
    expect(toListQuery(parse("trang=2"))).toMatchObject({ offset: 0, limit: 2 * ORDER_PAGE_SIZE });
  });

  it("builds the adapter query from every filter", () => {
    expect(toListQuery(parse("ma=ss1&tt_don=da-huy&tt_tt=da-hoan-tien&tu=2026-12-01&den=2026-12-09"))).toEqual({
      q: "ss1",
      statuses: ["CANCELLED"],
      paymentStatuses: ["REFUNDED"],
      from: "2026-12-01",
      to: "2026-12-09",
      offset: 0,
      limit: 10,
    });
  });

  it("chips describe active filters in Vietnamese, can each be removed, and the tab is not a chip", () => {
    const s = parse("ma=SS1&tt_don=het-han&tt_tt=het-han&tu=2026-12-01&den=2026-12-09&tab=");
    const chips = activeFilterChips(s);
    expect(chips.map((c) => c.label)).toEqual(["Mã đơn: SS1", "Đơn hàng: Đã hết hạn", "Thanh toán: Thanh toán hết hạn", "Ngày đặt: 01/12/2026 đến 09/12/2026"]);
    expect(buildOrderListHref(s, chips[3].patch)).not.toMatch(/tu=|den=/);
    expect(sheetFilterCount(s)).toBe(3);
    expect(activeFilterChips(parse("tab=da-huy"))).toEqual([]);
    expect(describeSearch(parse("tab=da-huy&ma=X"))).toEqual(['mục "Đã hủy"', "Mã đơn: X"]);
    expect(dateRangeLabel("2026-12-05", "2026-12-05")).toBe("Ngày 05/12/2026");
    expect(dateRangeLabel("2026-12-05", undefined)).toBe("Từ 05/12/2026");
    expect(dateRangeLabel(undefined, "2026-12-05")).toBe("Đến 05/12/2026");
  });

  it("presets end today (store time) and are recognised again", () => {
    expect(presetRange(7, NOW)).toEqual({ from: "2026-12-06", to: "2026-12-12" });
    expect(presetRange(30, NOW).from).toBe("2026-11-13");
    const r = presetRange(90, NOW);
    expect(activePreset(r.from, r.to, NOW)).toBe(90);
    expect(activePreset("2026-12-01", "2026-12-12", NOW)).toBeUndefined();
  });

  it("no raw technical code ever appears in a URL token or a chip label", () => {
    for (const s of ORDER_STATUSES) expect(STATUS_PARAM[s]).not.toMatch(/[A-Z_]/);
    for (const p of Object.values(PAYMENT_PARAM)) expect(p).not.toMatch(/[A-Z_]/);
    const labels = activeFilterChips(parseOrderListParams({ tt_don: "het-han", tt_tt: "hoan-mot-phan" })).map((c) => c.label).join(" ");
    expect(labels).not.toMatch(RAW_CODES);
  });
});
