import { describe, expect, it } from "vitest";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import {
  MAX_PURCHASE_QUANTITY,
  clampQuantity,
  findVariant,
  isOptionAvailable,
  maxQuantity,
  missingOptions,
  optionGroups,
  optionUnavailableReason,
  resolveOffer,
  variantPriceRange,
} from "./offer";

const byId = (id: string) => PRODUCTS.find((p) => p.id === id)!;
const phone = byId("p001"); // colour x capacity, 512GB costs more
const dress = byId("p022"); // size only, XL sold out
const shirt = byId("p021"); // Trắng has no XL
const plain = byId("p008"); // no variants

describe("variant selection", () => {
  it("lists option groups in order of appearance", () => {
    expect(optionGroups(phone)).toEqual([
      { name: "Màu sắc", values: ["Xanh đen", "Bạc"] },
      { name: "Dung lượng", values: ["256GB", "512GB"] },
    ]);
    expect(optionGroups(plain)).toEqual([]);
  });

  it("reports options still missing and finds a variant only for a complete selection", () => {
    expect(missingOptions(phone, { "Màu sắc": "Bạc" })).toEqual(["Dung lượng"]);
    expect(findVariant(phone, { "Màu sắc": "Bạc" })).toBeUndefined();
    expect(findVariant(phone, { "Màu sắc": "Bạc", "Dung lượng": "512GB" })?.sku).toBe(phone.variants![3].sku);
  });

  it("disables sold-out and non-existent combinations", () => {
    expect(isOptionAvailable(dress, {}, "Kích cỡ", "M")).toBe(true);
    expect(isOptionAvailable(dress, {}, "Kích cỡ", "XL")).toBe(false);
    expect(optionUnavailableReason(dress, {}, "Kích cỡ", "XL")).toBe("Hết hàng");
    expect(isOptionAvailable(shirt, { "Màu sắc": "Trắng" }, "Kích cỡ", "XL")).toBe(false);
    expect(optionUnavailableReason(shirt, { "Màu sắc": "Trắng" }, "Kích cỡ", "XL")).toBe("Không có phân loại này");
    expect(isOptionAvailable(shirt, { "Màu sắc": "Đen" }, "Kích cỡ", "XL")).toBe(true);
  });
});

describe("offer (price, SKU, stock)", () => {
  it("uses the product's own values until the variant choice is complete", () => {
    const offer = resolveOffer(phone, { "Màu sắc": "Bạc" });
    expect(offer).toMatchObject({ sku: phone.sku, price: phone.price, stock: phone.stock, complete: false });
  });

  it("switches price, sale price, SKU, stock and image with the chosen variant", () => {
    const variant = phone.variants![3];
    const offer = resolveOffer(phone, { "Màu sắc": "Bạc", "Dung lượng": "512GB" });
    expect(offer).toEqual({ sku: variant.sku, price: variant.price, salePrice: variant.salePrice, stock: variant.stock, imageIndex: 1, complete: true });
    expect(offer.price).toBeGreaterThan(phone.price);
  });

  it("is complete straight away for a product without variants", () => {
    expect(resolveOffer(plain, {})).toMatchObject({ sku: plain.sku, stock: plain.stock, complete: true });
  });

  it("gives a price range only when variant prices differ", () => {
    const range = variantPriceRange(phone)!;
    expect(range.max).toBeGreaterThan(range.min);
    expect(variantPriceRange(byId("p002"))).toBeNull();
    expect(variantPriceRange(plain)).toBeNull();
  });
});

describe("stock and quantity limits", () => {
  it("caps the stepper at min(stock, 10)", () => {
    expect(maxQuantity(3)).toBe(3);
    expect(maxQuantity(500)).toBe(MAX_PURCHASE_QUANTITY);
    expect(maxQuantity(0)).toBe(0);
  });

  it("clamps typed or stepped quantities into 1..max", () => {
    expect(clampQuantity(99, 500)).toBe(10);
    expect(clampQuantity(8, 3)).toBe(3);
    expect(clampQuantity(0, 50)).toBe(1);
    expect(clampQuantity(-4, 50)).toBe(1);
    expect(clampQuantity(Number.NaN, 50)).toBe(1);
    expect(clampQuantity(5, 0)).toBe(1);
  });
});
