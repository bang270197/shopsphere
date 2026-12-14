import { isIsoDate } from "@/lib/api/orderList";
import type { AdminOrderQuery } from "@/lib/models/admin";
import type { OrderStatus, PaymentMethod, PaymentStatus } from "@/lib/models/order";
import { PAYMENT_PARAM, STATUS_PARAM } from "@/features/order/orderListUrl";

/** The admin order list keeps its state in the query string (ticket 0021): shareable, survives a reload, and the detail page links back to it. */

export const ADMIN_ORDERS_PATH = "/admin/don-hang";
export const ADMIN_ORDER_PAGE_SIZE = 20;
const MAX_PAGE = 50;

const METHOD_PARAM: Record<PaymentMethod, string> = { COD: "cod", MOCK_PAYMENT: "truc-tuyen" };

export interface AdminOrderListState {
  /** `q`: code, customer name or phone. */
  q: string;
  /** `trang-thai` */
  status?: OrderStatus;
  /** `thanh-toan` */
  payment?: PaymentStatus;
  /** `hinh-thuc` */
  method?: PaymentMethod;
  /** `tu`, ISO date */
  from?: string;
  /** `den`, ISO date */
  to?: string;
  /** `trang`, 1-based; page N shows the first N * ADMIN_ORDER_PAGE_SIZE orders. */
  page: number;
  /** The URL held `tu` after `den`: both dates are ignored and the screen says why. */
  dateRangeInvalid: boolean;
}

type Raw = Pick<URLSearchParams, "get">;

function lookup<T extends string>(table: Record<T, string>, value: string | null): T | undefined {
  return (Object.keys(table) as T[]).find((key) => table[key] === value);
}

export function parseAdminOrderSearch(params: Raw): AdminOrderListState {
  let from = params.get("tu") ?? undefined;
  let to = params.get("den") ?? undefined;
  if (from !== undefined && !isIsoDate(from)) from = undefined;
  if (to !== undefined && !isIsoDate(to)) to = undefined;
  let dateRangeInvalid = false;
  if (from !== undefined && to !== undefined && from > to) {
    dateRangeInvalid = true;
    from = undefined;
    to = undefined;
  }
  const status = lookup(STATUS_PARAM, params.get("trang-thai"));
  const payment = lookup(PAYMENT_PARAM, params.get("thanh-toan"));
  const method = lookup(METHOD_PARAM, params.get("hinh-thuc"));
  const page = Number(params.get("trang"));
  return {
    q: (params.get("q") ?? "").trim().slice(0, 100),
    ...(status ? { status } : {}),
    ...(payment ? { payment } : {}),
    ...(method ? { method } : {}),
    ...(from ? { from } : {}),
    ...(to ? { to } : {}),
    page: Number.isInteger(page) && page >= 1 ? Math.min(page, MAX_PAGE) : 1,
    dateRangeInvalid,
  };
}

function searchParamsOf(state: AdminOrderListState): URLSearchParams {
  const params = new URLSearchParams();
  if (state.q.trim()) params.set("q", state.q.trim());
  if (state.status) params.set("trang-thai", STATUS_PARAM[state.status]);
  if (state.payment) params.set("thanh-toan", PAYMENT_PARAM[state.payment]);
  if (state.method) params.set("hinh-thuc", METHOD_PARAM[state.method]);
  if (state.from) params.set("tu", state.from);
  if (state.to) params.set("den", state.to);
  if (state.page > 1) params.set("trang", String(state.page));
  return params;
}

/** The list address for a state; defaults are left out. Any change except the page starts again from page 1. */
export function buildAdminOrderHref(state: AdminOrderListState, patch: Partial<AdminOrderListState> = {}): string {
  const next = { ...state, ...patch, dateRangeInvalid: false };
  if (Object.keys(patch).some((key) => key !== "page") && !("page" in patch)) next.page = 1;
  const query = searchParamsOf(next).toString();
  return query ? `${ADMIN_ORDERS_PATH}?${query}` : ADMIN_ORDERS_PATH;
}

export function hasActiveFilters(state: AdminOrderListState): boolean {
  return state.q !== "" || state.status !== undefined || state.payment !== undefined || state.method !== undefined || state.from !== undefined || state.to !== undefined;
}

export function toAdminOrderQuery(state: AdminOrderListState): AdminOrderQuery {
  return {
    ...(state.q ? { q: state.q } : {}),
    ...(state.status ? { status: state.status } : {}),
    ...(state.payment ? { paymentStatus: state.payment } : {}),
    ...(state.method ? { paymentMethod: state.method } : {}),
    ...(state.from ? { from: state.from } : {}),
    ...(state.to ? { to: state.to } : {}),
    offset: 0,
    limit: state.page * ADMIN_ORDER_PAGE_SIZE,
  };
}

/** The order's admin page; when staff came from a filtered list, `from` carries that list's query string. */
export function adminOrderHref(code: string, listSearch?: string): string {
  const from = listSearch?.replace(/^\?/, "");
  return from ? `${ADMIN_ORDERS_PATH}/${code}?from=${encodeURIComponent(from)}` : `${ADMIN_ORDERS_PATH}/${code}`;
}

/** The query string part of a list link, or undefined for the unfiltered list. */
export function listSearchOf(listHref: string): string | undefined {
  const i = listHref.indexOf("?");
  return i >= 0 ? listHref.slice(i + 1) : undefined;
}

/** Where "back to the list" goes: the value is only ever parsed as list filters and rebuilt, so nothing else in it becomes a link target. */
export function listHrefFromParam(from: string | null | undefined): string {
  if (!from) return ADMIN_ORDERS_PATH;
  const state = parseAdminOrderSearch(new URLSearchParams(from));
  return buildAdminOrderHref(state, { page: state.page });
}
