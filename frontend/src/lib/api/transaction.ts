import { commerceError } from "./commerceErrors";
import { readDb, writeDb, type MockDb } from "./mockDb";
import { settle } from "./orderEngine";
import { sessionActive } from "./accountRules";
import { getCatalog, now } from "./runtime";

/** Current adapter time: the injected clock plus any simulation fast-forward. */
export function currentTime(db: MockDb = readDb()): number {
  return now() + db.clockOffsetMs;
}

/**
 * Loads the state with every due transition applied (lazy evaluation) and persists that if it changed.
 * Every read and write in the adapter starts here, so a screen never sees a stale order or hold.
 */
export function load(): { db: MockDb; nowMs: number } {
  const base = readDb();
  const nowMs = currentTime(base);
  const db = settle(base, nowMs, getCatalog());
  if (db !== base) writeDb(db);
  return { db, nowMs };
}

/** Runs a write on a draft copy and persists it when the operation succeeds. */
export function transact<T>(operation: (draft: MockDb, nowMs: number) => T): T {
  const { db, nowMs } = load();
  const draft = structuredClone(db);
  const result = operation(draft, nowMs);
  writeDb(draft);
  return result;
}

/** The signed-in user id, or `undefined` when signed out or the session has expired (real time, not the simulated clock). */
export function activeUserId(db: MockDb): string | undefined {
  const userId = db.session?.userId;
  return userId && sessionActive(db.session, now()) && db.users.some((u) => u.id === userId) ? userId : undefined;
}

export function requireUserId(db: MockDb): string {
  const userId = activeUserId(db);
  if (!userId) throw commerceError("UNAUTHENTICATED", "Vui lòng đăng nhập để tiếp tục.");
  return userId;
}
