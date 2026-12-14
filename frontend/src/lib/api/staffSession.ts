import { getStorage } from "./runtime";

/**
 * The staff session (ticket 0017) lives in its own storage key, apart from the mock database and from the
 * customer session, so the two identities can never be mistaken for each other. It holds only who and until
 * when; the account's current state (active, permissions) is always read from the staff store.
 */

export const STAFF_SESSION_KEY = "shopsphere.staff-session";
/** A staff session lasts eight hours. */
export const STAFF_SESSION_TTL_MS = 8 * 60 * 60 * 1000;

export interface StoredStaffSession {
  staffId: string;
  /** Epoch milliseconds. */
  expiresAt: number;
}

const listeners = new Set<() => void>();

/** Raw stored value for `useSyncExternalStore`; empty when signed out. */
export function getStaffSessionSnapshot(): string {
  try {
    return getStorage()?.getItem(STAFF_SESSION_KEY) ?? "";
  } catch {
    return "";
  }
}

export function readStaffSession(): StoredStaffSession | null {
  const raw = getStaffSessionSnapshot();
  if (!raw) return null;
  try {
    const value: unknown = JSON.parse(raw);
    if (typeof value === "object" && value !== null) {
      const v = value as Record<string, unknown>;
      if (typeof v.staffId === "string" && typeof v.expiresAt === "number") return { staffId: v.staffId, expiresAt: v.expiresAt };
    }
  } catch {
    /* a malformed value reads as signed out */
  }
  return null;
}

export function writeStaffSession(session: StoredStaffSession | null): void {
  try {
    if (session) getStorage()?.setItem(STAFF_SESSION_KEY, JSON.stringify(session));
    else getStorage()?.removeItem(STAFF_SESSION_KEY);
  } catch {
    /* storage blocked: the sign-in simply does not persist */
  }
  listeners.forEach((l) => l());
}

export function subscribeStaffSession(onChange: () => void): () => void {
  listeners.add(onChange);
  if (typeof window !== "undefined") window.addEventListener("storage", onChange);
  return () => {
    listeners.delete(onChange);
    if (typeof window !== "undefined") window.removeEventListener("storage", onChange);
  };
}
