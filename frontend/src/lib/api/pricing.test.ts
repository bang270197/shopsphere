import { afterEach, describe, expect, it } from "vitest";
import { PRODUCTS } from "../mock/catalog-data";
import type { Product } from "../models/catalog";
import { FREE_SHIPPING_THRESHOLD, SHIPPING_FEE, buildQuote, shippingFeeFor } from "./pricing";
import { resetRuntime, type CatalogReader } from "./runtime";

afterEach(resetRuntime);

const real: CatalogReader = { getProduct: (id) => PRODUCTS.find((p) => p.id === id) };
const now = Date.UTC(2026, 11, 12, 3, 0, 0);
const withPrice = (price: number, salePrice?: number): CatalogReader => ({
  getProduct: (id) => ({ ...(PRODUCTS.find((p) => p.id === id) as Product), price, salePrice, variants: undefined }),
});

describe("buildQuote", () => {
  it("prices a sale product at its sale price and keeps the list price for the snapshot", () => {
    const q = buildQuote([{ productId: "p004", quantity: 3 }], real, now);
    const [line] = q.lines;
    expect(line).toMatchObject({ productId: "p004", listPrice: 590000, unitPrice: 449000, salePriceApplied: 449000, quantity: 3, lineTotal: 1347000 });
    expect(line.sku).toBe(PRODUCTS.find((p) => p.id === "p004")!.sku);
    expect(q.subtotal).toBe(1347000);
    expect(q.shippingFee).toBe(0);
    expect(q.discount).toBe(0);
    expect(q.total).toBe(1347000);
    expect(q.currency).toBe("VND");
    expect(q.quotedAt).toBe(new Date(now).toISOString());
  });

  it("uses the regular price (no salePriceApplied) when there is no sale", () => {
    const [line] = buildQuote([{ productId: "p008", quantity: 1 }], real, now).lines;
    expect(line.unitPrice).toBe(11490000);
    expect(line.salePriceApplied).toBeUndefined();
  });

  it("prices a variant line from the variant and snapshots its options, SKU and thumbnail", () => {
    const [line] = buildQuote([{ productId: "p022", variantSku: "LAV-00022-02", quantity: 2 }], real, now).lines;
    expect(line.variantSku).toBe("LAV-00022-02");
    expect(line.sku).toBe("LAV-00022-02");
    expect(line.options).toEqual({ "Kích cỡ": "M" });
    expect(line.unitPrice).toBe(339000);
    expect(line.thumbnail).toMatchObject({ tone: "rose", icon: "fashion" });
    expect(line.thumbnail.alt).toBeTruthy();
  });

  it("charges 30.000₫ shipping below 500.000₫ and nothing from 500.000₫", () => {
    expect(SHIPPING_FEE).toBe(30000);
    expect(FREE_SHIPPING_THRESHOLD).toBe(500000);
    const below = buildQuote([{ productId: "p001", quantity: 1 }], withPrice(499999), now);
    expect(below).toMatchObject({ subtotal: 499999, shippingFee: 30000, total: 529999 });
    const at = buildQuote([{ productId: "p001", quantity: 1 }], withPrice(500000), now);
    expect(at).toMatchObject({ subtotal: 500000, shippingFee: 0, total: 500000 });
    expect(shippingFeeFor(1)).toBe(30000);
    expect(shippingFeeFor(2_000_000)).toBe(0);
  });

  it("computes in integer VND throughout", () => {
    const q = buildQuote([{ productId: "p004", quantity: 7 }, { productId: "p008", quantity: 1 }], real, now);
    for (const n of [q.subtotal, q.shippingFee, q.discount, q.total, ...q.lines.flatMap((l) => [l.unitPrice, l.listPrice, l.lineTotal])]) {
      expect(Number.isInteger(n)).toBe(true);
    }
    expect(q.total).toBe(q.subtotal + q.shippingFee - q.discount);
  });

  it("merges repeated lines of the same item", () => {
    const q = buildQuote([{ productId: "p004", quantity: 1 }, { productId: "p004", quantity: 2 }], real, now);
    expect(q.lines).toHaveLength(1);
    expect(q.lines[0].quantity).toBe(3);
  });

  it("ignores any price-like field the client adds to a line", () => {
    const clean = buildQuote([{ productId: "p004", quantity: 2 }], real, now);
    const tampered = buildQuote(
      [{ productId: "p004", quantity: 2, price: 1, unitPrice: 1, lineTotal: 1, total: 1, salePrice: 1 } as unknown as { productId: string; quantity: number }],
      real,
      now,
    );
    expect(tampered).toEqual(clean);
  });

  it("gives the same quote token for the same prices and a different one when a price changes", () => {
    const a = buildQuote([{ productId: "p004", quantity: 1 }], real, now);
    expect(buildQuote([{ productId: "p004", quantity: 1 }], real, now + 5000).quoteToken).toBe(a.quoteToken);
    expect(buildQuote([{ productId: "p004", quantity: 1 }], withPrice(700000, 500000), now).quoteToken).not.toBe(a.quoteToken);
  });

  it.each([
    [[], "EMPTY_ORDER"],
    [[{ productId: "p004", quantity: 0 }], "INVALID_QUANTITY"],
    [[{ productId: "p004", quantity: 1.5 }], "INVALID_QUANTITY"],
    [[{ productId: "p004", quantity: 100 }], "INVALID_QUANTITY"],
    [[{ productId: "nope", quantity: 1 }], "PRODUCT_NOT_FOUND"],
    [[{ productId: "p022", quantity: 1 }], "VARIANT_NOT_FOUND"],
    [[{ productId: "p022", variantSku: "XXX", quantity: 1 }], "VARIANT_NOT_FOUND"],
    [[{ productId: "p004", variantSku: "XXX", quantity: 1 }], "VARIANT_NOT_FOUND"],
  ])("rejects %j with %s", (lines, code) => {
    expect(() => buildQuote(lines as never, real, now)).toThrowError(expect.objectContaining({ code }));
  });
});
