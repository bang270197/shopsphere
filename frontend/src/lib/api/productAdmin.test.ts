import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { PRODUCTS } from "../mock/catalog-data";
import type { AdminProduct, ProductInput, VariantInput } from "../models/admin";
import { getAvailableUnits } from "./availability";
import { getProductBySlug, getProductFacets, getProductsByIds, listProducts, listRelatedProducts } from "./catalog";
import { resetCatalogToSeed, setCategoryVisibility } from "./catalogAdmin";
import { CATALOG_STORAGE_KEY, getCatalogView, type CatalogDoc } from "./catalogStore";
import { listAddresses } from "./identity";
import { cancelOrder, getOrder, placeOrder, quoteOrder } from "./orders";
import { createProduct, getProductAdmin, listProductsAdmin, setProductVisibility, suggestProductSku, updateProduct } from "./productAdmin";
import { INVENTORY_CHECK_LATENCY_MS } from "./orderEngine";
import { getDashboardStats, staffSignOut } from "./staff";
import { setup, signInAsAdmin, signInAsStaff, teardown, type Fixture } from "./testkit";

let fx: Fixture;
beforeEach(async () => {
  fx = await setup({ signedIn: false });
  await signInAsAdmin();
});
afterEach(teardown);

async function failure(promise: Promise<unknown>) {
  try {
    await promise;
  } catch (error) {
    return error as { code: string; message: string; details?: { fields?: Record<string, string>; variantsInUse?: string[] } };
  }
  throw new Error("expected a rejection");
}

const input = (patch: Partial<ProductInput> = {}): ProductInput => ({
  name: "Tai nghe Aurora X1",
  brand: "Aurora",
  categoryId: "dien-tu-am-thanh",
  subcategoryId: "tai-nghe",
  sku: "AUR-0001",
  description: "Tai nghe không dây\nPin 30 giờ",
  specs: [{ label: "Kết nối", value: "Bluetooth 5.3" }],
  images: [{ alt: "Tai nghe Aurora X1, ảnh 1" }],
  price: 1_250_000,
  stock: 12,
  ...patch,
});

const variant = (sku: string, options: Record<string, string>, patch: Partial<VariantInput> = {}): VariantInput => ({ sku, options, stock: 5, ...patch });

const colors = [variant("AUR-0001-DEN", { "Màu sắc": "Đen" }, { stock: 7 }), variant("AUR-0001-BAC", { "Màu sắc": "Bạc" }, { stock: 3, price: 1_350_000 })];

const movements = () => (JSON.parse(fx.storage.getItem(CATALOG_STORAGE_KEY) ?? "{}") as Partial<CatalogDoc>).movements ?? [];

async function signInCustomer() {
  const { signIn } = await import("./identity");
  const { DEMO_PASSWORD, DEMO_USER } = await import("../mock/users");
  await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
  return (await listAddresses())[0];
}

describe("permissions", () => {
  it("lets Staff read the list and the detail but refuses every write with FORBIDDEN", async () => {
    const made = await createProduct(input());
    await staffSignOut();
    await signInAsStaff();
    expect((await listProductsAdmin()).total).toBe(41);
    expect((await getProductAdmin(made.id)).sku).toBe("AUR-0001");
    expect(await failure(createProduct(input({ sku: "AUR-0002", name: "Khác" })))).toMatchObject({ code: "FORBIDDEN" });
    expect(await failure(updateProduct(made.id, input({ name: "Đổi tên" })))).toMatchObject({ code: "FORBIDDEN" });
    expect(await failure(setProductVisibility(made.id, true))).toMatchObject({ code: "FORBIDDEN" });
    expect((await getProductAdmin(made.id)).name).toBe("Tai nghe Aurora X1");
  });

  it("needs a staff session: signed out is UNAUTHENTICATED, a customer session does not count", async () => {
    await staffSignOut();
    expect(await failure(listProductsAdmin())).toMatchObject({ code: "UNAUTHENTICATED" });
    await signInCustomer();
    expect(await failure(createProduct(input()))).toMatchObject({ code: "UNAUTHENTICATED" });
  });
});

describe("validation", () => {
  it("reports every problem per field in Vietnamese", async () => {
    const error = await failure(createProduct(input({ name: "  ", brand: "", categoryId: "", subcategoryId: "", sku: "ab", description: "", images: [], price: 0 })));
    expect(error.code).toBe("VALIDATION_FAILED");
    expect(error.details?.fields).toMatchObject({
      name: "Nhập tên sản phẩm.",
      brand: "Nhập thương hiệu.",
      category: "Chọn danh mục cho sản phẩm.",
      description: "Nhập mô tả chi tiết cho sản phẩm.",
      images: "Thêm ít nhất một ảnh hoặc dùng ảnh minh họa.",
    });
    expect(error.details?.fields?.sku).toMatch(/dài từ 3 đến 32/);
    expect(error.details?.fields?.price).toMatch(/1\.000₫ đến 999\.999\.999₫/);
  });

  it("checks the subcategory belongs to the category, and the SKU alphabet", async () => {
    expect((await failure(createProduct(input({ subcategoryId: "laptop-gaming" })))).details?.fields).toMatchObject({ subcategory: "Chọn danh mục con của danh mục này." });
    expect((await failure(createProduct(input({ sku: "có dấu!" })))).details?.fields?.sku).toMatch(/chữ cái không dấu/);
  });

  it("requires a whole-VND price and a sale price strictly below it", async () => {
    expect((await failure(createProduct(input({ price: 1234.5 })))).details?.fields?.price).toBeTruthy();
    expect((await failure(createProduct(input({ price: 1_000_000, salePrice: 1_000_000 })))).details?.fields?.salePrice).toBe("Giá khuyến mãi phải thấp hơn giá bán (1.000.000₫).");
    expect((await failure(createProduct(input({ price: 1_000_000, salePrice: 1_200_000 })))).details?.fields?.salePrice).toMatch(/thấp hơn giá bán/);
    expect((await failure(createProduct(input({ salePrice: 12.5 })))).details?.fields?.salePrice).toBeTruthy();
    await expect(createProduct(input({ price: 1_000_000, salePrice: 999_000 }))).resolves.toMatchObject({ price: 1_000_000, salePrice: 999_000 });
  });

  it("checks images and specs row by row", async () => {
    const error = await failure(createProduct(input({ images: [{ alt: "ok", url: "ftp://x" }, { alt: "" }], specs: [{ label: "", value: "x" }, { label: "RAM", value: "" }] })));
    expect(error.details?.fields).toMatchObject({ "images.1.alt": expect.any(String), "specs.0.label": "Nhập tên thông số.", "specs.1.value": "Nhập giá trị thông số." });
    expect(error.details?.fields?.["images.0.url"]).toMatch(/https/);
    // an https address and an app path are fine; a row left completely empty is dropped
    const ok = await createProduct(input({ images: [{ alt: "a", url: "https://example.com/a.jpg" }, { alt: "b", url: "/hinh/b.png" }], specs: [{ label: "", value: "" }, { label: "RAM", value: "16GB" }] }));
    expect(ok.specs.map((s) => s.label)).toEqual(["Thương hiệu", "RAM"]);
  });

  it("validates variants: groups, duplicates, own prices and at least one active", async () => {
    const same = [variant("AUR-0001-A", { "Màu sắc": "Đen" }), variant("AUR-0001-B", { "Màu sắc": "Đen" })];
    expect((await failure(createProduct(input({ variants: same })))).details?.fields?.variants).toMatch(/trùng tổ hợp/);
    const dupSku = [variant("AUR-0001-A", { "Màu sắc": "Đen" }), variant("aur-0001-a", { "Màu sắc": "Bạc" })];
    expect((await failure(createProduct(input({ variants: dupSku })))).details?.fields?.["variants.1.sku"]).toMatch(/trùng/);
    const bad = [variant("AUR-0001-A", { "Màu sắc": "Đen" }, { price: 500, salePrice: 100, stock: -1 })];
    expect((await failure(createProduct(input({ variants: bad })))).details?.fields).toMatchObject({ "variants.0.price": expect.any(String), "variants.0.stock": expect.any(String) });
    const off = [variant("AUR-0001-A", { "Màu sắc": "Đen" }, { active: false })];
    expect((await failure(createProduct(input({ variants: off })))).details?.fields?.variants).toBe("Cần ít nhất một phân loại đang bán.");
  });
});

describe("uniqueness", () => {
  it("refuses a SKU used by a seed product, a variant SKU of another product, and compares case-insensitively", async () => {
    const seed = PRODUCTS[0];
    expect(await failure(createProduct(input({ sku: seed.sku })))).toMatchObject({ code: "SKU_TAKEN", details: { fields: { sku: expect.stringMatching(/đã được dùng/) } } });
    const withVariants = PRODUCTS.find((p) => p.variants?.length)!;
    const taken = withVariants.variants![0].sku;
    expect(await failure(createProduct(input({ sku: taken.toLowerCase() })))).toMatchObject({ code: "SKU_TAKEN" });
    const error = await failure(createProduct(input({ variants: [variant(taken, { "Màu sắc": "Đen" })] })));
    expect(error).toMatchObject({ code: "SKU_TAKEN", details: { fields: { "variants.0.sku": expect.any(String) } } });
    // nothing was created
    expect((await listProductsAdmin()).total).toBe(40);
  });

  it("refuses a variant SKU equal to its own product SKU, and a second product with the same SKU", async () => {
    expect(await failure(createProduct(input({ variants: [variant("AUR-0001", { "Màu sắc": "Đen" })] })))).toMatchObject({ code: "SKU_TAKEN" });
    await createProduct(input());
    expect(await failure(createProduct(input({ name: "Khác", slug: "khac" })))).toMatchObject({ code: "SKU_TAKEN" });
  });

  it("refuses a slug used by any product, hidden ones included, and generates one from the name", async () => {
    const made = await createProduct(input());
    expect(made.slug).toBe("tai-nghe-aurora-x1");
    await setProductVisibility(made.id, true);
    expect(await failure(createProduct(input({ sku: "AUR-0002" })))).toMatchObject({ code: "SLUG_TAKEN", details: { fields: { slug: expect.stringMatching(/đã được dùng/) } } });
    expect(await failure(createProduct(input({ sku: "AUR-0002", slug: PRODUCTS[3].slug })))).toMatchObject({ code: "SLUG_TAKEN" });
    await expect(createProduct(input({ sku: "AUR-0002", slug: "tai-nghe-aurora-x2" }))).resolves.toMatchObject({ slug: "tai-nghe-aurora-x2" });
  });

  it("lets a product keep its own SKU and slug when it is saved again", async () => {
    const made = await createProduct(input());
    await expect(updateProduct(made.id, input({ name: "Tai nghe Aurora X1 mới", slug: made.slug }))).resolves.toMatchObject({ slug: made.slug, name: "Tai nghe Aurora X1 mới" });
  });

  it("suggests a free product SKU", async () => {
    const sku = await suggestProductSku();
    expect(sku).toMatch(/^SP-\d{5}$/);
    await expect(createProduct(input({ sku }))).resolves.toMatchObject({ sku });
  });
});

describe("creating a product", () => {
  it("shows a new product on the storefront at once: listing, search, facets, detail, available stock", async () => {
    const made = await createProduct(input({ salePrice: 1_090_000 }));
    expect(made).toMatchObject({ id: "p041", sku: "AUR-0001", hidden: false, listed: true, onHand: 12, salePrice: 1_090_000 });
    expect((await getProductBySlug("tai-nghe-aurora-x1"))?.name).toBe("Tai nghe Aurora X1");
    expect((await listProducts({ q: "aurora" })).items.map((p) => p.id)).toEqual(["p041"]);
    expect((await listProducts({ categorySlug: "dien-tu-am-thanh", subcategorySlug: "tai-nghe", limit: 100 })).items.some((p) => p.id === "p041")).toBe(true);
    expect((await getProductFacets({})).categories["dien-tu-am-thanh"]).toBe(PRODUCTS.filter((p) => p.categorySlug === "dien-tu-am-thanh").length + 1);
    expect(getAvailableUnits(getCatalogView().productById.get("p041")!)).toBe(12);
    expect((await listProducts({ sort: "newest", limit: 3 })).items[0].id).toBe("p041");
  });

  it("stores a clean record: trimmed text, the brand row first, line breaks kept, no stray keys", async () => {
    const made = await createProduct(input({ name: "  Tai nghe   Aurora X1 ", brand: " Aurora ", shortDescription: "  Gọn\r\nnhẹ ", description: "Dòng 1\r\nDòng 2  " }));
    expect(made).toMatchObject({ name: "Tai nghe Aurora X1", brand: "Aurora", shortDescription: "Gọn\nnhẹ", description: "Dòng 1\nDòng 2" });
    expect(made.specs[0]).toEqual({ label: "Thương hiệu", value: "Aurora" });
    const stored = getCatalogView().productById.get(made.id)!;
    expect(stored).toMatchObject({ soldCount: 0, stock: 12 });
    expect(stored.variants).toBeUndefined();
    expect(stored.createdAt).toBe("2026-12-12");
  });

  it("writes one Khởi tạo movement for the initial stock, none for a zero stock", async () => {
    await createProduct(input());
    expect(movements()).toEqual([expect.objectContaining({ id: "m1", productId: "p041", sku: "AUR-0001", before: 0, after: 12, delta: 12, reason: "INITIAL", by: "Lê Hoàng Nam", at: new Date(Date.UTC(2026, 11, 12, 3, 0, 0)).toISOString() })]);
    await createProduct(input({ sku: "AUR-0002", name: "Loa Aurora", stock: 0 }));
    expect(movements()).toHaveLength(1);
  });

  it("creates variants: concrete prices, the cheapest as the product's, stock summed, one movement per SKU", async () => {
    const made = await createProduct(input({ salePrice: 1_100_000, variants: [...colors, variant("AUR-0001-VAN", { "Màu sắc": "Vàng" }, { stock: 0 })] }));
    expect(made.variants.map((v) => [v.sku, v.price, v.salePrice, v.onHand])).toEqual([
      ["AUR-0001-DEN", 1_250_000, 1_100_000, 7],
      ["AUR-0001-BAC", 1_350_000, undefined, 3],
      ["AUR-0001-VAN", 1_250_000, 1_100_000, 0],
    ]);
    expect(made).toMatchObject({ price: 1_250_000, salePrice: 1_100_000, onHand: 10 });
    expect(getCatalogView().productById.get(made.id)!.stock).toBe(10);
    expect(movements().map((m) => [m.sku, m.after, m.reason])).toEqual([
      ["AUR-0001-DEN", 7, "INITIAL"],
      ["AUR-0001-BAC", 3, "INITIAL"],
    ]);
    expect((await getProductBySlug(made.slug))?.variants).toHaveLength(3);
  });

  it("uses a variant's own price and keeps its own sale price when it overrides the price", async () => {
    const made = await createProduct(input({ salePrice: 1_100_000, variants: [variant("AUR-0001-DEN", { Màu: "Đen" }), variant("AUR-0001-BAC", { Màu: "Bạc" }, { price: 2_000_000 }), variant("AUR-0001-VAN", { Màu: "Vàng" }, { price: 2_000_000, salePrice: 1_900_000 })] }));
    expect(made.variants.map((v) => [v.price, v.salePrice])).toEqual([[1_250_000, 1_100_000], [2_000_000, undefined], [2_000_000, 1_900_000]]);
  });
});

describe("editing a product", () => {
  it("changes the product everywhere it is read, but never its SKU", async () => {
    const made = await createProduct(input());
    const updated = await updateProduct(made.id, input({ name: "Tai nghe Aurora X2", slug: "tai-nghe-aurora-x2", price: 1_400_000, description: "Mới" }));
    expect(updated).toMatchObject({ id: made.id, sku: "AUR-0001", name: "Tai nghe Aurora X2", slug: "tai-nghe-aurora-x2", price: 1_400_000, description: "Mới" });
    expect(await getProductBySlug("tai-nghe-aurora-x1")).toBeUndefined();
    expect((await getProductBySlug("tai-nghe-aurora-x2"))?.price).toBe(1_400_000);
    expect(await failure(updateProduct(made.id, input({ sku: "AUR-9999" })))).toMatchObject({ code: "VALIDATION_FAILED", details: { fields: { sku: expect.stringMatching(/không đổi được/) } } });
    expect(await failure(updateProduct("p999", input()))).toMatchObject({ code: "VALIDATION_FAILED" });
    expect(movements()).toHaveLength(1);
  });

  it("does not change the stock of an existing product line (inventory does, 0020)", async () => {
    const made = await createProduct(input());
    const updated = await updateProduct(made.id, input({ stock: 999 }));
    expect(updated.onHand).toBe(12);
    expect(movements()).toHaveLength(1);
  });

  it("edits a seed product through a patch: new fields, a removed sale price, and reset restores the seed", async () => {
    const seed = PRODUCTS.find((p) => p.salePrice !== undefined && !p.variants)!;
    const before = await getProductAdmin(seed.id);
    await updateProduct(seed.id, { ...input({ sku: seed.sku, name: "Tên mới", slug: "ten-moi", categoryId: before.categoryId, subcategoryId: before.subcategoryId, price: 777_000 }), salePrice: undefined });
    const view = getCatalogView().productById.get(seed.id)!;
    expect(view).toMatchObject({ name: "Tên mới", slug: "ten-moi", price: 777_000, stock: seed.stock, soldCount: seed.soldCount });
    expect(view.salePrice).toBeUndefined();
    expect(view.categorySlug).toBe(seed.categorySlug);
    expect((await getProductBySlug("ten-moi"))?.id).toBe(seed.id);
    await resetCatalogToSeed();
    expect(getCatalogView().productById.get(seed.id)).toBe(PRODUCTS.find((p) => p.id === seed.id));
  });

  it("keeps a product filed under the same category when the category's slug changes", async () => {
    const { updateCategory } = await import("./catalogAdmin");
    const made = await createProduct(input());
    await updateCategory("dien-tu-am-thanh", { slug: "am-thanh" });
    expect(await getProductAdmin(made.id)).toMatchObject({ categoryId: "dien-tu-am-thanh", subcategoryId: "tai-nghe" });
    expect(getCatalogView().productById.get(made.id)!.categorySlug).toBe("am-thanh");
    await expect(updateProduct(made.id, input({ name: "Đổi tên" }))).resolves.toMatchObject({ categoryId: "dien-tu-am-thanh" });
  });
});

describe("price changes affect only future orders", () => {
  it("leaves an existing order and its snapshot untouched and prices the next quote at the new price", async () => {
    const made = await createProduct(input({ salePrice: 1_090_000 }));
    const address = await signInCustomer();
    const order = await placeOrder({ lines: [{ productId: made.id, quantity: 2 }], addressId: address.id, paymentMethod: "COD", idempotencyKey: "k-price-1" });
    const snapshot = JSON.stringify(await getOrder(order.code));
    expect(order.lines[0]).toMatchObject({ unitPrice: 1_090_000, listPrice: 1_250_000, lineTotal: 2_180_000 });

    await staffSignOut();
    await signInAsAdmin();
    await updateProduct(made.id, input({ price: 2_000_000 }));

    await staffSignOut();
    expect(JSON.stringify(await getOrder(order.code))).toBe(snapshot);
    expect((await quoteOrder({ lines: [{ productId: made.id, quantity: 1 }] })).lines[0]).toMatchObject({ unitPrice: 2_000_000, listPrice: 2_000_000 });
    expect((await getOrder(order.code)).total).toBe(order.total);
  });
});

describe("hiding and showing", () => {
  it("removes the product from listing, search, facets, detail, related and cart lookups, and keeps it in the admin list", async () => {
    const seed = PRODUCTS.find((p) => p.categorySlug === "laptop" && !p.variants)!;
    const facetBefore = (await getProductFacets({})).categories.laptop;
    const hidden = await setProductVisibility(seed.id, true);
    expect(hidden).toMatchObject({ hidden: true, listed: false, hiddenByCategory: false });
    expect((await listProducts({ categorySlug: "laptop", limit: 100 })).items.some((p) => p.id === seed.id)).toBe(false);
    expect((await listProducts({ q: seed.name })).items.some((p) => p.id === seed.id)).toBe(false);
    expect((await getProductFacets({})).categories.laptop).toBe(facetBefore - 1);
    expect(await getProductBySlug(seed.slug)).toBeUndefined();
    expect((await getProductsByIds([seed.id])).length).toBe(0);
    const other = PRODUCTS.find((p) => p.categorySlug === "laptop" && p.id !== seed.id)!;
    expect((await listRelatedProducts(other.slug, 40)).some((p) => p.id === seed.id)).toBe(false);
    const row = (await listProductsAdmin({ q: seed.sku })).items[0];
    expect(row).toMatchObject({ id: seed.id, hidden: true, listed: false });
    expect(await getProductAdmin(seed.id)).toMatchObject({ hidden: true });
    expect((await getDashboardStats()).hiddenProducts).toBe(1);

    await setProductVisibility(seed.id, false);
    expect((await getProductBySlug(seed.slug))?.id).toBe(seed.id);
    expect((await getDashboardStats()).hiddenProducts).toBe(0);
  });

  it("hides an added product and shows it again", async () => {
    const made = await createProduct(input());
    await setProductVisibility(made.id, true);
    expect(await getProductBySlug(made.slug)).toBeUndefined();
    expect(getCatalogView().productById.get(made.id)).toBeDefined();
    await setProductVisibility(made.id, false);
    expect((await getProductBySlug(made.slug))?.id).toBe(made.id);
  });

  it("marks a product hidden by its category separately from one hidden itself", async () => {
    const seed = PRODUCTS.find((p) => p.categorySlug === "laptop")!;
    await setCategoryVisibility("laptop", true);
    const row = (await listProductsAdmin({ q: seed.sku })).items[0];
    expect(row).toMatchObject({ hidden: false, listed: false, hiddenByCategory: true });
    expect((await listProductsAdmin({ visibility: "hidden", limit: 100 })).items.some((r) => r.id === seed.id)).toBe(true);
  });

  it("refuses new orders for it, leaves a placed order intact, and keeps counting its holds", async () => {
    const made = await createProduct(input());
    const address = await signInCustomer();
    const order = await placeOrder({ lines: [{ productId: made.id, quantity: 3 }], addressId: address.id, paymentMethod: "COD", idempotencyKey: "k-hide-9" });
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    const snapshot = JSON.stringify(order.lines);
    await staffSignOut();
    await signInAsAdmin();
    expect((await getProductAdmin(made.id)).reservations).toEqual({ orders: 1, units: 3 });
    await setProductVisibility(made.id, true);
    expect((await getProductAdmin(made.id)).reservations).toEqual({ orders: 1, units: 3 });
    expect((await listProductsAdmin({ q: made.sku })).items[0]).toMatchObject({ reserved: 3, available: 9, reservations: { orders: 1, units: 3 } });
    expect(JSON.stringify((await getOrder(order.code)).lines)).toBe(snapshot);
    expect(await failure(quoteOrder({ lines: [{ productId: made.id, quantity: 1 }] }))).toMatchObject({ code: "PRODUCT_NOT_FOUND" });
    // releasing the hold (cancel) frees the units while the product stays hidden
    await cancelOrder(order.code);
    expect((await getProductAdmin(made.id)).reservations).toEqual({ orders: 0, units: 0 });
  });
});

describe("variants of an existing product", () => {
  async function productWithVariants(): Promise<AdminProduct> {
    return createProduct(input({ variants: colors }));
  }

  it("adds a variant with initial stock (a Khởi tạo line) and keeps the others' stock", async () => {
    const made = await productWithVariants();
    const next = await updateProduct(made.id, input({ variants: [...colors, variant("AUR-0001-VAN", { "Màu sắc": "Vàng" }, { stock: 4 })] }));
    expect(next.variants.map((v) => [v.sku, v.onHand])).toEqual([["AUR-0001-DEN", 7], ["AUR-0001-BAC", 3], ["AUR-0001-VAN", 4]]);
    expect(movements().at(-1)).toMatchObject({ sku: "AUR-0001-VAN", after: 4, reason: "INITIAL" });
    // an existing variant ignores a different initial stock
    const again = await updateProduct(made.id, input({ variants: [{ ...colors[0], stock: 500 }, colors[1], variant("AUR-0001-VAN", { "Màu sắc": "Vàng" }, { stock: 4 })] }));
    expect(again.variants[0].onHand).toBe(7);
  });

  it("removes a variant nobody ordered, but refuses to remove one that is in an order, and names it", async () => {
    const made = await productWithVariants();
    const address = await signInCustomer();
    await placeOrder({ lines: [{ productId: made.id, variantSku: "AUR-0001-BAC", quantity: 1 }], addressId: address.id, paymentMethod: "COD", idempotencyKey: "k-var-1" });
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    await staffSignOut();
    await signInAsAdmin();

    expect((await getProductAdmin(made.id)).variants.map((v) => [v.sku, v.usage])).toEqual([["AUR-0001-DEN", { orders: 0, reserved: 0 }], ["AUR-0001-BAC", { orders: 1, reserved: 1 }]]);
    const refused = await failure(updateProduct(made.id, input({ variants: [colors[0]] })));
    expect(refused).toMatchObject({ code: "VALIDATION_FAILED", details: { variantsInUse: ["AUR-0001-BAC"] } });
    expect(refused.details?.fields?.variants).toMatch(/AUR-0001-BAC.*thay vì xóa/);
    expect((await getProductAdmin(made.id)).variants).toHaveLength(2);

    const next = await updateProduct(made.id, input({ variants: [colors[1], variant("AUR-0001-VAN", { "Màu sắc": "Vàng" })] }));
    expect(next.variants.map((v) => v.sku)).toEqual(["AUR-0001-BAC", "AUR-0001-VAN"]);
  });

  it("refuses removing a variant after the order has been cancelled too (any order counts)", async () => {
    const made = await productWithVariants();
    const address = await signInCustomer();
    const order = await placeOrder({ lines: [{ productId: made.id, variantSku: "AUR-0001-DEN", quantity: 1 }], addressId: address.id, paymentMethod: "COD", idempotencyKey: "k-var-2" });
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    await cancelOrder(order.code);
    await staffSignOut();
    await signInAsAdmin();
    expect(await failure(updateProduct(made.id, input({ variants: [colors[1]] })))).toMatchObject({ details: { variantsInUse: ["AUR-0001-DEN"] } });
  });

  it("deactivates a variant instead: gone from the storefront, new quotes refused, orders and stock untouched", async () => {
    const made = await productWithVariants();
    const address = await signInCustomer();
    const order = await placeOrder({ lines: [{ productId: made.id, variantSku: "AUR-0001-BAC", quantity: 1 }], addressId: address.id, paymentMethod: "COD", idempotencyKey: "k-var-3" });
    const snapshot = JSON.stringify(order.lines);
    await staffSignOut();
    await signInAsAdmin();
    const next = await updateProduct(made.id, input({ variants: [colors[0], { ...colors[1], active: false }] }));
    expect(next.variants.find((v) => v.sku === "AUR-0001-BAC")).toMatchObject({ active: false, onHand: 3 });
    expect((await getProductBySlug(made.slug))?.variants?.map((v) => v.sku)).toEqual(["AUR-0001-DEN"]);
    expect((await getProductBySlug(made.slug))?.stock).toBe(7);
    expect(await failure(quoteOrder({ lines: [{ productId: made.id, variantSku: "AUR-0001-BAC", quantity: 1 }] }))).toMatchObject({ code: "VARIANT_NOT_FOUND" });
    await expect(quoteOrder({ lines: [{ productId: made.id, variantSku: "AUR-0001-DEN", quantity: 1 }] })).resolves.toBeTruthy();
    expect(JSON.stringify((await getOrder(order.code)).lines)).toBe(snapshot);
    expect((await listProductsAdmin({ q: made.sku })).items[0]).toMatchObject({ variantCount: 1, onHand: 7 });
    // all inactive is refused, and turning it back on sells it again
    expect((await failure(updateProduct(made.id, input({ variants: colors.map((v) => ({ ...v, active: false })) })))).details?.fields?.variants).toBe("Cần ít nhất một phân loại đang bán.");
    await updateProduct(made.id, input({ variants: colors }));
    expect((await getProductBySlug(made.slug))?.variants).toHaveLength(2);
  });

  it("refuses to switch between with and without variants once the product is in an order", async () => {
    const plain = await createProduct(input({ sku: "AUR-0005", name: "Không biến thể" }));
    const address = await signInCustomer();
    await placeOrder({ lines: [{ productId: plain.id, quantity: 1 }], addressId: address.id, paymentMethod: "COD", idempotencyKey: "k-var-4" });
    await staffSignOut();
    await signInAsAdmin();
    expect((await failure(updateProduct(plain.id, input({ sku: "AUR-0005", name: "Không biến thể", variants: [variant("AUR-0005-A", { Màu: "Đen" })] })))).details?.fields?.variants).toMatch(/không thể chuyển/);
    // without orders it is allowed, in both directions
    const free = await createProduct(input({ sku: "AUR-0006", name: "Tự do" }));
    const withVariants = await updateProduct(free.id, input({ sku: "AUR-0006", name: "Tự do", variants: [variant("AUR-0006-A", { Màu: "Đen" }, { stock: 9 })] }));
    expect(withVariants).toMatchObject({ onHand: 9 });
    const back = await updateProduct(free.id, input({ sku: "AUR-0006", name: "Tự do", stock: 9 }));
    expect(back).toMatchObject({ variants: [], onHand: 9 });
    expect(getCatalogView().productById.get(free.id)!.variants).toBeUndefined();
  });
});

describe("the admin list", () => {
  it("lists every product (hidden ones too), newest first, with reservation-aware stock", async () => {
    const page = await listProductsAdmin();
    expect(page.total).toBe(40);
    expect(page.items).toHaveLength(20);
    const out = (await listProductsAdmin({ stock: "OUT_OF_STOCK", limit: 100 })).items;
    expect(out.length).toBeGreaterThan(0);
    expect(out.every((r) => r.available === 0 && r.stockStatus === "OUT_OF_STOCK")).toBe(true);
    const low = (await listProductsAdmin({ stock: "LOW_STOCK", limit: 100 })).items;
    expect(low.every((r) => r.available >= 1 && r.available <= 4)).toBe(true);
    expect(out.length + low.length + (await listProductsAdmin({ stock: "IN_STOCK", limit: 100 })).total).toBe(40);
  });

  it("searches by name, brand, product SKU and any variant SKU, ignoring case and diacritics", async () => {
    const withVariants = PRODUCTS.find((p) => p.variants?.length)!;
    expect((await listProductsAdmin({ q: withVariants.variants![1].sku.toLowerCase() })).items.map((r) => r.id)).toContain(withVariants.id);
    expect((await listProductsAdmin({ q: PRODUCTS[0].sku })).items[0].id).toBe(PRODUCTS[0].id);
    expect((await listProductsAdmin({ q: "ĐẮC NHÂN TÂM" })).items.some((r) => r.name.includes("Đắc nhân tâm"))).toBe(true);
    expect((await listProductsAdmin({ q: "khongtontai" })).total).toBe(0);
  });

  it("filters by category, subcategory, visibility; sorts by name and price; pages", async () => {
    const laptops = (await listProductsAdmin({ categoryId: "laptop", limit: 100 })).items;
    expect(laptops).toHaveLength(PRODUCTS.filter((p) => p.categorySlug === "laptop").length);
    const gaming = (await listProductsAdmin({ categoryId: "laptop", subcategoryId: "laptop-gaming", limit: 100 })).items;
    expect(gaming.every((r) => r.subcategoryId === "laptop-gaming")).toBe(true);
    await setProductVisibility(laptops[0].id, true);
    expect((await listProductsAdmin({ visibility: "hidden" })).items.map((r) => r.id)).toEqual([laptops[0].id]);
    expect((await listProductsAdmin({ visibility: "visible", limit: 100 })).total).toBe(39);
    const byName = (await listProductsAdmin({ sort: "name", limit: 100 })).items.map((r) => r.name);
    expect(byName).toEqual([...byName].sort((a, b) => a.localeCompare(b, "vi")));
    const prices = (await listProductsAdmin({ sort: "price-asc", limit: 100 })).items.map((r) => r.salePrice ?? r.price);
    expect(prices).toEqual([...prices].sort((a, b) => a - b));
    const second = await listProductsAdmin({ sort: "name", offset: 20, limit: 20 });
    expect(second.items).toHaveLength(20);
    expect(second.items[0].name).toBe(byName[20]);
  });

  it("shows the sale price only when it is below the price, and counts active variants", async () => {
    const made = await createProduct(input({ price: 1_000_000, salePrice: 900_000, variants: [...colors, variant("AUR-0001-VAN", { "Màu sắc": "Vàng" }, { active: false })] }));
    const row = (await listProductsAdmin({ q: made.sku })).items[0];
    expect(row).toMatchObject({ variantCount: 2, price: 1_000_000, salePrice: 900_000, onHand: 10 });
  });
});
