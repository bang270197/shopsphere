import { describe, expect, it } from "vitest";
import { buildListingHref, parseListingParams, toProductQuery, PAGE_SIZE } from "./listing-url";

describe("parseListingParams", () => {
  it("returns defaults for an empty query string", () => {
    expect(parseListingParams({})).toEqual({
      q: undefined, category: undefined, sub: undefined, priceMin: undefined, priceMax: undefined,
      availability: undefined, sort: "popular", page: 1,
    });
  });

  it("reads every filter from the URL", () => {
    const s = parseListingParams({
      q: " điện thoại ", danh_muc: "laptop", nhom: "laptop-gaming", gia_min: "1000000", gia_max: "5000000",
      tinh_trang: "con-hang", sap_xep: "gia-tang", trang: "3",
    });
    expect(s).toMatchObject({
      q: "điện thoại", category: "laptop", sub: "laptop-gaming", priceMin: 1_000_000, priceMax: 5_000_000,
      availability: "in-stock", sort: "price-asc", page: 3,
    });
  });

  it("ignores garbage and swaps an inverted price range", () => {
    const s = parseListingParams({ gia_min: "9000", gia_max: "100", sap_xep: "bậy", tinh_trang: "x", trang: "-2" });
    expect(s).toMatchObject({ priceMin: 100, priceMax: 9000, sort: "popular", availability: undefined, page: 1 });
    expect(parseListingParams({ gia_min: "abc", trang: "1.5" })).toMatchObject({ priceMin: undefined, page: 1 });
  });

  it("takes the first value of a repeated param", () => {
    expect(parseListingParams({ q: ["a", "b"] }).q).toBe("a");
  });
});

describe("buildListingHref", () => {
  const base = parseListingParams({ q: "sữa", gia_min: "100000", sap_xep: "moi-nhat", trang: "2" });

  it("round-trips state and omits defaults", () => {
    expect(buildListingHref("/tim-kiem", parseListingParams({}), {})).toBe("/tim-kiem");
    const href = buildListingHref("/tim-kiem", base, { page: 2 });
    expect(parseListingParams(Object.fromEntries(new URL(href, "http://x").searchParams))).toEqual(base);
  });

  it("resets paging when a filter changes, but keeps it when the patch sets page", () => {
    expect(buildListingHref("/tim-kiem", base, { availability: "in-stock" })).not.toContain("&trang=");
    expect(buildListingHref("/tim-kiem", base, { page: 3 })).toContain("&trang=3");
  });

  it("removes a filter when patched to undefined", () => {
    expect(buildListingHref("/tim-kiem", base, { priceMin: undefined })).not.toContain("gia_min");
  });

  it("leaves the category out of category-page URLs", () => {
    const s = parseListingParams({ danh_muc: "laptop" });
    expect(buildListingHref("/danh-muc/laptop", s, { sub: "laptop-gaming" }, true)).toBe("/danh-muc/laptop?nhom=laptop-gaming");
  });
});

describe("toProductQuery", () => {
  it("reveals page * PAGE_SIZE items from the start and lets the path category win", () => {
    const q = toProductQuery(parseListingParams({ danh_muc: "gia-dung", trang: "2", tinh_trang: "het-hang" }), "laptop");
    expect(q).toMatchObject({ categorySlug: "laptop", offset: 0, limit: 2 * PAGE_SIZE, availability: "out-of-stock" });
  });
});
