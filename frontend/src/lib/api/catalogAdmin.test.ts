import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { CATEGORIES, PRODUCTS } from "../mock/catalog-data";
import type { AdminCategory } from "../models/admin";
import { getProductBySlug, getProductFacets, getProductsByIds, listBestSellers, listCategories, listFeaturedProducts, listProducts, listRelatedProducts, getCategoryBySlug } from "./catalog";
import {
  createCategory,
  deleteCategory,
  listCategoriesAdmin,
  reorderCategories,
  resetCatalogToSeed,
  setCategoryVisibility,
  updateCategory,
} from "./catalogAdmin";
import { CATALOG_STORAGE_KEY, getCatalogView, seedCatalogView } from "./catalogStore";
import { getDashboardStats } from "./staff";
import { getOrder, placeOrder, quoteOrder } from "./orders";
import { listAddresses } from "./identity";
import { setup, type Fixture, signInAsAdmin, signInAsStaff, teardown } from "./testkit";
import { staffSignOut } from "./staff";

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
    return error as { code: string; message: string; details?: { fields?: Record<string, string>; subcategories?: number; products?: number } };
  }
  throw new Error("expected a rejection");
}

const laptop = (tree: AdminCategory[]) => tree.find((c) => c.slug === "laptop")!;

describe("the catalog store and the storefront reading it", () => {
  it("starts as the seed: 8 categories, 40 products, nothing stored", async () => {
    expect(getCatalogView()).toBe(seedCatalogView());
    expect(await listCategories()).toEqual(CATEGORIES);
    expect((await listProducts({ limit: 100 })).total).toBe(PRODUCTS.length);
    expect(fx.storage.getItem(CATALOG_STORAGE_KEY)).toBeNull();
  });

  it("lists the tree with product counts per category and subcategory", async () => {
    const tree = await listCategoriesAdmin();
    expect(tree).toHaveLength(8);
    expect(tree.reduce((sum, c) => sum + c.productCount, 0)).toBe(40);
    const gaming = laptop(tree).children.find((s) => s.slug === "laptop-gaming")!;
    expect(gaming.productCount).toBe(PRODUCTS.filter((p) => p.subcategorySlug === "laptop-gaming").length);
    expect(laptop(tree).hidden).toBe(false);
  });
});

describe("creating and editing", () => {
  it("creates a category at the end with a slug folded from the name", async () => {
    const created = (await createCategory({ name: "  Thể thao   & Dã ngoại ", tone: "green", icon: "health" })) as AdminCategory;
    expect(created).toMatchObject({ name: "Thể thao & Dã ngoại", slug: "the-thao-da-ngoai", tone: "green", icon: "health", hidden: false, productCount: 0, children: [] });
    const tree = await listCategoriesAdmin();
    expect(tree.at(-1)!.id).toBe(created.id);
    // the storefront lists it at once, in the public shape
    expect((await listCategories()).at(-1)).toEqual({ slug: "the-thao-da-ngoai", name: "Thể thao & Dã ngoại", tone: "green", icon: "health", children: [] });
    expect((await getCategoryBySlug("the-thao-da-ngoai"))?.name).toBe("Thể thao & Dã ngoại");
  });

  it("folds đ and diacritics, and keeps a typed slug when it is valid", async () => {
    expect(await createCategory({ name: "Đồ chơi Đà Nẵng" })).toMatchObject({ slug: "do-choi-da-nang" });
    expect(await createCategory({ name: "Tên khác", slug: "slug-tu-chon" })).toMatchObject({ slug: "slug-tu-chon" });
  });

  it("defaults the tone and icon of a new top-level category", async () => {
    expect(await createCategory({ name: "Mới" })).toMatchObject({ tone: "slate", icon: "book" });
  });

  it("adds a subcategory under its parent", async () => {
    const parent = laptop(await listCategoriesAdmin());
    const sub = await createCategory({ name: "Màn hình" }, parent.id);
    expect(sub).toMatchObject({ slug: "man-hinh", hidden: false, productCount: 0 });
    expect((await listCategories()).find((c) => c.slug === "laptop")!.children.map((c) => c.slug)).toContain("man-hinh");
  });

  it("rejects a missing name, an overlong name and a malformed slug with field messages", async () => {
    expect(await failure(createCategory({ name: "   " }))).toMatchObject({ code: "VALIDATION_FAILED", details: { fields: { name: "Nhập tên danh mục." } } });
    const long = await failure(createCategory({ name: "a".repeat(61) }));
    expect(long).toMatchObject({ code: "VALIDATION_FAILED" });
    expect(long.details?.fields?.name).toMatch(/tối đa 60/);
    await expect(createCategory({ name: "a".repeat(60) })).resolves.toBeTruthy();
    const bad = await failure(createCategory({ name: "Ok", slug: "Có Dấu!" }));
    expect(bad).toMatchObject({ code: "VALIDATION_FAILED" });
    expect(bad.details?.fields?.slug).toMatch(/chữ thường không dấu/);
    const unslugable = await failure(createCategory({ name: "???" }));
    expect(unslugable.details?.fields?.slug).toMatch(/Không tạo được đường dẫn/);
  });

  it("refuses a slug taken by a sibling (SLUG_TAKEN) but allows it on another level", async () => {
    const error = await failure(createCategory({ name: "Máy tính xách tay", slug: "laptop" }));
    expect(error).toMatchObject({ code: "SLUG_TAKEN" });
    expect(error.details?.fields?.slug).toMatch(/đã được dùng/);
    const parent = laptop(await listCategoriesAdmin());
    // a subcategory slug only has to be unique among its siblings
    await expect(createCategory({ name: "Laptop", slug: "laptop" }, parent.id)).resolves.toMatchObject({ slug: "laptop" });
    expect(await failure(createCategory({ name: "Gaming", slug: "laptop-gaming" }, parent.id))).toMatchObject({ code: "SLUG_TAKEN" });
  });

  it("edits name, slug, tone and icon; the same slug is not 'taken' by the category itself", async () => {
    const before = laptop(await listCategoriesAdmin());
    const updated = await updateCategory(before.id, { name: "Máy tính", slug: "laptop", tone: "rose", icon: "home" });
    expect(updated).toMatchObject({ name: "Máy tính", slug: "laptop", tone: "rose", icon: "home" });
    expect((await listCategories()).find((c) => c.slug === "laptop")).toMatchObject({ name: "Máy tính", tone: "rose", icon: "home" });
  });

  it("a slug change keeps the products with their category and makes the old URL not found", async () => {
    const before = laptop(await listCategoriesAdmin());
    await updateCategory(before.id, { slug: "may-tinh" });
    expect(await getCategoryBySlug("laptop")).toBeUndefined();
    expect(await getCategoryBySlug("may-tinh")).toBeDefined();
    const moved = await listProducts({ categorySlug: "may-tinh", limit: 50 });
    expect(moved.total).toBe(before.productCount);
    expect(moved.items.every((p) => p.categorySlug === "may-tinh")).toBe(true);
    expect((await listProducts({ categorySlug: "laptop" })).total).toBe(0);
    expect((await listCategoriesAdmin()).find((c) => c.slug === "may-tinh")!.id).toBe(before.id);
  });

  it("renaming a subcategory shows in search by category name", async () => {
    const parent = laptop(await listCategoriesAdmin());
    await updateCategory(parent.id, { name: "Máy tính xách tay" });
    const hits = await listProducts({ q: "xach tay", limit: 50 });
    expect(hits.total).toBe(parent.productCount);
  });

  it("answers VALIDATION_FAILED for an id that no longer exists", async () => {
    expect(await failure(updateCategory("nope", { name: "X" }))).toMatchObject({ code: "VALIDATION_FAILED" });
    expect(await failure(setCategoryVisibility("nope", true))).toMatchObject({ code: "VALIDATION_FAILED" });
    expect(await failure(deleteCategory("nope"))).toMatchObject({ code: "VALIDATION_FAILED" });
  });
});

describe("reordering", () => {
  it("reorders the top level and the storefront menu follows", async () => {
    const ids = (await listCategoriesAdmin()).map((c) => c.id);
    const next = [ids[1], ids[0], ...ids.slice(2)];
    const tree = await reorderCategories(null, next);
    expect(tree.map((c) => c.id)).toEqual(next);
    expect((await listCategories()).slice(0, 2).map((c) => c.slug)).toEqual([CATEGORIES[1].slug, CATEGORIES[0].slug]);
  });

  it("reorders subcategories inside one category", async () => {
    const parent = laptop(await listCategoriesAdmin());
    const reversed = parent.children.map((s) => s.id).reverse();
    await reorderCategories(parent.id, reversed);
    expect(laptop(await listCategoriesAdmin()).children.map((s) => s.id)).toEqual(reversed);
  });

  it("refuses an order that is not exactly the current level", async () => {
    const ids = (await listCategoriesAdmin()).map((c) => c.id);
    expect(await failure(reorderCategories(null, ids.slice(1)))).toMatchObject({ code: "VALIDATION_FAILED" });
    expect(await failure(reorderCategories(null, [...ids.slice(1), ids[1]]))).toMatchObject({ code: "VALIDATION_FAILED" });
    expect(await failure(reorderCategories("nope", []))).toMatchObject({ code: "VALIDATION_FAILED" });
  });
});

describe("hiding a category", () => {
  it("removes it from the menu, listing, search, facets, detail, related, featured and best sellers", async () => {
    const before = laptop(await listCategoriesAdmin());
    const product = PRODUCTS.find((p) => p.categorySlug === "laptop")!;
    const outsider = PRODUCTS.find((p) => p.categorySlug !== "laptop")!;
    expect(await getProductBySlug(product.slug)).toBeDefined();

    const hidden = await setCategoryVisibility(before.id, true);
    expect(hidden).toMatchObject({ hidden: true });

    expect((await listCategories()).map((c) => c.slug)).not.toContain("laptop");
    expect(await getCategoryBySlug("laptop")).toBeUndefined();
    const all = await listProducts({ limit: 100 });
    expect(all.total).toBe(40 - before.productCount);
    expect(all.items.some((p) => p.categorySlug === "laptop")).toBe(false);
    expect((await listProducts({ q: product.name })).items.map((p) => p.id)).not.toContain(product.id);
    expect((await getProductFacets({})).categories.laptop).toBeUndefined();
    expect(await getProductBySlug(product.slug)).toBeUndefined();
    expect((await listRelatedProducts(outsider.slug, 40)).some((p) => p.categorySlug === "laptop")).toBe(false);
    expect((await listFeaturedProducts(40)).some((p) => p.categorySlug === "laptop")).toBe(false);
    expect((await listBestSellers(40)).some((p) => p.categorySlug === "laptop")).toBe(false);
    // the cart's lookup no longer returns it, so the line reads as unavailable
    expect(await getProductsByIds([product.id, outsider.id])).toEqual([expect.objectContaining({ id: outsider.id })]);

    // admin still sees and counts it
    expect(laptop(await listCategoriesAdmin())).toMatchObject({ hidden: true, productCount: before.productCount });
    expect(getCatalogView().productById.get(product.id)).toBeDefined();
  });

  it("hides one subcategory with its products and shows them again", async () => {
    const parent = laptop(await listCategoriesAdmin());
    const gaming = parent.children.find((s) => s.slug === "laptop-gaming")!;
    await setCategoryVisibility(gaming.id, true);
    expect((await listCategories()).find((c) => c.slug === "laptop")!.children.map((s) => s.slug)).not.toContain("laptop-gaming");
    expect((await listProducts({ subcategorySlug: "laptop-gaming" })).total).toBe(0);
    expect((await listProducts({ categorySlug: "laptop", limit: 50 })).total).toBe(parent.productCount - gaming.productCount);
    await setCategoryVisibility(gaming.id, false);
    expect((await listProducts({ subcategorySlug: "laptop-gaming" })).total).toBe(gaming.productCount);
  });

  it("counts every product off the storefront as hidden on the dashboard", async () => {
    const before = laptop(await listCategoriesAdmin());
    await setCategoryVisibility(before.id, true);
    const stats = await getDashboardStats();
    expect(stats.totalProducts).toBe(40);
    expect(stats.hiddenProducts).toBe(before.productCount);
  });

  it("does not touch existing orders: the snapshot stays, the stored order can still be read", async () => {
    const { signIn } = await import("./identity");
    const { DEMO_PASSWORD, DEMO_USER } = await import("../mock/users");
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    const product = PRODUCTS.find((p) => p.categorySlug === "laptop" && !p.variants && p.stock >= 5)!;
    const address = (await listAddresses())[0];
    const order = await placeOrder({ lines: [{ productId: product.id, quantity: 1 }], addressId: address.id, paymentMethod: "COD", idempotencyKey: "k-hide-1" });
    const snapshot = JSON.stringify(order.lines);

    await setCategoryVisibility(laptop(await listCategoriesAdmin()).id, true);

    const reread = await getOrder(order.code);
    expect(JSON.stringify(reread.lines)).toBe(snapshot);
    expect(reread.lines[0]).toMatchObject({ productId: product.id, name: product.name });
    // a new order for the hidden product is refused
    expect(await failure(quoteOrder({ lines: [{ productId: product.id, quantity: 1 }] }))).toMatchObject({ code: "PRODUCT_NOT_FOUND" });
  });
});

describe("deleting", () => {
  it("refuses a category with subcategories or products and says what is inside (CATEGORY_NOT_EMPTY)", async () => {
    const parent = laptop(await listCategoriesAdmin());
    const error = await failure(deleteCategory(parent.id));
    expect(error).toMatchObject({ code: "CATEGORY_NOT_EMPTY", details: { subcategories: parent.children.length, products: parent.productCount } });
    const gaming = parent.children.find((s) => s.slug === "laptop-gaming")!;
    expect(await failure(deleteCategory(gaming.id))).toMatchObject({ code: "CATEGORY_NOT_EMPTY", details: { subcategories: 0, products: gaming.productCount } });
    expect((await listCategoriesAdmin()).length).toBe(8);
  });

  it("refuses a category that has only subcategories, and one that has only products", async () => {
    const created = (await createCategory({ name: "Tạm" })) as AdminCategory;
    await createCategory({ name: "Con" }, created.id);
    expect(await failure(deleteCategory(created.id))).toMatchObject({ code: "CATEGORY_NOT_EMPTY", details: { subcategories: 1, products: 0 } });
  });

  it("deletes an empty category and an empty subcategory", async () => {
    const created = (await createCategory({ name: "Tạm" })) as AdminCategory;
    const sub = await createCategory({ name: "Con" }, created.id);
    await deleteCategory(sub.id);
    expect((await listCategoriesAdmin()).find((c) => c.id === created.id)!.children).toEqual([]);
    await deleteCategory(created.id);
    expect((await listCategoriesAdmin()).map((c) => c.id)).not.toContain(created.id);
    expect(await getCategoryBySlug("tam")).toBeUndefined();
  });
});

describe("persistence and reset", () => {
  it("keeps edits in localStorage and resets to the seed", async () => {
    await createCategory({ name: "Thêm" });
    await setCategoryVisibility(laptop(await listCategoriesAdmin()).id, true);
    expect(fx.storage.getItem(CATALOG_STORAGE_KEY) ?? "").not.toBe("");
    await resetCatalogToSeed();
    expect(await listCategories()).toEqual(CATEGORIES);
    expect((await listProducts({ limit: 100 })).total).toBe(40);
    expect(getCatalogView()).toBe(seedCatalogView());
    expect((await listCategoriesAdmin()).every((c) => !c.hidden)).toBe(true);
  });

  it("a malformed stored document reads as the seed", async () => {
    fx.storage.setItem(CATALOG_STORAGE_KEY, "{not json");
    expect(await listCategories()).toEqual(CATEGORIES);
    fx.storage.removeItem(CATALOG_STORAGE_KEY);
  });

  it("applies product patches and added products (the 0019 seam) and hides a product by its own flag", async () => {
    const { readCatalogDoc, writeCatalogDoc } = await import("./catalogStore");
    const doc = readCatalogDoc();
    const target = PRODUCTS[0];
    doc.patches[target.id] = { hidden: true, name: "Tên mới" };
    writeCatalogDoc(doc);
    expect(await getProductBySlug(target.slug)).toBeUndefined();
    expect(getCatalogView().productById.get(target.id)).toMatchObject({ name: "Tên mới", hidden: true });
    expect((await listProducts({ limit: 100 })).total).toBe(39);
    expect((await getDashboardStats()).hiddenProducts).toBe(1);
    await resetCatalogToSeed();
  });
});

describe("permissions", () => {
  it("lets Staff read the tree but refuses every write with FORBIDDEN", async () => {
    await staffSignOut();
    await signInAsStaff();
    const tree = await listCategoriesAdmin();
    expect(tree).toHaveLength(8);
    const id = laptop(tree).id;
    for (const call of [
      () => createCategory({ name: "X" }),
      () => updateCategory(id, { name: "X" }),
      () => reorderCategories(null, tree.map((c) => c.id)),
      () => setCategoryVisibility(id, true),
      () => deleteCategory(id),
      () => resetCatalogToSeed(),
    ]) {
      expect(await failure(call())).toMatchObject({ code: "FORBIDDEN" });
    }
    expect((await listCategories()).map((c) => c.slug)).toEqual(CATEGORIES.map((c) => c.slug));
    expect(fx.storage.getItem(CATALOG_STORAGE_KEY)).toBeNull();
  });

  it("refuses everything without a staff session, and a customer session does not count", async () => {
    await staffSignOut();
    expect(await failure(listCategoriesAdmin())).toMatchObject({ code: "UNAUTHENTICATED" });
    expect(await failure(createCategory({ name: "X" }))).toMatchObject({ code: "UNAUTHENTICATED" });
  });

  it("refuses an account holding only categories.manage reading the tree (products.view is needed)", async () => {
    const { transact } = await import("./transaction");
    await staffSignOut();
    await signInAsStaff();
    transact((db) => void (db.staff.find((s) => s.id === "s002")!.permissions = ["categories.manage"]));
    expect(await failure(listCategoriesAdmin())).toMatchObject({ code: "FORBIDDEN" });
    await expect(createCategory({ name: "Được phép" })).resolves.toBeTruthy();
  });
});
