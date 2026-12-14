import { isCommerceError } from "@/lib/api";
import { STAFF_ADMIN } from "@/lib/labels/admin";
import type { StaffProfileFieldErrors } from "@/lib/models/admin";

/** What a refused staff change says on screen: the adapter's own Vietnamese message for the safety rules, a fixed one otherwise. */
export function staffErrorMessage(error: unknown): string {
  if (isCommerceError(error, "LAST_ADMIN") || isCommerceError(error, "CANNOT_MODIFY_SELF")) return error.message;
  if (isCommerceError(error, "FORBIDDEN")) return STAFF_ADMIN.errors.forbidden;
  if (isCommerceError(error, "VALIDATION_FAILED")) return error.message;
  return STAFF_ADMIN.errors.unknown;
}

export function profileFieldErrors(error: unknown): StaffProfileFieldErrors["fields"] {
  return isCommerceError(error, "VALIDATION_FAILED") ? ((error.details as StaffProfileFieldErrors | undefined)?.fields ?? {}) : {};
}
