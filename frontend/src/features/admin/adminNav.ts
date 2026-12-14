import type { Permission, Staff } from "@/lib/models/staff";
import { can } from "@/lib/permissions";

export const ADMIN_HOME = "/admin";
export const ADMIN_SIGN_IN_PATH = "/admin/dang-nhap";

export interface AdminNavItem {
  href: string;
  label: string;
  /** Needed to open the section; the menu hides the entry and the guard shows the 403 page without it. */
  permission: Permission;
}

/** The sidebar, in order: every section is built (0017-0023). */
export const ADMIN_NAV: readonly AdminNavItem[] = [
  { href: "/admin", label: "Tổng quan", permission: "dashboard.view" },
  { href: "/admin/san-pham", label: "Sản phẩm", permission: "products.view" },
  { href: "/admin/danh-muc", label: "Danh mục", permission: "products.view" },
  { href: "/admin/ton-kho", label: "Tồn kho", permission: "inventory.view" },
  { href: "/admin/don-hang", label: "Đơn hàng", permission: "orders.view" },
  { href: "/admin/xu-ly-giao-hang", label: "Xử lý giao hàng", permission: "fulfilment.manage" },
  { href: "/admin/nhan-vien", label: "Nhân viên & phân quyền", permission: "staff.view" },
];

function matches(href: string, pathname: string): boolean {
  return href === ADMIN_HOME ? pathname === ADMIN_HOME : pathname === href || pathname.startsWith(`${href}/`);
}

/** The menu entry a path belongs to (`/admin/don-hang/SS...` belongs to Đơn hàng). */
export function navItemFor(pathname: string): AdminNavItem | undefined {
  return ADMIN_NAV.find((item) => matches(item.href, pathname));
}

/** Pages inside a section that need more than the section's own permission (they change data). */
const WRITE_PATHS: readonly { href: string; permission: Permission }[] = [{ href: "/admin/san-pham/moi", permission: "products.manage" }];

/** The permission a path needs, or `undefined` for a path outside the menu. */
export function permissionForPath(pathname: string): Permission | undefined {
  const write = WRITE_PATHS.find((p) => matches(p.href, pathname));
  return write?.permission ?? navItemFor(pathname)?.permission;
}

export function visibleNav(staff: Pick<Staff, "active" | "permissions">): AdminNavItem[] {
  return ADMIN_NAV.filter((item) => can(staff, item.permission));
}

/** Where a signed-in staff member lands by default: the first section they may open. */
export function firstAllowedHref(staff: Pick<Staff, "active" | "permissions">): string {
  return visibleNav(staff)[0]?.href ?? ADMIN_HOME;
}

/** `next` for the staff sign-in: a same-site `/admin/**` path, never the sign-in page itself. */
export function safeAdminNext(next: string | undefined | null): string | undefined {
  if (!next || !next.startsWith("/admin") || next.startsWith("//") || next.includes("\\") || /[\u0000-\u001f\u007f]/.test(next)) return undefined;
  if (!/^\/admin(?:[/?#]|$)/.test(next)) return undefined;
  if (/^\/admin\/dang-nhap(?:[/?#]|$)/.test(next)) return undefined;
  return next;
}

export function adminSignInHref(next: string, reason?: "expired" | "disabled"): string {
  const params = new URLSearchParams();
  if (safeAdminNext(next) && next !== ADMIN_HOME) params.set("next", next);
  if (reason) params.set("ly-do", reason === "expired" ? "het-han" : "vo-hieu");
  const query = params.toString();
  return query ? `${ADMIN_SIGN_IN_PATH}?${query}` : ADMIN_SIGN_IN_PATH;
}
