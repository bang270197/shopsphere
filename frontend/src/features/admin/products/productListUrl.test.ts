import { describe, expect, it } from "vitest";
import { buildProductListHref, hasActiveFilters, parseProductListSearch, toAdminQuery, DEFAULT_STATE } from "./productListUrl";

const parse = (query: string) => parseProductListSearch(new URLSearchParams(query));

describe("product list URL", () => {
  it("reads every parameter and falls back to defaults for unknown values", () => {
    expect(parse("")).toEqual(DEFAULT_STATE);
    expect(parse("q=%20tai%20nghe&danh-muc=laptop&nhom=laptop-gaming&hien-thi=an&ton-kho=sap-het&sap-xep=gia-giam&trang=3")).toEqual({
      q: "tai nghe", categoryId: "laptop", subcategoryId: "laptop-gaming", visibility: "hidden", stock: "LOW_STOCK", sort: "price-desc", page: 3,
    });
    expect(parse("hien-thi=xx&ton-kho=yy&sap-xep=zz&trang=-4")).toEqual(DEFAULT_STATE);
    expect(parse("trang=abc").page).toBe(1);
    expect(parse("trang=9999").page).toBe(50);
  });

  it("ignores a subcategory without a category", () => {
    expect(parse("nhom=laptop-gaming").subcategoryId).toBeUndefined();
  });

  it("builds a short address without defaults, and round-trips", () => {
    expect(buildProductListHref(DEFAULT_STATE)).toBe("/admin/san-pham");
    const state = parse("q=aurora&danh-muc=laptop&hien-thi=an&ton-kho=het-hang&sap-xep=ten&trang=2");
    expect(buildProductListHref(state)).toBe("/admin/san-pham?q=aurora&danh-muc=laptop&hien-thi=an&ton-kho=het-hang&sap-xep=ten&trang=2");
    expect(parse(buildProductListHref(state).split("?")[1])).toEqual(state);
  });

  it("goes back to page 1 when a filter or the sort changes, and drops a subcategory with its category", () => {
    const state = parse("danh-muc=laptop&nhom=laptop-gaming&trang=3");
    expect(buildProductListHref(state, { stock: "OUT_OF_STOCK" })).toBe("/admin/san-pham?danh-muc=laptop&nhom=laptop-gaming&ton-kho=het-hang");
    expect(buildProductListHref(state, { categoryId: "gia-dung" })).toBe("/admin/san-pham?danh-muc=gia-dung");
    expect(buildProductListHref(state, { categoryId: undefined })).toBe("/admin/san-pham");
    expect(buildProductListHref(state, { page: 4 })).toContain("trang=4");
  });

  it("turns a state into the adapter query: page N asks for the first N pages", () => {
    expect(toAdminQuery(parse("q=a&danh-muc=c&trang=2"))).toEqual({ q: "a", categoryId: "c", sort: "newest", offset: 0, limit: 40 });
    expect(hasActiveFilters(DEFAULT_STATE)).toBe(false);
    expect(hasActiveFilters(parse("ton-kho=het-hang"))).toBe(true);
    expect(hasActiveFilters(parse("sap-xep=ten"))).toBe(false);
  });
});
