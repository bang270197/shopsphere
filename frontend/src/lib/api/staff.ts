import { getCatalogView } from "./catalogStore";
import type { StoredStaff } from "../mock/staff";
import type { DashboardStats } from "../models/admin";
import type { Permission, Staff, StaffAccessLoss, StaffSession, StaffSignInInput } from "../models/staff";
import { can } from "../permissions";
import { normalizeEmail, sessionActive } from "./accountRules";
import { commerceError } from "./commerceErrors";
import { dashboardStats } from "./dashboardStats";
import { inventorySkus } from "./inventory";
import { readDb, type MockDb } from "./mockDb";
import { digestsMatch, hashPassword } from "./passwordHash";
import { now } from "./runtime";
import { STAFF_SESSION_TTL_MS, readStaffSession, writeStaffSession } from "./staffSession";
import { load, transact } from "./transaction";

/**
 * Mock back-office adapter (ticket 0017). Staff are a separate identity from customers: their own accounts
 * (`db.staff`), their own session storage key and their own permission checks. A customer session never
 * grants anything here and a staff session never acts as a customer. Every admin function re-checks the
 * permission through `requireStaffCan` and throws a typed `FORBIDDEN`: the UI checks are convenience, this is the authority.
 * Passwords are kept as a salted SHA-256 digest only (mock-only, see `passwordHash.ts`).
 */

const UNKNOWN_ACCOUNT_SALT = "00000000000000000000000000000000";
const INVALID_STAFF_CREDENTIALS_MESSAGE = "Email hoặc mật khẩu không đúng.";
export const ACCOUNT_DISABLED_MESSAGE = "Tài khoản đã bị vô hiệu hóa";
export const FORBIDDEN_MESSAGE = "Bạn không có quyền truy cập chức năng này";

function publicStaff(account: StoredStaff): Staff {
  const { passwordHash: _hash, passwordSalt: _salt, ...profile } = account;
  void _hash;
  void _salt;
  return structuredClone(profile);
}

export interface StaffAccess {
  /** The signed-in, active account with its current permissions, or `null`. */
  staff: Staff | null;
  /** Why a stored session no longer works; absent when simply signed out. */
  loss?: StaffAccessLoss;
  /** Epoch ms the session ends (only while it works). */
  expiresAt?: number;
}

/**
 * Re-validates the stored session against the account: expired, removed or deactivated accounts read as signed out
 * (with the reason), and the permissions are always the account's current ones.
 */
export function peekStaffAccess(db: MockDb = readDb()): StaffAccess {
  const session = readStaffSession();
  if (!session) return { staff: null };
  if (!sessionActive(session, now())) return { staff: null, loss: "expired" };
  const account = db.staff.find((s) => s.id === session.staffId);
  if (!account || !account.active) return { staff: null, loss: "disabled" };
  return { staff: publicStaff(account), expiresAt: session.expiresAt };
}

export function peekStaff(): Staff | null {
  return peekStaffAccess().staff;
}

function toSession(staff: Staff, expiresAt: number): StaffSession {
  return { staffId: staff.id, name: staff.name, role: staff.role, expiresAt };
}

export async function getStaffSession(): Promise<StaffSession | null> {
  const { staff, expiresAt } = peekStaffAccess();
  return staff && expiresAt !== undefined ? toSession(staff, expiresAt) : null;
}

/**
 * Staff sign-in with email and password. The failure never says which part was wrong; a correct password on a
 * deactivated account is refused with `ACCOUNT_DISABLED` ("Tài khoản đã bị vô hiệu hóa") and opens no session.
 */
export async function staffSignIn(input: StaffSignInInput): Promise<StaffSession> {
  const email = normalizeEmail(input.email);
  const account = readDb().staff.find((s) => s.email === email);
  const digest = await hashPassword(input.password, account?.passwordSalt ?? UNKNOWN_ACCOUNT_SALT);
  if (!account || !digestsMatch(digest, account.passwordHash)) throw commerceError("INVALID_CREDENTIALS", INVALID_STAFF_CREDENTIALS_MESSAGE);
  if (!account.active) throw commerceError("ACCOUNT_DISABLED", ACCOUNT_DISABLED_MESSAGE);
  const staff = transact((db, nowMs) => {
    const stored = db.staff.find((s) => s.id === account.id)!;
    stored.lastLoginAt = new Date(nowMs).toISOString();
    return publicStaff(stored);
  });
  const expiresAt = now() + STAFF_SESSION_TTL_MS;
  writeStaffSession({ staffId: staff.id, expiresAt });
  return toSession(staff, expiresAt);
}

/** Ends the staff session only; a customer session in the same browser is untouched. */
export async function staffSignOut(): Promise<void> {
  writeStaffSession(null);
}

/**
 * The authority behind every admin function: the signed-in staff member, or a typed error.
 * `UNAUTHENTICATED` without a working staff session, `FORBIDDEN` without the permission.
 */
export function requireStaffCan(db: MockDb, permission: Permission): Staff {
  const { staff, loss } = peekStaffAccess(db);
  if (!staff) {
    if (loss === "disabled") throw commerceError("ACCOUNT_DISABLED", ACCOUNT_DISABLED_MESSAGE);
    throw commerceError("UNAUTHENTICATED", "Vui lòng đăng nhập tài khoản nhân viên để tiếp tục.");
  }
  if (!can(staff, permission)) throw commerceError("FORBIDDEN", FORBIDDEN_MESSAGE, { permission });
  return staff;
}

/**
 * The dashboard figures over every order in the mock database (not only one customer's), with due expiries applied.
 * Needs `dashboard.view`; it returns counts only, so it does not need `orders.view`.
 */
export async function getDashboardStats(): Promise<DashboardStats> {
  const { db, nowMs } = load();
  requireStaffCan(db, "dashboard.view");
  const { products, isVisible } = getCatalogView();
  // "Hidden" counts every product off the storefront: hidden itself or in a hidden category (0018).
  return dashboardStats(db.orders, products.map((p) => ({ id: p.id, hidden: !isVisible(p.id) })), inventorySkus(db, products, { includeInactive: false }), nowMs);
}
