import type { Permission, Staff, StaffRole } from "./models/staff";

/**
 * The permission model (ticket 0017): one list, one pure `can`. Guards, menus and every admin adapter
 * function use it; the adapter is the authority and the UI checks are convenience. Ticket 0023 edits a
 * staff member's `permissions[]` on this same model.
 */

export const PERMISSIONS: readonly Permission[] = [
  "dashboard.view",
  "products.view",
  "products.manage",
  "categories.manage",
  "inventory.view",
  "inventory.adjust",
  "orders.view",
  "orders.manage",
  "fulfilment.manage",
  "staff.view",
  "staff.manage",
];

/** "Manage" implies its "view": holding the key permission is enough for the other. */
export const IMPLIED_PERMISSIONS: Partial<Record<Permission, Permission>> = {
  "products.manage": "products.view",
  "inventory.adjust": "inventory.view",
  "orders.manage": "orders.view",
  "staff.manage": "staff.view",
};

/** The Staff defaults. Admin is locked to every permission. */
const STAFF_DEFAULTS: readonly Permission[] = ["dashboard.view", "products.view", "inventory.view", "orders.view", "orders.manage", "fulfilment.manage"];

export function defaultPermissions(role: StaffRole): Permission[] {
  return role === "ADMIN" ? [...PERMISSIONS] : [...STAFF_DEFAULTS];
}

/** The set with every implied "view" added, in canonical order and without duplicates or unknown values. */
export function withImplied(permissions: readonly Permission[]): Permission[] {
  const set = new Set<Permission>(permissions);
  for (const p of permissions) {
    const implied = IMPLIED_PERMISSIONS[p];
    if (implied) set.add(implied);
  }
  return PERMISSIONS.filter((p) => set.has(p));
}

/** Whether the account may use a function. A missing or deactivated account may use nothing. */
export function can(staff: Pick<Staff, "active" | "permissions"> | null | undefined, permission: Permission): boolean {
  if (!staff || !staff.active) return false;
  return withImplied(staff.permissions).includes(permission);
}

/** True when the account holds at least one of the permissions. */
export function canAny(staff: Pick<Staff, "active" | "permissions"> | null | undefined, permissions: readonly Permission[]): boolean {
  return permissions.some((p) => can(staff, p));
}

/** The held "manage" permissions that need `permission` as their "view" (empty when nothing in the set depends on it). */
export function dependentsIn(permissions: readonly Permission[], permission: Permission): Permission[] {
  return permissions.filter((p) => IMPLIED_PERMISSIONS[p] === permission);
}

/**
 * Turns one permission on or off in an editable set (ticket 0023). Granting a "manage" also grants its "view";
 * taking away a "view" takes away the "manage" that depends on it. The result is in canonical order.
 */
export function setPermission(permissions: readonly Permission[], permission: Permission, on: boolean): Permission[] {
  const next = new Set<Permission>(permissions);
  if (on) {
    next.add(permission);
  } else {
    next.delete(permission);
    for (const dependent of dependentsIn(permissions, permission)) next.delete(dependent);
  }
  return withImplied([...next]);
}

/** What changed between two permission sets, each in canonical order. */
export function diffPermissions(before: readonly Permission[], after: readonly Permission[]): { added: Permission[]; removed: Permission[] } {
  const a = new Set(withImplied(before));
  const b = new Set(withImplied(after));
  return { added: PERMISSIONS.filter((p) => b.has(p) && !a.has(p)), removed: PERMISSIONS.filter((p) => a.has(p) && !b.has(p)) };
}

/** True when the two sets grant exactly the same functions. */
export function samePermissions(a: readonly Permission[], b: readonly Permission[]): boolean {
  const { added, removed } = diffPermissions(a, b);
  return added.length === 0 && removed.length === 0;
}
