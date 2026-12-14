import type { AdminProductQuery, AdminProductSort, AdminStockFilter, AdminVisibilityFilter } from "@/lib/models/admin";

/** The product list keeps its state in the query string (ticket 0019), so a filtered view can be shared and survives a reload. */

export const PRODUCT_LIST_PATH = "/admin/san-pham";
export const PRODUCT_PAGE_SIZE = 20;
const MAX_PAGE = 50;

export interface ProductListState {
  /** `q` */
  q: string;
  /** `danh-muc`: category id. */
  categoryId?: string;
  /** `nhom`: subcategory id, only with a category. */
  subcategoryId?: string;
  /** `hien-thi` */
  visibility?: AdminVisibilityFilter;
  /** `ton-kho` */
  stock?: AdminStockFilter;
  /** `sap-xep`; absent is "newest". */
  sort: AdminProductSort;
  /** `trang`, 1-based; page N shows the first N * PRODUCT_PAGE_SIZE products. */
  page: number;
}

const VISIBILITY: Record<string, AdminVisibilityFilter> = { hien: "visible", an: "hidden" };
const VISIBILITY_PARAM: Record<AdminVisibilityFilter, string> = { visible: "hien", hidden: "an" };
const STOCK: Record<string, AdminStockFilter> = { "con-hang": "IN_STOCK", "sap-het": "LOW_STOCK", "het-hang": "OUT_OF_STOCK" };
const STOCK_PARAM: Record<AdminStockFilter, string> = { IN_STOCK: "con-hang", LOW_STOCK: "sap-het", OUT_OF_STOCK: "het-hang" };
const SORT: Record<string, AdminProductSort> = { "moi-nhat": "newest", ten: "name", "gia-tang": "price-asc", "gia-giam": "price-desc" };
const SORT_PARAM: Record<AdminProductSort, string> = { newest: "moi-nhat", name: "ten", "price-asc": "gia-tang", "price-desc": "gia-giam" };

export const DEFAULT_STATE: ProductListState = { q: "", sort: "newest", page: 1 };

type Raw = Pick<URLSearchParams, "get">;

/** Reads the state from the query string; anything unknown or malformed falls back to its default. */
export function parseProductListSearch(params: Raw): ProductListState {
  const page = Number(params.get("trang"));
  const categoryId = params.get("danh-muc")?.trim() || undefined;
  const subcategoryId = categoryId ? params.get("nhom")?.trim() || undefined : undefined;
  const visibility = VISIBILITY[params.get("hien-thi") ?? ""];
  const stock = STOCK[params.get("ton-kho") ?? ""];
  return {
    q: (params.get("q") ?? "").trim().slice(0, 100),
    ...(categoryId ? { categoryId } : {}),
    ...(subcategoryId ? { subcategoryId } : {}),
    ...(visibility ? { visibility } : {}),
    ...(stock ? { stock } : {}),
    sort: SORT[params.get("sap-xep") ?? ""] ?? "newest",
    page: Number.isInteger(page) && page >= 1 ? Math.min(page, MAX_PAGE) : 1,
  };
}

/** The list address for a state; defaults are left out. */
export function buildProductListHref(state: ProductListState, patch: Partial<ProductListState> = {}): string {
  const next = { ...state, ...patch };
  // Changing the category drops a subcategory of the old one; changing any filter or the sort starts again from page 1.
  if ("categoryId" in patch && !("subcategoryId" in patch)) next.subcategoryId = undefined;
  if (Object.keys(patch).some((key) => key !== "page") && !("page" in patch)) next.page = 1;
  const params = new URLSearchParams();
  if (next.q.trim()) params.set("q", next.q.trim());
  if (next.categoryId) params.set("danh-muc", next.categoryId);
  if (next.categoryId && next.subcategoryId) params.set("nhom", next.subcategoryId);
  if (next.visibility) params.set("hien-thi", VISIBILITY_PARAM[next.visibility]);
  if (next.stock) params.set("ton-kho", STOCK_PARAM[next.stock]);
  if (next.sort !== "newest") params.set("sap-xep", SORT_PARAM[next.sort]);
  if (next.page > 1) params.set("trang", String(next.page));
  const query = params.toString();
  return query ? `${PRODUCT_LIST_PATH}?${query}` : PRODUCT_LIST_PATH;
}

export function hasActiveFilters(state: ProductListState): boolean {
  return state.q !== "" || state.categoryId !== undefined || state.visibility !== undefined || state.stock !== undefined;
}

/** The adapter query for a state (page N asks for the first N pages at once). */
export function toAdminQuery(state: ProductListState): AdminProductQuery {
  return {
    ...(state.q ? { q: state.q } : {}),
    ...(state.categoryId ? { categoryId: state.categoryId } : {}),
    ...(state.subcategoryId ? { subcategoryId: state.subcategoryId } : {}),
    ...(state.visibility ? { visibility: state.visibility } : {}),
    ...(state.stock ? { stock: state.stock } : {}),
    sort: state.sort,
    offset: 0,
    limit: state.page * PRODUCT_PAGE_SIZE,
  };
}
