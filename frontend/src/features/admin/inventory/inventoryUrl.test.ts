import { describe, expect, it } from "vitest";
import { DEFAULT_STATE, buildInventoryHref, hasActiveFilters, parseInventorySearch, toInventoryQuery } from "./inventoryUrl";

const parse = (qs: string) => parseInventorySearch(new URLSearchParams(qs));

describe("inventory URL state", () => {
  it("reads the dashboard link and every filter, and falls back to defaults for junk", () => {
    expect(parse("tinh-trang=sap-het")).toEqual({ ...DEFAULT_STATE, status: "LOW_STOCK" });
    expect(parse("tinh-trang=het-hang").status).toBe("OUT_OF_STOCK");
    expect(parse("q=%20loa&danh-muc=laptop&nhom=laptop-gaming&sap-xep=ten&trang=3&tab=giu-cho")).toEqual({ tab: "holds", q: "loa", categoryId: "laptop", subcategoryId: "laptop-gaming", sort: "name", page: 3 });
    expect(parse("tinh-trang=xx&sap-xep=yy&trang=-2&nhom=a")).toEqual(DEFAULT_STATE);
  });

  it("builds addresses with defaults left out, and starts again from page 1 when a filter changes", () => {
    const state = parse("q=loa&tinh-trang=sap-het&trang=2");
    expect(buildInventoryHref(state)).toBe("/admin/ton-kho?q=loa&tinh-trang=sap-het&trang=2");
    expect(buildInventoryHref(state, { status: "OUT_OF_STOCK" })).toBe("/admin/ton-kho?q=loa&tinh-trang=het-hang");
    expect(buildInventoryHref(state, { status: undefined, q: "" })).toBe("/admin/ton-kho");
    expect(buildInventoryHref(state, { tab: "holds" })).toBe("/admin/ton-kho?tab=giu-cho");
    expect(hasActiveFilters(parse("tinh-trang=sap-het"))).toBe(true);
    expect(hasActiveFilters(DEFAULT_STATE)).toBe(false);
  });

  it("turns a state into an adapter query that asks for the first N pages", () => {
    expect(toInventoryQuery(parse("tinh-trang=het-hang&trang=2"))).toEqual({ status: "OUT_OF_STOCK", sort: "available-asc", offset: 0, limit: 40 });
  });
});
