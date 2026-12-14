import { formatIsoDate } from "@/lib/format";
import { ORDER_STATUS_LABEL, PAYMENT_STATUS_LABEL } from "@/lib/labels/vi";
import { isIsoDate } from "@/lib/api/orderList";
import type { OrderListQuery, OrderStatus, PaymentStatus } from "@/lib/models/order";

/** Orders revealed per "Xem thêm" step. */
export const ORDER_PAGE_SIZE = 10;
const MAX_PAGE = 50;

/** The tabs, in the Owner's order. Each is a plain UI grouping of one existing status: no new business status. */
export type OrderTab = "all" | "PENDING_PAYMENT" | "CONFIRMED" | "PROCESSING" | "SHIPPED" | "COMPLETED" | "CANCELLED";
export const ORDER_TABS: readonly OrderTab[] = ["all", "PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED"];
export const TAB_ALL_LABEL = "Tất cả";
export const tabLabel = (tab: OrderTab): string => (tab === "all" ? TAB_ALL_LABEL : ORDER_STATUS_LABEL[tab]);

/** URL token per order status (Vietnamese, shareable). Used by `tab` and `tt_don`. */
export const STATUS_PARAM: Record<OrderStatus, string> = {
  PENDING_INVENTORY: "kiem-tra-ton-kho",
  PENDING_PAYMENT: "cho-thanh-toan",
  CONFIRMED: "da-xac-nhan",
  PROCESSING: "dang-xu-ly",
  SHIPPED: "dang-giao-hang",
  COMPLETED: "da-hoan-thanh",
  CANCELLED: "da-huy",
  EXPIRED: "het-han",
  REJECTED_OUT_OF_STOCK: "bi-tu-choi-het-hang",
};

/** URL token per payment status (`tt_tt`). */
export const PAYMENT_PARAM: Record<PaymentStatus, string> = {
  PENDING: "cho-thanh-toan",
  SUCCEEDED: "thanh-cong",
  EXPIRED: "het-han",
  REFUNDED: "da-hoan-tien",
  PARTIALLY_REFUNDED: "hoan-mot-phan",
};

/** Dropdown order for the order-status filter: the lifecycle, then the endings. */
export const STATUS_FILTER_OPTIONS: readonly OrderStatus[] = ["PENDING_INVENTORY", "PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED", "EXPIRED", "REJECTED_OUT_OF_STOCK"];
export const PAYMENT_FILTER_OPTIONS: readonly PaymentStatus[] = ["PENDING", "SUCCEEDED", "EXPIRED", "REFUNDED", "PARTIALLY_REFUNDED"];

/** Quick presets for the placed-date range; today counts as the first day (7 ngày = today and the six before). */
export const DATE_PRESET_DAYS = [7, 30, 90] as const;

/** Everything the order list keeps in the query string. */
export interface OrderListState {
  /** `ma`: order code search text. */
  q?: string;
  /** `tab`. */
  tab: OrderTab;
  /** `tt_don`: only on "Tất cả" (a tab already fixes the status). */
  status?: OrderStatus;
  /** `tt_tt`. */
  payment?: PaymentStatus;
  /** `tu`, ISO date. */
  from?: string;
  /** `den`, ISO date. */
  to?: string;
  /** `trang`, 1-based; page N shows the first N * ORDER_PAGE_SIZE orders. */
  page: number;
  /** The URL held `tu` after `den`: both dates are ignored and the screen says why. */
  dateRangeInvalid: boolean;
}

export type RawParams = Record<string, string | string[] | undefined>;

const first = (v: string | string[] | undefined) => (Array.isArray(v) ? v[0] : v);

function lookup<T extends string>(table: Record<T, string>, value: string | undefined): T | undefined {
  return (Object.keys(table) as T[]).find((key) => table[key] === value);
}

/** Reads the list state from raw query params; anything invalid or unknown falls back to the default. */
export function parseOrderListParams(raw: RawParams): OrderListState {
  const q = first(raw.ma)?.trim().slice(0, 40) || undefined;
  const tabStatus = lookup(STATUS_PARAM, first(raw.tab));
  const tab: OrderTab = tabStatus && (ORDER_TABS as readonly string[]).includes(tabStatus) ? (tabStatus as OrderTab) : "all";
  const status = tab === "all" ? lookup(STATUS_PARAM, first(raw.tt_don)) : undefined;
  const payment = lookup(PAYMENT_PARAM, first(raw.tt_tt));
  let from = first(raw.tu);
  let to = first(raw.den);
  if (from !== undefined && !isIsoDate(from)) from = undefined;
  if (to !== undefined && !isIsoDate(to)) to = undefined;
  let dateRangeInvalid = false;
  if (from !== undefined && to !== undefined && from > to) {
    dateRangeInvalid = true;
    from = undefined;
    to = undefined;
  }
  const pageRaw = Number(first(raw.trang));
  const page = Number.isInteger(pageRaw) && pageRaw >= 1 ? Math.min(pageRaw, MAX_PAGE) : 1;
  return { q, tab, status, payment, from, to, page, dateRangeInvalid };
}

/** Parses a `URLSearchParams` (what `useSearchParams` returns). */
export function parseOrderListSearch(search: URLSearchParams | string): OrderListState {
  const params = typeof search === "string" ? new URLSearchParams(search) : search;
  return parseOrderListParams(Object.fromEntries(params.entries()));
}

/** Query string for a state, omitting defaults (the inverse of `parseOrderListParams`). */
export function orderListSearchParams(state: OrderListState): URLSearchParams {
  const params = new URLSearchParams();
  if (state.q) params.set("ma", state.q);
  if (state.tab !== "all") params.set("tab", STATUS_PARAM[state.tab]);
  if (state.status && state.tab === "all") params.set("tt_don", STATUS_PARAM[state.status]);
  if (state.payment) params.set("tt_tt", PAYMENT_PARAM[state.payment]);
  if (state.from) params.set("tu", state.from);
  if (state.to) params.set("den", state.to);
  if (state.page > 1) params.set("trang", String(state.page));
  return params;
}

export const ORDER_LIST_PATH = "/don-hang";

/** Link to the list with `patch` applied; any change resets paging unless the patch sets `page` itself, and a tab clears the status filter. */
export function buildOrderListHref(state: OrderListState, patch: Partial<Record<keyof OrderListState, OrderListState[keyof OrderListState] | undefined>> = {}): string {
  const next = { ...state, page: 1, dateRangeInvalid: false, ...patch } as OrderListState;
  if (next.tab !== "all") next.status = undefined;
  const query = orderListSearchParams(next).toString();
  return query ? `${ORDER_LIST_PATH}?${query}` : ORDER_LIST_PATH;
}

/** The adapter query for a state: the tab fixes the status, otherwise the status filter applies; paging shows the first N pages. */
export function toListQuery(state: OrderListState): OrderListQuery {
  const status = state.tab !== "all" ? state.tab : state.status;
  return {
    ...(state.q ? { q: state.q } : {}),
    ...(status ? { statuses: [status] } : {}),
    ...(state.payment ? { paymentStatuses: [state.payment] } : {}),
    ...(state.from ? { from: state.from } : {}),
    ...(state.to ? { to: state.to } : {}),
    offset: 0,
    limit: state.page * ORDER_PAGE_SIZE,
  };
}

export interface FilterChip {
  key: "q" | "status" | "payment" | "date";
  label: string;
  patch: Partial<Record<keyof OrderListState, undefined>>;
}

/** The text a date range reads as: "01/12/2026 đến 12/12/2026", "Từ 01/12/2026" or "Đến 12/12/2026". */
export function dateRangeLabel(from: string | undefined, to: string | undefined): string {
  if (from && to) return from === to ? `Ngày ${formatIsoDate(from)}` : `${formatIsoDate(from)} đến ${formatIsoDate(to)}`;
  if (from) return `Từ ${formatIsoDate(from)}`;
  return `Đến ${formatIsoDate(to ?? "")}`;
}

/** Filters in effect, as removable chips. The tab is not a chip: it is shown in the tab row. */
export function activeFilterChips(state: OrderListState): FilterChip[] {
  const chips: FilterChip[] = [];
  if (state.q) chips.push({ key: "q", label: `Mã đơn: ${state.q}`, patch: { q: undefined } });
  if (state.status) chips.push({ key: "status", label: `Đơn hàng: ${ORDER_STATUS_LABEL[state.status]}`, patch: { status: undefined } });
  if (state.payment) chips.push({ key: "payment", label: `Thanh toán: ${PAYMENT_STATUS_LABEL[state.payment]}`, patch: { payment: undefined } });
  if (state.from || state.to) chips.push({ key: "date", label: `Ngày đặt: ${dateRangeLabel(state.from, state.to)}`, patch: { from: undefined, to: undefined } });
  return chips;
}

/** Number of filters applied (for the mobile "Bộ lọc" badge): everything but the code search, which has its own box. */
export function sheetFilterCount(state: OrderListState): number {
  return (state.status ? 1 : 0) + (state.payment ? 1 : 0) + (state.from || state.to ? 1 : 0);
}

/** True when something other than the tab narrows the list. */
export function hasActiveFilters(state: OrderListState): boolean {
  return activeFilterChips(state).length > 0;
}

/** ISO calendar date `YYYY-MM-DD` of an instant in store time (Vietnam). */
function storeDay(ms: number): string {
  return new Date(ms + 7 * 3_600_000).toISOString().slice(0, 10);
}

/** The `tu` / `den` pair for a preset ending today (store time). */
export function presetRange(days: number, nowMs: number): { from: string; to: string } {
  return { from: storeDay(nowMs - (days - 1) * 86_400_000), to: storeDay(nowMs) };
}

/** Which preset the range is, if any (presets always end today). */
export function activePreset(from: string | undefined, to: string | undefined, nowMs: number): number | undefined {
  return DATE_PRESET_DAYS.find((d) => {
    const range = presetRange(d, nowMs);
    return range.from === from && range.to === to;
  });
}

/** What a search was for, in words, for the "no match" message. */
export function describeSearch(state: OrderListState): string[] {
  const parts: string[] = [];
  if (state.tab !== "all") parts.push(`mục "${tabLabel(state.tab)}"`);
  for (const chip of activeFilterChips(state)) parts.push(chip.label);
  return parts;
}

/** The order detail page of `code`; when the customer came from a filtered list, `from` carries that list's query string. */
export function orderDetailHref(code: string, listSearch?: string): string {
  const from = listSearch?.replace(/^\?/, "");
  return from ? `/don-hang/${code}?from=${encodeURIComponent(from)}` : `/don-hang/${code}`;
}

/** The tracking page of `code`; carries the list filters in `from` the same way as the detail page. */
export function trackingHref(code: string, listSearch?: string): string {
  const from = listSearch?.replace(/^\?/, "");
  return from ? `/don-hang/${code}/theo-doi?from=${encodeURIComponent(from)}` : `/don-hang/${code}/theo-doi`;
}

/** The query string part of a list link (what `from` carries), or undefined for the unfiltered list. */
export function listSearchOf(listHref: string | undefined): string | undefined {
  const i = listHref?.indexOf("?") ?? -1;
  return listHref && i >= 0 ? listHref.slice(i + 1) : undefined;
}

/**
 * Where "back to the list" goes: the list with the filters carried in `from`. The value is only ever parsed as list
 * filters and rebuilt, so anything else in it (another path, an address) is dropped and never becomes a link target.
 */
export function listHrefFromParam(from: string | null | undefined): string {
  if (!from) return ORDER_LIST_PATH;
  const state = parseOrderListSearch(from);
  return buildOrderListHref(state, { page: state.page });
}
