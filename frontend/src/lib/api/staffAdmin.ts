import type { StoredStaff } from "../mock/staff";
import type { StaffChange, StaffListQuery, StaffListResult, StaffProfileFieldErrors, StaffProfileInput } from "../models/admin";
import type { Permission, Staff, StaffRole } from "../models/staff";
import { PERMISSIONS, can, defaultPermissions, diffPermissions, samePermissions, withImplied } from "../permissions";
import { commerceError } from "./commerceErrors";
import type { MockDb } from "./mockDb";
import { activeAdminsAfter, checkStaffProfile, filterStaff } from "./staffRules";
import { requireStaffCan } from "./staff";
import { load, transact } from "./transaction";

/**
 * Mock back-office adapter for staff accounts and permissions (ticket 0023). `staff.view` reads, `staff.manage` writes; every
 * function re-checks through `requireStaffCan` (typed `FORBIDDEN`). Safety rules are enforced here, not in the screens:
 * - `CANNOT_MODIFY_SELF`: no deactivating yourself, no changing your own role, no removing your own `staff.manage`;
 * - `LAST_ADMIN`: at least one active Admin must remain (demoting or deactivating the last one is refused);
 * - `VALIDATION_FAILED`: an unknown account, bad profile fields (details: `StaffProfileFieldErrors`), unknown permissions,
 *   or editing the permissions of an Admin (an Admin holds every permission, locked).
 * The saved `permissions[]` is the effective set the guards and menus read, so a change reaches the account's open session
 * at its next navigation (the session re-validation of 0017). Every real change adds a `StaffChange` to the account's history.
 * Not built: creating or deleting accounts, passwords, invitations.
 */

function publicStaff(account: StoredStaff): Staff {
  const { passwordHash: _hash, passwordSalt: _salt, ...profile } = account;
  void _hash;
  void _salt;
  return structuredClone(profile);
}

function find(db: MockDb, id: string): StoredStaff {
  const account = db.staff.find((s) => s.id === id);
  if (!account) throw commerceError("VALIDATION_FAILED", "Không tìm thấy tài khoản nhân viên này.", { staffId: id });
  return account;
}

function record(db: MockDb, nowMs: number, actor: Staff, staffId: string, change: Omit<StaffChange, "id" | "staffId" | "at" | "byId" | "byName">): void {
  const list = (db.staffChanges ??= []);
  list.push({ id: `sc${list.length + 1}`, staffId, at: new Date(nowMs).toISOString(), byId: actor.id, byName: actor.name, ...change });
}

const SELF_MESSAGE = {
  active: "Bạn không thể tự vô hiệu hóa tài khoản của mình.",
  role: "Bạn không thể tự đổi vai trò của mình.",
  manage: "Bạn không thể tự gỡ quyền quản lý nhân viên của mình.",
} as const;
export const LAST_ADMIN_MESSAGE = "Phải luôn có ít nhất một quản trị viên đang hoạt động. Hãy chỉ định một quản trị viên khác trước.";

/** Accounts for the list screen, searched and filtered (Admins first, then by name). Needs `staff.view`. */
export async function listStaff(query: StaffListQuery = {}): Promise<StaffListResult> {
  const { db } = load();
  requireStaffCan(db, "staff.view");
  const all = db.staff.map(publicStaff);
  const items = filterStaff(all, query);
  return { items, total: items.length, overall: all.length };
}

/** One account. An unknown id throws `VALIDATION_FAILED`. Needs `staff.view`. */
export async function getStaff(id: string): Promise<Staff> {
  const { db } = load();
  requireStaffCan(db, "staff.view");
  return publicStaff(find(db, id));
}

/** The account's change history, newest first. Needs `staff.view`. */
export async function listStaffChanges(id: string): Promise<StaffChange[]> {
  const { db } = load();
  requireStaffCan(db, "staff.view");
  find(db, id);
  return structuredClone((db.staffChanges ?? []).filter((c) => c.staffId === id).reverse());
}

/** Name and phone (the email is the sign-in identity and never changes). Field messages arrive as `VALIDATION_FAILED` details. Needs `staff.manage`. */
export async function updateStaffProfile(id: string, input: StaffProfileInput): Promise<Staff> {
  return transact((db, nowMs) => {
    const actor = requireStaffCan(db, "staff.manage");
    const account = find(db, id);
    const { value, errors } = checkStaffProfile(input);
    if (Object.keys(errors).length > 0) throw commerceError("VALIDATION_FAILED", "Vui lòng kiểm tra lại các trường được đánh dấu.", { fields: errors } satisfies StaffProfileFieldErrors);
    const fields: ("name" | "phone")[] = [];
    if (value.name !== account.name) fields.push("name");
    if (value.phone !== account.phone) fields.push("phone");
    if (fields.length > 0) {
      account.name = value.name;
      account.phone = value.phone;
      record(db, nowMs, actor, id, { kind: "PROFILE", fields });
    }
    return publicStaff(account);
  });
}

/**
 * Staff to Admin grants every permission (locked); Admin to Staff resets to the Staff defaults of 0017 (customise afterwards with
 * `setStaffPermissions`). The same role is a no-op. `CANNOT_MODIFY_SELF` for your own account, `LAST_ADMIN` when it would demote the
 * only active Admin. Needs `staff.manage`.
 */
export async function setStaffRole(id: string, role: StaffRole): Promise<Staff> {
  return transact((db, nowMs) => {
    const actor = requireStaffCan(db, "staff.manage");
    const account = find(db, id);
    if (role !== "ADMIN" && role !== "STAFF") throw commerceError("VALIDATION_FAILED", "Vai trò không hợp lệ.");
    if (account.role === role) return publicStaff(account);
    if (account.id === actor.id) throw commerceError("CANNOT_MODIFY_SELF", SELF_MESSAGE.role, { rule: "role" });
    if (activeAdminsAfter(db.staff, id, { role }) < 1) throw commerceError("LAST_ADMIN", LAST_ADMIN_MESSAGE);
    const before = account.permissions;
    const from = account.role;
    account.role = role;
    account.permissions = defaultPermissions(role);
    record(db, nowMs, actor, id, { kind: "ROLE", fromRole: from, toRole: role, ...diffPermissions(before, account.permissions) });
    return publicStaff(account);
  });
}

/**
 * Replaces a Staff account's permission set. "Manage" permissions bring their "view" (the saved set is normalised), unknown values and an
 * Admin's account are refused with `VALIDATION_FAILED`, and you cannot leave yourself without `staff.manage` (`CANNOT_MODIFY_SELF`).
 * An unchanged set records nothing. Needs `staff.manage`.
 */
export async function setStaffPermissions(id: string, permissions: readonly Permission[]): Promise<Staff> {
  return transact((db, nowMs) => {
    const actor = requireStaffCan(db, "staff.manage");
    const account = find(db, id);
    if (!Array.isArray(permissions) || permissions.some((p) => !PERMISSIONS.includes(p))) throw commerceError("VALIDATION_FAILED", "Danh sách quyền không hợp lệ.");
    if (account.role === "ADMIN") throw commerceError("VALIDATION_FAILED", "Quản trị viên luôn có toàn bộ quyền. Hãy đổi vai trò sang Nhân viên trước khi tùy chỉnh quyền.");
    const next = withImplied(permissions);
    if (account.id === actor.id && !can({ active: true, permissions: next }, "staff.manage")) throw commerceError("CANNOT_MODIFY_SELF", SELF_MESSAGE.manage, { rule: "manage" });
    if (!samePermissions(account.permissions, next)) {
      const diff = diffPermissions(account.permissions, next);
      account.permissions = next;
      record(db, nowMs, actor, id, { kind: "PERMISSIONS", ...diff });
    }
    return publicStaff(account);
  });
}

/**
 * Activates or deactivates an account. A deactivated account cannot sign in and its open session ends at its next navigation.
 * `CANNOT_MODIFY_SELF` for your own account, `LAST_ADMIN` when it would deactivate the only active Admin. Needs `staff.manage`.
 */
export async function setStaffActive(id: string, active: boolean): Promise<Staff> {
  return transact((db, nowMs) => {
    const actor = requireStaffCan(db, "staff.manage");
    const account = find(db, id);
    if (account.active === active) return publicStaff(account);
    if (!active && account.id === actor.id) throw commerceError("CANNOT_MODIFY_SELF", SELF_MESSAGE.active, { rule: "active" });
    if (activeAdminsAfter(db.staff, id, { active }) < 1) throw commerceError("LAST_ADMIN", LAST_ADMIN_MESSAGE);
    account.active = active;
    record(db, nowMs, actor, id, { kind: "STATUS", active });
    return publicStaff(account);
  });
}
