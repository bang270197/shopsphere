/**
 * Draft API contract for back-office staff (ticket 0017). Staff are a separate identity from customers: a
 * staff session never acts as a customer and a customer session never grants admin access. The codes are
 * technical references; screens show the Vietnamese labels from `lib/labels/vi.ts`.
 */

export type StaffRole = "ADMIN" | "STAFF";

/** The one list of functions a staff account can be allowed to use. */
export type Permission =
  | "dashboard.view"
  | "products.view"
  | "products.manage"
  | "categories.manage"
  | "inventory.view"
  | "inventory.adjust"
  | "orders.view"
  | "orders.manage"
  | "fulfilment.manage"
  | "staff.view"
  | "staff.manage";

/** A staff account without credentials. `permissions` is the effective set (role defaults unless customised in 0023). */
export interface Staff {
  id: string;
  name: string;
  email: string;
  /** 10 digits, starting with 0. */
  phone: string;
  role: StaffRole;
  /** A deactivated account cannot sign in and an open session stops working on the next navigation. */
  active: boolean;
  permissions: Permission[];
  /** ISO timestamps. */
  createdAt: string;
  lastLoginAt: string | null;
}

/** Draft session contract: a stateless token would carry the same facts. 8-hour expiry. */
export interface StaffSession {
  staffId: string;
  name: string;
  role: StaffRole;
  /** Epoch milliseconds; the session is invalid from this instant. */
  expiresAt: number;
}

export interface StaffSignInInput {
  email: string;
  password: string;
}

/** Why a stored staff session no longer grants access. */
export type StaffAccessLoss = "expired" | "disabled";
