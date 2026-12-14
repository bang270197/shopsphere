import { describe, expect, it } from "vitest";
import { CATEGORIES, PRODUCTS } from "../mock/catalog-data";
import {
  getCategoryBySlug,
  getProductBySlug,
  getProductFacets,
  listBestSellers,
  listCategories,
  listFeaturedProducts,
  listProducts,
  listRelatedProducts,
} from ".";

describe("mock catalog data", () => {
  it("has 8 categories, each with at least two subcategories", async () => {
    const categories = await listCategories();
    expect(categories).toHaveLength(8);
    for (const c of categories) expect(c.children.length).toBeGreaterThanOrEqual(2);
  });

  it("has about 40 products with unique ids and slugs", () => {
    expect(PRODUCTS).toHaveLength(40);
    expect(new Set(PRODUCTS.map((p) => p.id)).size).toBe(40);
    expect(new Set(PRODUCTS.map((p) => p.slug)).size).toBe(40);
  });

  it("keeps every product consistent with the model", () => {
    for (const p of PRODUCTS) {
      const category = CATEGORIES.find((c) => c.slug === p.categorySlug);
      expect(category, p.slug).toBeDefined();
      expect(category!.children.map((c) => c.slug), p.slug).toContain(p.subcategorySlug);
      expect(Number.isInteger(p.price)).toBe(true);
      if (p.salePrice !== undefined) {
        expect(Number.isInteger(p.salePrice)).toBe(true);
        expect(p.salePrice).toBeLessThan(p.price);
      }
      expect(p.createdAt).toMatch(/^\d{4}-\d{2}-\d{2}$/);
      expect(Number.isInteger(p.stock) && p.stock >= 0).toBe(true);
    }
  });

  it("gives every product a unique SKU, 3+ images, description and specs", () => {
    expect(new Set(PRODUCTS.map((p) => p.sku)).size).toBe(40);
    for (const p of PRODUCTS) {
      expect(p.images.length, p.slug).toBeGreaterThanOrEqual(3);
      expect(p.description.length).toBeGreaterThan(0);
      expect(p.specs.length, p.slug).toBeGreaterThanOrEqual(3);
      for (const spec of p.specs) expect(spec.label && spec.value).toBeTruthy();
    }
  });

  it("models variants for some products, consistently", () => {
    const withVariants = PRODUCTS.filter((p) => p.variants);
    expect(withVariants.length).toBeGreaterThanOrEqual(8);
    expect(withVariants.length).toBeLessThan(PRODUCTS.length);
    const allSkus = new Set(PRODUCTS.map((p) => p.sku));
    for (const p of withVariants) {
      const vs = p.variants!;
      expect(vs.length, p.slug).toBeGreaterThanOrEqual(2);
      expect(p.stock).toBe(vs.reduce((n, v) => n + v.stock, 0));
      expect(p.price).toBe(Math.min(...vs.map((v) => v.price)));
      for (const v of vs) {
        expect(allSkus.has(v.sku), v.sku).toBe(false);
        allSkus.add(v.sku);
        expect(Object.keys(v.options).length).toBeGreaterThan(0);
        expect(Number.isInteger(v.price) && Number.isInteger(v.stock)).toBe(true);
        if (v.salePrice !== undefined) expect(v.salePrice).toBeLessThan(v.price);
        if (v.imageIndex !== undefined) expect(v.imageIndex).toBeLessThan(p.images.length);
      }
      expect(new Set(vs.map((v) => JSON.stringify(v.options))).size).toBe(vs.length);
    }
  });

  it("mixes in-stock, low-stock and out-of-stock products", () => {
    expect(PRODUCTS.some((p) => p.stock === 0)).toBe(true);
    expect(PRODUCTS.some((p) => p.stock > 0 && p.stock < 5)).toBe(true);
    expect(PRODUCTS.some((p) => p.stock >= 5)).toBe(true);
  });
});

describe("catalog adapter", () => {
  it("finds categories and products by slug", async () => {
    expect((await getCategoryBySlug("laptop"))?.name).toBe("Laptop");
    expect(await getCategoryBySlug("khong-co")).toBeUndefined();
    const first = PRODUCTS[0];
    expect((await getProductBySlug(first.slug))?.id).toBe(first.id);
  });

  it("filters, pages and counts", async () => {
    const page = await listProducts({ categorySlug: "laptop", limit: 2 });
    expect(page.total).toBe(5);
    expect(page.items).toHaveLength(2);
    expect(page.items.every((p) => p.categorySlug === "laptop")).toBe(true);
    const flash = await listProducts({ flashSaleOnly: true, limit: 100 });
    expect(flash.items.length).toBeGreaterThan(0);
    expect(flash.items.every((p) => p.flashSale)).toBe(true);
  });

  it("lists featured products across departments and best sellers by sold count", async () => {
    const featured = await listFeaturedProducts(10);
    expect(featured).toHaveLength(10);
    expect(new Set(featured.map((p) => p.categorySlug)).size).toBe(8);
    const best = await listBestSellers(10);
    for (let i = 1; i < best.length; i += 1) expect(best[i - 1].soldCount).toBeGreaterThanOrEqual(best[i].soldCount);
  });

  it("is deterministic", async () => {
    expect(await listBestSellers(5)).toEqual(await listBestSellers(5));
  });
});

describe("listProducts: search, filter, sort", () => {
  const price = (p: { price: number; salePrice?: number }) => p.salePrice ?? p.price;

  it("searches ignoring case and diacritics, across name, brand and category", async () => {
    const accented = await listProducts({ q: "Điện thoại", limit: 100 });
    const plain = await listProducts({ q: "dien thoai", limit: 100 });
    expect(accented.total).toBeGreaterThan(0);
    expect(plain.items.map((p) => p.id)).toEqual(accented.items.map((p) => p.id));
    expect((await listProducts({ q: "LAPTOP", limit: 100 })).items.some((p) => p.categorySlug === "laptop")).toBe(true);
    const brand = PRODUCTS[0].brand;
    expect((await listProducts({ q: brand.toUpperCase(), limit: 100 })).items.some((p) => p.brand === brand)).toBe(true);
  });

  it("requires every search word to match and returns nothing for gibberish", async () => {
    const one = await listProducts({ q: "tai nghe", limit: 100 });
    const both = await listProducts({ q: "tai nghe zzzz", limit: 100 });
    expect(one.total).toBeGreaterThan(0);
    expect(both.total).toBe(0);
  });

  it("filters by price on the effective (sale) price, inclusively", async () => {
    const { items, total } = await listProducts({ priceMin: 200_000, priceMax: 1_000_000, limit: 100 });
    expect(total).toBeGreaterThan(0);
    for (const p of items) expect(price(p)).toBeGreaterThanOrEqual(200_000);
    for (const p of items) expect(price(p)).toBeLessThanOrEqual(1_000_000);
    const exact = PRODUCTS.find((p) => price(p) === 149_000)!;
    expect((await listProducts({ priceMin: 149_000, priceMax: 149_000, limit: 100 })).items.map((p) => p.id)).toContain(exact.id);
  });

  it("filters by availability", async () => {
    const inStock = await listProducts({ availability: "in-stock", limit: 100 });
    const out = await listProducts({ availability: "out-of-stock", limit: 100 });
    expect(out.total).toBeGreaterThan(0);
    expect(inStock.items.every((p) => p.stock > 0)).toBe(true);
    expect(out.items.every((p) => p.stock === 0)).toBe(true);
    expect(inStock.total + out.total).toBe(PRODUCTS.length);
  });

  it("sorts by popularity, newest and price both ways", async () => {
    const all = async (sort: "popular" | "newest" | "price-asc" | "price-desc") =>
      (await listProducts({ sort, limit: 100 })).items;
    const popular = await all("popular");
    const newest = await all("newest");
    const asc = await all("price-asc");
    const desc = await all("price-desc");
    for (let i = 1; i < popular.length; i += 1) {
      expect(popular[i - 1].soldCount).toBeGreaterThanOrEqual(popular[i].soldCount);
      expect(newest[i - 1].createdAt >= newest[i].createdAt).toBe(true);
      expect(price(asc[i - 1])).toBeLessThanOrEqual(price(asc[i]));
      expect(price(desc[i - 1])).toBeGreaterThanOrEqual(price(desc[i]));
    }
  });

  it("combines filters, filters by subcategory, and pages with offset", async () => {
    const sub = await listProducts({ categorySlug: "laptop", subcategorySlug: "laptop-van-phong", limit: 100 });
    expect(sub.total).toBe(2);
    const combined = await listProducts({ categorySlug: "laptop", availability: "in-stock", priceMax: 1, limit: 100 });
    expect(combined.total).toBe(0);
    const p1 = await listProducts({ sort: "price-asc", offset: 0, limit: 12 });
    const p2 = await listProducts({ sort: "price-asc", offset: 12, limit: 12 });
    expect(p1.total).toBe(40);
    expect(new Set([...p1.items, ...p2.items].map((p) => p.id)).size).toBe(24);
  });

  it("keeps catalog order when no sort is given", async () => {
    expect((await listProducts({ limit: 3 })).items.map((p) => p.id)).toEqual(PRODUCTS.slice(0, 3).map((p) => p.id));
  });
});

describe("getProductFacets", () => {
  it("counts per category ignoring the category filter, and per subcategory within one", async () => {
    const f = await getProductFacets({ categorySlug: "laptop" });
    expect(Object.values(f.categories).reduce((a, b) => a + b, 0)).toBe(40);
    expect(f.categories.laptop).toBe(5);
    expect(f.subcategories).toEqual({ "laptop-van-phong": 2, "laptop-gaming": 1, "phu-kien-laptop": 2 });
  });

  it("respects the other filters", async () => {
    const f = await getProductFacets({ availability: "out-of-stock" });
    expect(Object.values(f.categories).reduce((a, b) => a + b, 0)).toBe((await listProducts({ availability: "out-of-stock", limit: 100 })).total);
    expect(f.subcategories).toEqual({});
  });
});

describe("related products", () => {
  it("excludes the product itself, fills the limit and puts the same category first", async () => {
    const product = (await getProductBySlug("laptop-van-phong-eliteo-15-ryzen-5-8gb-256gb"))!;
    const related = await listRelatedProducts(product.slug, 8);
    expect(related).toHaveLength(8);
    expect(related.some((p) => p.id === product.id)).toBe(false);
    expect(new Set(related.map((p) => p.id)).size).toBe(8);
    expect(related.slice(0, 4).every((p) => p.categorySlug === product.categorySlug)).toBe(true);
  });

  it("respects a smaller limit and returns nothing for an unknown slug", async () => {
    expect(await listRelatedProducts("laptop-van-phong-eliteo-15-ryzen-5-8gb-256gb", 6)).toHaveLength(6);
    expect(await listRelatedProducts("khong-ton-tai")).toEqual([]);
  });

  it("returns variants with the product so the detail page can offer them", async () => {
    const product = (await getProductBySlug("dien-thoai-novaphone-x5-8gb-256gb"))!;
    expect(product.variants).toHaveLength(4);
    expect(await getProductBySlug("khong-ton-tai")).toBeUndefined();
  });
});
