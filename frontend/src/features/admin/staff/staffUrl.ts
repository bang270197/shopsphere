import type { StaffListQuery } from "@/lib/models/admin";
import type { StaffRole } from "@/lib/models/staff";

/** The staff list keeps its state in the query string (ticket 0023): shareable, survives a reload, and the account page links back to it. */

export const STAFF_PATH = "/admin/nhan-vien";

const ROLE_PARAM: Record<StaffRole, string> = { ADMIN: "quan-tri", STAFF: "nhan-vien" };
const STATUS_PARAM = { active: "hoat-dong", inactive: "vo-hieu" } as const;

export interface StaffListState {
  /** `q`: name or email. */
  q: string;
  /** `vai-tro` */
  role?: StaffRole;
  /** `trang-thai`: `hoat-dong` is active, `vo-hieu` is deactivated. */
  active?: boolean;
}

type Raw = Pick<URLSearchParams, "get">;

export function parseStaffSearch(params: Raw): StaffListState {
  const role = (Object.keys(ROLE_PARAM) as StaffRole[]).find((key) => ROLE_PARAM[key] === params.get("vai-tro"));
  const status = params.get("trang-thai");
  return {
    q: (params.get("q") ?? "").trim().slice(0, 100),
    ...(role ? { role } : {}),
    ...(status === STATUS_PARAM.active ? { active: true } : status === STATUS_PARAM.inactive ? { active: false } : {}),
  };
}

export function buildStaffHref(state: StaffListState, patch: Partial<StaffListState> = {}): string {
  const next = { ...state, ...patch };
  const params = new URLSearchParams();
  if (next.q.trim()) params.set("q", next.q.trim());
  if (next.role) params.set("vai-tro", ROLE_PARAM[next.role]);
  if (next.active !== undefined) params.set("trang-thai", next.active ? STATUS_PARAM.active : STATUS_PARAM.inactive);
  const query = params.toString();
  return query ? `${STAFF_PATH}?${query}` : STAFF_PATH;
}

export function hasActiveStaffFilters(state: StaffListState): boolean {
  return state.q !== "" || state.role !== undefined || state.active !== undefined;
}

export function toStaffQuery(state: StaffListState): StaffListQuery {
  return { ...(state.q ? { q: state.q } : {}), ...(state.role ? { role: state.role } : {}), ...(state.active !== undefined ? { active: state.active } : {}) };
}

/** The account's page; `listSearch` (the list's query string) rides along as `from` so "back" restores the filters. */
export function staffAccountHref(id: string, listSearch?: string): string {
  const from = listSearch?.replace(/^\?/, "");
  return from ? `${STAFF_PATH}/${encodeURIComponent(id)}?from=${encodeURIComponent(from)}` : `${STAFF_PATH}/${encodeURIComponent(id)}`;
}

/** Where "back" goes: the value is only parsed as list filters and rebuilt, so nothing else in it becomes a link target. */
export function staffListHrefFromParam(from: string | null | undefined): string {
  if (!from) return STAFF_PATH;
  return buildStaffHref(parseStaffSearch(new URLSearchParams(from)));
}
