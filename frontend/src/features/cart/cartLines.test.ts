import { describe, expect, it } from "vitest";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import { MAX_LINE_QUANTITY } from "./cartStore";
import { availableUnits, resolveLine, resolveLines, summarize } from "./cartLines";

const byId = (id: string) => PRODUCTS.find((p) => p.id === id)!;

describe("resolveLine", () => {
  it("prices a sale product at the sale price and totals as integer VND", () => {
    const l = resolveLine({ productId: "p004", quantity: 3 }, byId("p004"));
    expect(l.price).toBe(590000);
    expect(l.salePrice).toBe(449000);
    expect(l.unitPrice).toBe(449000);
    expect(l.lineTotal).toBe(1347000);
    expect(Number.isInteger(l.lineTotal)).toBe(true);
    expect(l.issue).toBeUndefined();
  });
  it("uses the regular price when there is no sale, or the sale is not lower", () => {
    expect(resolveLine({ productId: "p008", quantity: 2 }, byId("p008")).lineTotal).toBe(22980000);
    const notLower = resolveLine({ productId: "p008", quantity: 1 }, { ...byId("p008"), salePrice: 11490000 });
    expect(notLower.salePrice).toBeUndefined();
    expect(notLower.unitPrice).toBe(11490000);
  });
  it("reads price, stock and options from the chosen variant", () => {
    const l = resolveLine({ productId: "p022", variantSku: "LAV-00022-02", quantity: 1 }, byId("p022"));
    expect(l.variant?.options).toEqual({ "Kích cỡ": "M" });
    expect(l.available).toBe(2);
    expect(l.unitPrice).toBe(339000);
  });
  it("limits the quantity to available stock and flags the adjustment", () => {
    const l = resolveLine({ productId: "p010", quantity: 9 }, byId("p010"));
    expect(l.maxQuantity).toBe(4);
    expect(l.quantity).toBe(4);
    expect(l.adjusted).toBe(true);
    expect(l.lineTotal).toBe(4 * 359000);
  });
  it("caps well-stocked lines at 99", () => {
    const l = resolveLine({ productId: "p004", quantity: 99 }, byId("p004"));
    expect(l.maxQuantity).toBe(MAX_LINE_QUANTITY);
    expect(l.adjusted).toBe(false);
  });
  it("marks out-of-stock lines, keeping their price for display but not counting them", () => {
    const l = resolveLine({ productId: "p007", quantity: 1 }, byId("p007"));
    expect(l.issue).toBe("OUT_OF_STOCK");
    expect(l.unitPrice).toBe(22990000);
    expect(l.lineTotal).toBe(0);
    expect(l.quantity).toBe(0);
    expect(resolveLine({ productId: "p012", variantSku: "BOO-00012-02", quantity: 1 }, byId("p012")).issue).toBe("OUT_OF_STOCK");
  });
  it("marks a missing product, a missing variant and a variant-less line on a variant product", () => {
    expect(resolveLine({ productId: "p999", quantity: 1 }, undefined).issue).toBe("PRODUCT_NOT_FOUND");
    expect(resolveLine({ productId: "p001", variantSku: "GONE", quantity: 1 }, byId("p001")).issue).toBe("VARIANT_NOT_FOUND");
    expect(resolveLine({ productId: "p001", quantity: 1 }, byId("p001")).issue).toBe("VARIANT_NOT_FOUND");
    expect(resolveLine({ productId: "p004", variantSku: "X", quantity: 1 }, byId("p004")).issue).toBe("VARIANT_NOT_FOUND");
  });
  it("derives availability from one seam", () => {
    expect(availableUnits(byId("p010"))).toBe(4);
    expect(availableUnits(byId("p022"), byId("p022").variants![1])).toBe(2);
  });
});

describe("summarize", () => {
  const lines = (...l: Parameters<typeof resolveLines>[0]) => resolveLines(l, PRODUCTS);
  it("sums valid lines only and counts their units", () => {
    const s = summarize(lines({ productId: "p004", quantity: 2 }, { productId: "p008", quantity: 1 }));
    expect(s).toEqual({ itemCount: 3, subtotal: 2 * 449000 + 11490000, blockingCount: 0, canCheckout: true });
  });
  it("excludes unavailable lines from totals and blocks checkout", () => {
    const s = summarize(lines({ productId: "p004", quantity: 1 }, { productId: "p007", quantity: 4 }, { productId: "p999", quantity: 1 }));
    expect(s.itemCount).toBe(1);
    expect(s.subtotal).toBe(449000);
    expect(s.blockingCount).toBe(2);
    expect(s.canCheckout).toBe(false);
  });
  it("cannot check out an empty cart", () => {
    expect(summarize([])).toEqual({ itemCount: 0, subtotal: 0, blockingCount: 0, canCheckout: false });
  });
});
