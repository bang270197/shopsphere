import type { AdminInventoryQuery, AdminStockFilter, InventorySort } from "@/lib/models/admin";

/** The inventory screen keeps its state in the query string (ticket 0020): shareable, survives a reload; the dashboard links in with `tinh-trang`. */

export const INVENTORY_PATH = "/admin/ton-kho";
export const INVENTORY_PAGE_SIZE = 20;
const MAX_PAGE = 50;

export type InventoryTab = "skus" | "holds";

export interface InventoryState {
  /** `tab`: `giu-cho` is the holds tab. */
  tab: InventoryTab;
  q: string;
  /** `danh-muc` */
  categoryId?: string;
  /** `nhom`, only with a category. */
  subcategoryId?: string;
  /** `tinh-trang` */
  status?: AdminStockFilter;
  /** `sap-xep`; absent is "available-asc" (what needs restocking first). */
  sort: InventorySort;
  /** `trang`, 1-based; page N shows the first N * INVENTORY_PAGE_SIZE SKUs. */
  page: number;
}

const STATUS: Record<string, AdminStockFilter> = { "con-hang": "IN_STOCK", "sap-het": "LOW_STOCK", "het-hang": "OUT_OF_STOCK" };
const STATUS_PARAM: Record<AdminStockFilter, string> = { IN_STOCK: "con-hang", LOW_STOCK: "sap-het", OUT_OF_STOCK: "het-hang" };
const SORT: Record<string, InventorySort> = { "it-nhat": "available-asc", "nhieu-nhat": "available-desc", "ton-nhieu": "on-hand-desc", ten: "name", sku: "sku" };
const SORT_PARAM: Record<InventorySort, string> = { "available-asc": "it-nhat", "available-desc": "nhieu-nhat", "on-hand-desc": "ton-nhieu", name: "ten", sku: "sku" };

export const DEFAULT_STATE: InventoryState = { tab: "skus", q: "", sort: "available-asc", page: 1 };

type Raw = Pick<URLSearchParams, "get">;

export function parseInventorySearch(params: Raw): InventoryState {
  const page = Number(params.get("trang"));
  const categoryId = params.get("danh-muc")?.trim() || undefined;
  const subcategoryId = categoryId ? params.get("nhom")?.trim() || undefined : undefined;
  const status = STATUS[params.get("tinh-trang") ?? ""];
  return {
    tab: params.get("tab") === "giu-cho" ? "holds" : "skus",
    q: (params.get("q") ?? "").trim().slice(0, 100),
    ...(categoryId ? { categoryId } : {}),
    ...(subcategoryId ? { subcategoryId } : {}),
    ...(status ? { status } : {}),
    sort: SORT[params.get("sap-xep") ?? ""] ?? "available-asc",
    page: Number.isInteger(page) && page >= 1 ? Math.min(page, MAX_PAGE) : 1,
  };
}

export function buildInventoryHref(state: InventoryState, patch: Partial<InventoryState> = {}): string {
  const next = { ...state, ...patch };
  if ("categoryId" in patch && !("subcategoryId" in patch)) next.subcategoryId = undefined;
  if (Object.keys(patch).some((key) => key !== "page" && key !== "tab") && !("page" in patch)) next.page = 1;
  const params = new URLSearchParams();
  if (next.tab === "holds") params.set("tab", "giu-cho");
  if (next.tab === "skus") {
    if (next.q.trim()) params.set("q", next.q.trim());
    if (next.categoryId) params.set("danh-muc", next.categoryId);
    if (next.categoryId && next.subcategoryId) params.set("nhom", next.subcategoryId);
    if (next.status) params.set("tinh-trang", STATUS_PARAM[next.status]);
    if (next.sort !== "available-asc") params.set("sap-xep", SORT_PARAM[next.sort]);
    if (next.page > 1) params.set("trang", String(next.page));
  }
  const query = params.toString();
  return query ? `${INVENTORY_PATH}?${query}` : INVENTORY_PATH;
}

export function hasActiveFilters(state: InventoryState): boolean {
  return state.q !== "" || state.categoryId !== undefined || state.status !== undefined;
}

export function toInventoryQuery(state: InventoryState): AdminInventoryQuery {
  return {
    ...(state.q ? { q: state.q } : {}),
    ...(state.categoryId ? { categoryId: state.categoryId } : {}),
    ...(state.subcategoryId ? { subcategoryId: state.subcategoryId } : {}),
    ...(state.status ? { status: state.status } : {}),
    sort: state.sort,
    offset: 0,
    limit: state.page * INVENTORY_PAGE_SIZE,
  };
}
