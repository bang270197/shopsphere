import type { ProductAvailability, ProductQuery, ProductSort } from "@/lib/models/catalog";
import { STOCK_STATUS_LABEL } from "@/lib/labels/vi";

/** Products revealed per "Xem thêm" step. */
export const PAGE_SIZE = 12;
const MAX_PAGE = 50;

export const DEFAULT_SORT: ProductSort = "popular";

/** URL token for each sort option (Vietnamese, shareable). */
export const SORT_PARAM: Record<ProductSort, string> = {
  popular: "pho-bien",
  newest: "moi-nhat",
  "price-asc": "gia-tang",
  "price-desc": "gia-giam",
};

export const SORT_LABELS: Record<ProductSort, string> = {
  popular: "Phổ biến",
  newest: "Mới nhất",
  "price-asc": "Giá thấp đến cao",
  "price-desc": "Giá cao đến thấp",
};

const AVAILABILITY_PARAM: Record<ProductAvailability, string> = {
  "in-stock": "con-hang",
  "out-of-stock": "het-hang",
};

export const AVAILABILITY_LABELS: Record<ProductAvailability, string> = {
  "in-stock": STOCK_STATUS_LABEL.IN_STOCK,
  "out-of-stock": STOCK_STATUS_LABEL.OUT_OF_STOCK,
};

/** Price shortcuts in VND; `max` undefined means open-ended. */
export const PRICE_RANGES: { min?: number; max?: number }[] = [
  { max: 200_000 },
  { min: 200_000, max: 1_000_000 },
  { min: 1_000_000, max: 5_000_000 },
  { min: 5_000_000, max: 20_000_000 },
  { min: 20_000_000 },
];

/** Everything the listing screens keep in the query string. Category is part of it on search only. */
export interface ListingState {
  q?: string;
  /** Category facet (`danh_muc`); category pages take it from the path instead. */
  category?: string;
  /** Subcategory (`nhom`). */
  sub?: string;
  priceMin?: number;
  priceMax?: number;
  availability?: ProductAvailability;
  sort: ProductSort;
  /** 1-based; page N shows the first N * PAGE_SIZE products. */
  page: number;
}

export type RawParams = Record<string, string | string[] | undefined>;

const first = (v: string | string[] | undefined) => (Array.isArray(v) ? v[0] : v);

function parseMoney(v: string | undefined): number | undefined {
  if (v === undefined || !/^\d{1,12}$/.test(v.trim())) return undefined;
  return Number(v);
}

function lookup<T extends string>(table: Record<T, string>, value: string | undefined): T | undefined {
  return (Object.keys(table) as T[]).find((key) => table[key] === value);
}

/** Reads the listing state from raw query params; invalid or missing values fall back to defaults. */
export function parseListingParams(raw: RawParams): ListingState {
  const q = first(raw.q)?.trim().slice(0, 100) || undefined;
  let priceMin = parseMoney(first(raw.gia_min));
  let priceMax = parseMoney(first(raw.gia_max));
  if (priceMin !== undefined && priceMax !== undefined && priceMin > priceMax) {
    [priceMin, priceMax] = [priceMax, priceMin];
  }
  const pageRaw = Number(first(raw.trang));
  const page = Number.isInteger(pageRaw) && pageRaw >= 1 ? Math.min(pageRaw, MAX_PAGE) : 1;
  return {
    q,
    category: first(raw.danh_muc) || undefined,
    sub: first(raw.nhom) || undefined,
    priceMin,
    priceMax,
    availability: lookup(AVAILABILITY_PARAM, first(raw.tinh_trang)),
    sort: lookup(SORT_PARAM, first(raw.sap_xep)) ?? DEFAULT_SORT,
    page,
  };
}

/** Query string parameters for a state, omitting defaults. `omitCategory` is for category pages. */
export function listingSearchParams(state: ListingState, omitCategory = false): URLSearchParams {
  const params = new URLSearchParams();
  if (state.q) params.set("q", state.q);
  if (state.category && !omitCategory) params.set("danh_muc", state.category);
  if (state.sub) params.set("nhom", state.sub);
  if (state.priceMin !== undefined) params.set("gia_min", String(state.priceMin));
  if (state.priceMax !== undefined) params.set("gia_max", String(state.priceMax));
  if (state.availability) params.set("tinh_trang", AVAILABILITY_PARAM[state.availability]);
  if (state.sort !== DEFAULT_SORT) params.set("sap_xep", SORT_PARAM[state.sort]);
  if (state.page > 1) params.set("trang", String(state.page));
  return params;
}

/**
 * Link to `path` with `patch` applied to `state`. Any change resets paging unless the patch sets
 * `page` itself, so filters never land on an empty later page.
 */
export function buildListingHref(
  path: string,
  state: ListingState,
  patch: Partial<Record<keyof ListingState, ListingState[keyof ListingState] | undefined>> = {},
  omitCategory = false,
): string {
  const next = { ...state, page: 1, ...patch } as ListingState;
  const query = listingSearchParams(next, omitCategory).toString();
  return query ? `${path}?${query}` : path;
}

/** Maps URL state to the adapter query; `fixedCategory` (category page) overrides the facet. */
export function toProductQuery(state: ListingState, fixedCategory?: string): ProductQuery {
  return {
    q: state.q,
    categorySlug: fixedCategory ?? state.category,
    subcategorySlug: state.sub,
    priceMin: state.priceMin,
    priceMax: state.priceMax,
    availability: state.availability,
    sort: state.sort,
    offset: 0,
    limit: state.page * PAGE_SIZE,
  };
}
