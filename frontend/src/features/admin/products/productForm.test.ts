import { describe, expect, it } from "vitest";
import type { AdminProduct } from "@/lib/models/admin";
import { addGroup, addValue, emptyForm, formFromProduct, groupProblem, isDirty, parseMoney, removeGroup, removeValue, slugOf, structureLocked, syncVariants, toInput, updateGroup, valueInUse, type FormState } from "./productForm";

const build = (): FormState => {
  let s = emptyForm("AUR-0001");
  s = addGroup(s);
  s = updateGroup(s, s.groups[0].key, { name: "Màu sắc" });
  s = addValue(s, s.groups[0].key, "Đen");
  s = addValue(s, s.groups[0].key, "Bạc");
  s = addGroup(s);
  s = updateGroup(s, s.groups[1].key, { name: "Dung lượng" });
  s = addValue(s, s.groups[1].key, "128GB");
  s = addValue(s, s.groups[1].key, "256GB");
  return s;
};

describe("parseMoney", () => {
  it("reads plain digits with separators and a currency sign, and rejects anything else", () => {
    expect(parseMoney("1.250.000₫")).toBe(1_250_000);
    expect(parseMoney(" 1 250 000 ")).toBe(1_250_000);
    expect(parseMoney("1250000")).toBe(1_250_000);
    expect(Number.isNaN(parseMoney(""))).toBe(true);
    expect(Number.isNaN(parseMoney("12a"))).toBe(true);
    expect(Number.isNaN(parseMoney("-5"))).toBe(true);
  });
});

describe("the variants generator", () => {
  it("makes one row per combination with a suggested SKU, as the groups are filled in", () => {
    const s = build();
    expect(s.variants).toHaveLength(4);
    expect(s.variants.map((v) => v.sku)).toEqual(["AUR-0001-DEN-128G", "AUR-0001-DEN-256G", "AUR-0001-BAC-128G", "AUR-0001-BAC-256G"]);
    expect(new Set(s.variants.map((v) => v.sku)).size).toBe(4);
  });

  it("keeps what staff typed on a row when another value is added, and drops rows whose value was removed", () => {
    let s = build();
    const key = s.variants[0].key;
    s = { ...s, variants: s.variants.map((v, i) => (i === 0 ? { ...v, sku: "CUSTOM-1", price: "1500000", active: false } : v)) };
    s = addValue(s, s.groups[0].key, "Vàng");
    expect(s.variants).toHaveLength(6);
    expect(s.variants.find((v) => v.key === key)).toMatchObject({ sku: "CUSTOM-1", price: "1500000", active: false });
    s = removeValue(s, s.groups[1].key, "256GB");
    expect(s.variants).toHaveLength(3);
    expect(s.variants.every((v) => v.sku !== "")).toBe(true);
  });

  it("ignores empty and repeated values (ignoring case and diacritics) and caps the groups at three", () => {
    let s = build();
    s = addValue(s, s.groups[0].key, "  ");
    s = addValue(s, s.groups[0].key, "đen");
    expect(s.groups[0].values).toEqual(["Đen", "Bạc"]);
    s = addGroup(addGroup(s));
    expect(s.groups).toHaveLength(3);
    expect(addGroup(s).groups).toHaveLength(3);
  });

  it("an empty group makes no rows until it has a value, and removing every group removes the table", () => {
    let s = addGroup(emptyForm("AUR-0001"));
    expect(s.variants).toEqual([]);
    expect(groupProblem(s.groups)).toBe("empty");
    const full = build();
    s = removeGroup(full, full.groups[0].key);
    expect(s.variants).toHaveLength(2);
    s = removeGroup(s, s.groups[0].key);
    expect(s.variants).toEqual([]);
    expect(groupProblem(s.groups)).toBeUndefined();
  });

  it("detects two groups with the same name", () => {
    const s = build();
    expect(groupProblem(updateGroup(s, s.groups[1].key, { name: "màu sắc" }).groups)).toBe("duplicate");
  });

  it("syncVariants alone keeps rows by combination, whatever the group order of values", () => {
    const s = build();
    expect(syncVariants(s.groups, s.variants, "AUR-0001").map((v) => v.key)).toEqual(s.variants.map((v) => v.key));
  });
});

describe("toInput", () => {
  it("turns the typed text into the adapter input: numbers, own prices, initial stock for new rows, group names as option keys", () => {
    let s = build();
    s = { ...s, name: "Tai nghe", brand: "Aurora", categoryId: "c", subcategoryId: "s", description: "d", price: "1.250.000", salePrice: "1100000", images: [{ key: "i1", kind: "url", url: " https://x.y/a.jpg ", alt: "a" }, { key: "i2", kind: "placeholder", url: "", alt: "b" }] };
    s = { ...s, variants: s.variants.map((v, i) => (i === 1 ? { ...v, price: "1.350.000", stock: "8", imageKey: "i2" } : v)) };
    const input = toInput(s, "create");
    expect(input).toMatchObject({ name: "Tai nghe", sku: "AUR-0001", price: 1_250_000, salePrice: 1_100_000, slug: "tai-nghe" });
    expect(input.images).toEqual([{ alt: "a", url: " https://x.y/a.jpg " }, { alt: "b" }]);
    expect(input.variants).toHaveLength(4);
    expect(input.variants![1]).toEqual({ sku: "AUR-0001-DEN-256G", options: { "Màu sắc": "Đen", "Dung lượng": "256GB" }, price: 1_350_000, active: true, stock: 8, imageIndex: 1 });
    expect(input.variants![0].price).toBeUndefined();
    expect(input).not.toHaveProperty("stock");
  });

  it("sends the product stock only for a product without variants on create, never the SKU on edit", () => {
    const plain = { ...emptyForm("X-1"), price: "5000", stock: "12" };
    expect(toInput(plain, "create")).toMatchObject({ stock: 12, sku: "X-1" });
    expect(toInput(plain, "edit")).not.toHaveProperty("stock");
    expect(toInput(plain, "edit")).not.toHaveProperty("sku");
  });

  it("marks unreadable money as NaN so the adapter flags it, and an empty sale price as absent", () => {
    const s = { ...emptyForm("X-1"), price: "abc", salePrice: "" };
    const input = toInput(s, "create");
    expect(Number.isNaN(input.price)).toBe(true);
    expect(input).not.toHaveProperty("salePrice");
    expect(Number.isNaN(toInput({ ...s, price: "5000", salePrice: "x" }, "create").salePrice!)).toBe(true);
  });

  it("uses the typed slug once touched, else the one folded from the name", () => {
    expect(slugOf({ name: "Tai nghe Đẹp", slug: "", slugTouched: false })).toBe("tai-nghe-dep");
    expect(slugOf({ name: "Tai nghe", slug: "tu-chon", slugTouched: true })).toBe("tu-chon");
  });
});

describe("formFromProduct", () => {
  const product: AdminProduct = {
    id: "p001", sku: "NOV-00001", slug: "dien-thoai", name: "Điện thoại", brand: "Nova", categoryId: "c", subcategoryId: "s", shortDescription: "", description: "mô tả",
    specs: [{ label: "Thương hiệu", value: "Nova" }, { label: "RAM", value: "8GB" }],
    images: [{ alt: "a" }, { alt: "b", url: "https://x/y.jpg" }],
    price: 1_000_000, salePrice: 900_000,
    variants: [
      { sku: "NOV-00001-01", options: { "Màu sắc": "Đen" }, price: 1_000_000, salePrice: 900_000, active: true, onHand: 5, usage: { orders: 2, reserved: 1 } },
      { sku: "NOV-00001-02", options: { "Màu sắc": "Bạc" }, price: 1_200_000, active: false, onHand: 0, imageIndex: 1, usage: { orders: 0, reserved: 0 } },
    ],
    onHand: 5, hidden: false, listed: true, hiddenByCategory: false, createdAt: "2026-12-10", usage: { orders: 2 }, reservations: { orders: 1, units: 1 },
  };

  it("rebuilds groups, rows and overrides, strips the brand row, and is not dirty against itself", () => {
    const s = formFromProduct(product);
    expect(s.groups).toEqual([expect.objectContaining({ name: "Màu sắc", values: ["Đen", "Bạc"] })]);
    expect(s.specs.map((x) => x.label)).toEqual(["RAM"]);
    expect(s.variants.map((v) => [v.sku, v.price, v.salePrice, v.active, v.existing])).toEqual([["NOV-00001-01", "", "", true, true], ["NOV-00001-02", "1200000", "", false, true]]);
    expect(s.variants[1].imageKey).toBe(s.images[1].key);
    expect(s.price).toBe("1000000");
    expect(isDirty(s, s)).toBe(false);
    expect(isDirty({ ...s, name: "Khác" }, s)).toBe(true);
  });

  it("locks the structure and the values of variants that orders contain", () => {
    const s = formFromProduct(product);
    expect(structureLocked(s)).toBe(true);
    expect(valueInUse(s, s.groups[0].key, "Đen")).toBe(true);
    expect(valueInUse(s, s.groups[0].key, "Bạc")).toBe(false);
  });

  it("round-trips through toInput: the variant SKUs, options and own prices survive", () => {
    const s = formFromProduct(product);
    const input = toInput(s, "edit");
    expect(input.variants).toEqual([
      { sku: "NOV-00001-01", options: { "Màu sắc": "Đen" }, active: true },
      { sku: "NOV-00001-02", options: { "Màu sắc": "Bạc" }, price: 1_200_000, active: false, imageIndex: 1 },
    ]);
    expect(input.price).toBe(1_000_000);
    expect(input.salePrice).toBe(900_000);
  });
});
