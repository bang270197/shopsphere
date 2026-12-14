import type { AdminCategory, AdminSubcategory, CategoryFieldErrors, CategoryInput, CategoryNotEmptyDetails, CategoryUpdate } from "../models/admin";
import { ART_ICONS, DEFAULT_ICON, DEFAULT_TONE, SLUG_TAKEN_MESSAGE, TONES, cleanName, effectiveSlug, validateName, validateSlug } from "./categoryRules";
import {
  getCatalogView,
  readCatalogDoc,
  resetCatalog,
  writeCatalogDoc,
  type CatalogDoc,
  type CatalogView,
  type StoredCategory,
  type StoredSubcategory,
} from "./catalogStore";
import { commerceError } from "./commerceErrors";
import { readDb } from "./mockDb";
import { requireStaffCan } from "./staff";

/**
 * Mock back-office adapter for categories (ticket 0018). Every function re-checks the staff permission through
 * `requireStaffCan` (`products.view` to read, `categories.manage` to change) and throws a typed error:
 * `FORBIDDEN`, `VALIDATION_FAILED` (details: `{ fields }`), `SLUG_TAKEN` (details: `{ fields: { slug } }`) and
 * `CATEGORY_NOT_EMPTY` (details: `{ subcategories, products }`). Changes go to the persisted catalog store, which the
 * storefront adapter reads, so a hidden category leaves the menu and listings at once while existing orders and
 * carts keep working (order snapshots are untouched; cart lines read as unavailable).
 */

function toSub(view: CatalogView, s: StoredSubcategory): AdminSubcategory {
  return { id: s.id, slug: s.slug, name: s.name, hidden: s.hidden, productCount: view.productCounts.get(s.id) ?? 0 };
}

function toCategory(view: CatalogView, c: StoredCategory): AdminCategory {
  return { ...toSub(view, c), tone: c.tone, icon: c.icon, children: c.children.map((s) => toSub(view, s)) };
}

const fail = (fields: CategoryFieldErrors["fields"], message = "Vui lòng kiểm tra lại các trường được đánh dấu.") => commerceError("VALIDATION_FAILED", message, { fields } satisfies CategoryFieldErrors);
const notFound = () => commerceError("VALIDATION_FAILED", "Không tìm thấy danh mục này. Có thể nó đã bị xóa ở nơi khác.", { fields: {} } satisfies CategoryFieldErrors);

function readAccess() {
  requireStaffCan(readDb(), "products.view");
}

function writeAccess() {
  requireStaffCan(readDb(), "categories.manage");
}

/** The tree for the admin screen, hidden categories included, in display order. */
export async function listCategoriesAdmin(): Promise<AdminCategory[]> {
  readAccess();
  const view = getCatalogView();
  return view.doc.categories.map((c) => toCategory(view, c));
}

interface Located {
  category: StoredCategory;
  /** Set when the id belongs to a subcategory. */
  sub?: StoredSubcategory;
}

function locate(doc: CatalogDoc, id: string): Located | undefined {
  for (const category of doc.categories) {
    if (category.id === id) return { category };
    const sub = category.children.find((s) => s.id === id);
    if (sub) return { category, sub };
  }
  return undefined;
}

/** Validates name and slug (and tone/icon) and checks the slug against its siblings; returns the clean values. */
function checked(input: CategoryInput | CategoryUpdate, current: { name: string; slug: string }, siblings: readonly StoredSubcategory[], level: "category" | "subcategory", exceptId?: string) {
  const name = input.name === undefined ? current.name : input.name;
  const slugInput = input.slug === undefined ? current.slug : input.slug;
  const fields: CategoryFieldErrors["fields"] = {};
  const nameError = validateName(name);
  if (nameError) fields.name = nameError;
  const slugError = validateSlug(slugInput, name);
  if (slugError) fields.slug = slugError;
  if (input.tone !== undefined && !TONES.includes(input.tone)) fields.tone = "Chọn một màu nền trong danh sách.";
  if (input.icon !== undefined && !ART_ICONS.includes(input.icon)) fields.icon = "Chọn một biểu tượng trong danh sách.";
  if (Object.keys(fields).length > 0) throw fail(fields);
  const slug = effectiveSlug(slugInput, name);
  if (siblings.some((s) => s.id !== exceptId && s.slug === slug)) {
    throw commerceError("SLUG_TAKEN", SLUG_TAKEN_MESSAGE(level), { fields: { slug: SLUG_TAKEN_MESSAGE(level) } } satisfies CategoryFieldErrors);
  }
  return { name: cleanName(name), slug };
}

/**
 * Adds a category at the end of its level; with `parentId`, a subcategory of that category. The slug is generated
 * from the name when left empty. Needs `categories.manage`.
 */
export async function createCategory(input: CategoryInput, parentId?: string): Promise<AdminCategory | AdminSubcategory> {
  writeAccess();
  const doc = readCatalogDoc();
  if (parentId !== undefined) {
    const parent = doc.categories.find((c) => c.id === parentId);
    if (!parent) throw notFound();
    const { name, slug } = checked(input, { name: "", slug: "" }, parent.children, "subcategory");
    doc.seq += 1;
    const sub: StoredSubcategory = { id: `s${doc.seq}`, slug, name, hidden: false };
    parent.children.push(sub);
    writeCatalogDoc(doc);
    return toSub(getCatalogView(), sub);
  }
  const { name, slug } = checked(input, { name: "", slug: "" }, doc.categories, "category");
  doc.seq += 1;
  const category: StoredCategory = { id: `c${doc.seq}`, slug, name, tone: input.tone ?? DEFAULT_TONE, icon: input.icon ?? DEFAULT_ICON, hidden: false, children: [] };
  doc.categories.push(category);
  writeCatalogDoc(doc);
  return toCategory(getCatalogView(), category);
}

/** Changes name, slug and (top level) tone and icon. A new slug makes the old storefront URL not found; there is no redirect. */
export async function updateCategory(id: string, update: CategoryUpdate): Promise<AdminCategory | AdminSubcategory> {
  writeAccess();
  const doc = readCatalogDoc();
  const found = locate(doc, id);
  if (!found) throw notFound();
  if (found.sub) {
    const { name, slug } = checked(update, found.sub, found.category.children, "subcategory", id);
    Object.assign(found.sub, { name, slug });
    writeCatalogDoc(doc);
    return toSub(getCatalogView(), found.sub);
  }
  const { name, slug } = checked(update, found.category, doc.categories, "category", id);
  Object.assign(found.category, { name, slug, ...(update.tone ? { tone: update.tone } : {}), ...(update.icon ? { icon: update.icon } : {}) });
  writeCatalogDoc(doc);
  return toCategory(getCatalogView(), found.category);
}

/**
 * Sets the display order of one level: `parentId` is the category whose subcategories are ordered, or `null` for the
 * top level. `orderedIds` must list exactly the ids of that level.
 */
export async function reorderCategories(parentId: string | null, orderedIds: string[]): Promise<AdminCategory[]> {
  writeAccess();
  const doc = readCatalogDoc();
  const level: Array<{ id: string }> | undefined = parentId === null ? doc.categories : doc.categories.find((c) => c.id === parentId)?.children;
  if (!level) throw notFound();
  const same = orderedIds.length === level.length && new Set(orderedIds).size === level.length && level.every((item) => orderedIds.includes(item.id));
  if (!same) throw commerceError("VALIDATION_FAILED", "Thứ tự mới không khớp với danh sách hiện có. Hãy tải lại trang.", { fields: {} } satisfies CategoryFieldErrors);
  const position = new Map(orderedIds.map((id, i) => [id, i]));
  level.sort((a, b) => position.get(a.id)! - position.get(b.id)!);
  writeCatalogDoc(doc);
  const view = getCatalogView();
  return view.doc.categories.map((c) => toCategory(view, c));
}

/** Hides or shows a category or subcategory on the storefront (its products follow; admin keeps managing them). */
export async function setCategoryVisibility(id: string, hidden: boolean): Promise<AdminCategory | AdminSubcategory> {
  writeAccess();
  const doc = readCatalogDoc();
  const found = locate(doc, id);
  if (!found) throw notFound();
  (found.sub ?? found.category).hidden = hidden;
  writeCatalogDoc(doc);
  const view = getCatalogView();
  return found.sub ? toSub(view, found.sub) : toCategory(view, found.category);
}

/** Deletes an empty category or subcategory. One with subcategories or products is refused (`CATEGORY_NOT_EMPTY`): hide it instead. */
export async function deleteCategory(id: string): Promise<void> {
  writeAccess();
  const doc = readCatalogDoc();
  const found = locate(doc, id);
  if (!found) throw notFound();
  const view = getCatalogView();
  const details: CategoryNotEmptyDetails = {
    subcategories: found.sub ? 0 : found.category.children.length,
    products: view.productCounts.get(id) ?? 0,
  };
  if (details.subcategories > 0 || details.products > 0) {
    throw commerceError("CATEGORY_NOT_EMPTY", "Danh mục còn danh mục con hoặc sản phẩm nên chưa thể xóa. Bạn có thể ẩn danh mục này khỏi cửa hàng.", details);
  }
  if (found.sub) found.category.children = found.category.children.filter((s) => s.id !== id);
  else doc.categories = doc.categories.filter((c) => c.id !== id);
  writeCatalogDoc(doc);
}

/** Mock only: drops every staff change to the catalog (categories now, products with 0019) and restores the sample data. */
export async function resetCatalogToSeed(): Promise<void> {
  writeAccess();
  resetCatalog();
}
