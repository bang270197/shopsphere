import type { StaffListQuery, StaffProfileFieldErrors, StaffProfileInput } from "../models/admin";
import type { Staff } from "../models/staff";
import { foldText } from "../slug";
import { normalizeName, normalizePhone, validateName, validatePhone } from "./accountRules";

/** Pure rules of the staff-account screens (ticket 0023), shared by the forms and the adapter. */

/** Admins first, then by name (Vietnamese order). */
export function sortStaff<T extends Pick<Staff, "role" | "name">>(items: readonly T[]): T[] {
  return [...items].sort((a, b) => (a.role === b.role ? 0 : a.role === "ADMIN" ? -1 : 1) || a.name.localeCompare(b.name, "vi"));
}

export function filterStaff(items: readonly Staff[], query: StaffListQuery): Staff[] {
  const q = foldText(query.q ?? "");
  return sortStaff(
    items.filter((s) => {
      if (query.role && s.role !== query.role) return false;
      if (query.active !== undefined && s.active !== query.active) return false;
      return q === "" || foldText(s.name).includes(q) || foldText(s.email).includes(q);
    }),
  );
}

/** Trimmed, single-spaced values plus the per-field messages (empty when valid). */
export function checkStaffProfile(input: StaffProfileInput): { value: StaffProfileInput; errors: StaffProfileFieldErrors["fields"] } {
  const errors: StaffProfileFieldErrors["fields"] = {};
  const nameError = validateName(input.name);
  const phoneError = validatePhone(input.phone);
  if (nameError) errors.name = nameError;
  if (phoneError) errors.phone = phoneError;
  return { value: { name: normalizeName(input.name), phone: normalizePhone(input.phone) }, errors };
}

/** How many accounts would still be active Admins after `change` is applied to the account `id`. */
export function activeAdminsAfter(accounts: readonly Pick<Staff, "id" | "role" | "active">[], id: string, change: Partial<Pick<Staff, "role" | "active">>): number {
  return accounts.filter((s) => {
    const next = s.id === id ? { ...s, ...change } : s;
    return next.role === "ADMIN" && next.active;
  }).length;
}
