import { describe, expect, it } from "vitest";
import { ADMIN_ORDERS_PATH, ADMIN_ORDER_PAGE_SIZE, adminOrderHref, buildAdminOrderHref, hasActiveFilters, listHrefFromParam, parseAdminOrderSearch, toAdminOrderQuery } from "./adminOrderUrl";

const parse = (qs: string) => parseAdminOrderSearch(new URLSearchParams(qs));

describe("admin order list URL state", () => {
  it("defaults when the query is empty", () => {
    expect(parse("")).toEqual({ q: "", page: 1, dateRangeInvalid: false });
    expect(hasActiveFilters(parse(""))).toBe(false);
  });

  it("round-trips every filter", () => {
    const href = "/admin/don-hang?q=Minh+Anh&trang-thai=dang-xu-ly&thanh-toan=thanh-cong&hinh-thuc=truc-tuyen&tu=2026-12-01&den=2026-12-12&trang=2";
    const state = parse(href.split("?")[1]);
    expect(state).toMatchObject({ q: "Minh Anh", status: "PROCESSING", payment: "SUCCEEDED", method: "MOCK_PAYMENT", from: "2026-12-01", to: "2026-12-12", page: 2 });
    expect(buildAdminOrderHref(state)).toBe(href);
    expect(hasActiveFilters(state)).toBe(true);
  });

  it("ignores unknown values and clamps the page", () => {
    expect(parse("trang-thai=xxx&thanh-toan=yyy&hinh-thuc=zzz&tu=12/12/2026&trang=-3")).toEqual({ q: "", page: 1, dateRangeInvalid: false });
    expect(parse("trang=9999").page).toBe(50);
  });

  it("drops an inverted date range and says so", () => {
    expect(parse("tu=2026-12-12&den=2026-12-01")).toEqual({ q: "", page: 1, dateRangeInvalid: true });
  });

  it("any change but the page goes back to page 1; the page itself keeps the filters", () => {
    const state = parse("trang-thai=da-huy&trang=3");
    expect(buildAdminOrderHref(state, { q: "x" })).toBe("/admin/don-hang?q=x&trang-thai=da-huy");
    expect(buildAdminOrderHref(state, { page: 4 })).toBe("/admin/don-hang?trang-thai=da-huy&trang=4");
    expect(buildAdminOrderHref(state, { status: undefined })).toBe(ADMIN_ORDERS_PATH);
  });

  it("builds the adapter query: the first N pages are requested", () => {
    expect(toAdminOrderQuery(parse("q=a&trang-thai=da-xac-nhan&thanh-toan=cho-thanh-toan&hinh-thuc=cod&tu=2026-12-01&trang=2"))).toEqual({
      q: "a",
      status: "CONFIRMED",
      paymentStatus: "PENDING",
      paymentMethod: "COD",
      from: "2026-12-01",
      offset: 0,
      limit: 2 * ADMIN_ORDER_PAGE_SIZE,
    });
  });

  it("the detail link carries the list filters in `from`, and only list filters come back", () => {
    const href = adminOrderHref("SS202612120001", "trang-thai=da-huy&q=a");
    expect(href).toBe("/admin/don-hang/SS202612120001?from=trang-thai%3Dda-huy%26q%3Da");
    expect(listHrefFromParam("trang-thai=da-huy&q=a")).toBe("/admin/don-hang?q=a&trang-thai=da-huy");
    expect(listHrefFromParam("//evil.com&q=a")).toBe("/admin/don-hang?q=a");
    expect(listHrefFromParam(null)).toBe(ADMIN_ORDERS_PATH);
    expect(adminOrderHref("SS1")).toBe("/admin/don-hang/SS1");
  });
});
