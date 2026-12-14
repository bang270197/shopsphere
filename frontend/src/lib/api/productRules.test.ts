import { describe, expect, it } from "vitest";
import { cheapestPrice, combinations, normalizeSku, suggestVariantSku, validatePrice, validateProductInput, validateSalePrice, validateSku } from "./productRules";
import type { ProductInput } from "../models/admin";

describe("combinations", () => {
  it("builds the cartesian product, first group varying slowest", () => {
    expect(combinations([{ name: "Màu", values: ["Đen", "Bạc"] }, { name: "Dung lượng", values: ["128GB", "256GB", "512GB"] }])).toEqual([
      ["Đen", "128GB"], ["Đen", "256GB"], ["Đen", "512GB"], ["Bạc", "128GB"], ["Bạc", "256GB"], ["Bạc", "512GB"],
    ]);
  });
  it("is empty without groups or when a group has no value, and one group is one row per value", () => {
    expect(combinations([])).toEqual([]);
    expect(combinations([{ name: "Màu", values: [] }, { name: "Cỡ", values: ["S"] }])).toEqual([]);
    expect(combinations([{ name: "Cỡ", values: ["S", "M"] }])).toEqual([["S"], ["M"]]);
  });
});

describe("suggestVariantSku", () => {
  it("joins the product SKU with a short token per value, folded and capitalised", () => {
    expect(suggestVariantSku("aur-0001", ["Đen", "256GB"], new Set())).toBe("AUR-0001-DEN-256G");
  });
  it("stays unique against taken codes", () => {
    const taken = new Set(["AUR-0001-DEN"]);
    const next = suggestVariantSku("AUR-0001", ["Đen"], taken);
    expect(next).not.toBe("AUR-0001-DEN");
    expect(taken.has(next)).toBe(false);
    expect(next.length).toBeLessThanOrEqual(32);
  });
  it("never exceeds 32 characters", () => {
    expect(suggestVariantSku("ABCDEFGHIJKLMNOPQRSTUVWXYZ-1", ["Xanh dương", "Rất lớn"], new Set()).length).toBeLessThanOrEqual(32);
  });
});

describe("price rules", () => {
  it("accepts whole VND within range only", () => {
    expect(validatePrice(1_250_000)).toBeUndefined();
    expect(validatePrice(999)).toMatch(/1\.000₫/);
    expect(validatePrice(10.5)).toBeDefined();
    expect(validatePrice(Number.NaN)).toBeDefined();
    expect(validatePrice(1_000_000_000)).toBeDefined();
  });
  it("needs a sale price below the price, and treats absent as no sale", () => {
    expect(validateSalePrice(undefined, 1_000_000)).toBeUndefined();
    expect(validateSalePrice(900_000, 1_000_000)).toBeUndefined();
    expect(validateSalePrice(1_000_000, 1_000_000)).toMatch(/thấp hơn giá bán \(1\.000\.000₫\)/);
    expect(validateSalePrice(Number.NaN, 1_000_000)).toBeDefined();
  });
});

describe("sku", () => {
  it("normalises to capitals and checks the alphabet and length", () => {
    expect(normalizeSku("  aur-01 ")).toBe("AUR-01");
    expect(validateSku("AUR-01")).toBeUndefined();
    expect(validateSku("")).toBe("Nhập mã SKU.");
    expect(validateSku("A_B")).toBeDefined();
    expect(validateSku("-AB")).toBeDefined();
    expect(validateSku("A".repeat(33))).toBeDefined();
  });
});

describe("cheapestPrice", () => {
  it("picks the pair of the variant with the lowest effective price, ignoring inactive ones", () => {
    expect(cheapestPrice([{ price: 100_000 }, { price: 90_000, salePrice: 80_000 }, { price: 50_000, active: false }])).toEqual({ price: 90_000, salePrice: 80_000 });
    expect(cheapestPrice([])).toBeUndefined();
  });
});

describe("validateProductInput", () => {
  const ok: ProductInput = { name: "A", brand: "B", categoryId: "c", subcategoryId: "s", sku: "ABC", description: "d", specs: [], images: [{ alt: "a" }], price: 5_000 };
  it("is empty for a valid input and checks the category tree when given", () => {
    expect(validateProductInput(ok)).toEqual({});
    expect(validateProductInput(ok, [{ id: "c", children: [{ id: "s" }] }])).toEqual({});
    expect(validateProductInput(ok, [{ id: "c", children: [{ id: "x" }] }])).toEqual({ subcategory: "Chọn danh mục con của danh mục này." });
  });
  it("limits the lengths", () => {
    const fields = validateProductInput({ ...ok, name: "x".repeat(121), brand: "y".repeat(61), description: "z".repeat(5001) });
    expect(Object.keys(fields).sort()).toEqual(["brand", "description", "name"]);
  });
});
