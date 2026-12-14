import type { Address } from "../models/identity";
import type { StaffChange, StockMovement } from "../models/admin";
import type { Order } from "../models/order";
import { DEMO_ADDRESSES, DEMO_STORED_USER, DEMO_USER, type StoredUser } from "../mock/users";
import { SEEDED_STAFF, type StoredStaff } from "../mock/staff";
import { seedDemoOrders } from "./demoOrders";
import { currentTimeOf } from "./clock";
import { getStorage, isDemoSeedEnabled } from "./runtime";

/**
 * The mock backend's persisted state (one JSON document in localStorage). It stands in for the
 * database the real `identity`, `order`, `payment` and `inventory` modules will own; the
 * browser cart is separate and holds identity and quantity only.
 */
export interface MockDb {
  version: 1;
  /** Accounts, with salted password digests only (never a plaintext password). */
  users: StoredUser[];
  /** Back-office accounts (0017), with salted password digests only. Separate from `users`; the staff session lives in its own storage key. */
  staff: StoredStaff[];
  /** Change history of staff accounts (0023): who changed role, permissions, status or profile, and when. Newest last; the adapter reads it newest first. */
  staffChanges?: StaffChange[];
  /** Signed-in user, if any; `expiresAt` is epoch milliseconds. */
  session: { userId: string; expiresAt?: number } | null;
  /** Address book per user id. */
  addresses: Record<string, Address[]>;
  orders: Order[];
  /** Units physically shipped per stock key (`productId` or `productId::variantSku`): the onHand decrement. */
  shipped: Record<string, number>;
  /** System stock movements (0020): the on-hand decrease written when an order ships. Staff adjustments live in the catalog document. */
  movements?: StockMovement[];
  /** Last order sequence per yyyymmdd. */
  orderSeq: Record<string, number>;
  addressSeq: number;
  /** Idempotency key to order code. */
  idempotency: Record<string, string>;
  /** Simulation only: how far the clock was fast-forwarded. */
  clockOffsetMs: number;
  /** Set once the demo order history was added for the seeded customer (mock only). */
  demoSeeded?: boolean;
}

export const DB_STORAGE_KEY = "shopsphere.mock-db";

export function freshDb(): MockDb {
  return {
    version: 1,
    users: [structuredClone(DEMO_STORED_USER)],
    staff: structuredClone(SEEDED_STAFF),
    session: null,
    addresses: { [DEMO_USER.id]: structuredClone(DEMO_ADDRESSES) },
    orders: [],
    shipped: {},
    orderSeq: {},
    addressSeq: 0,
    idempotency: {},
    clockOffsetMs: 0,
  };
}

function isDb(value: unknown): value is MockDb {
  if (typeof value !== "object" || value === null) return false;
  const v = value as Record<string, unknown>;
  return (
    v.version === 1 &&
    (v.users === undefined || Array.isArray(v.users)) &&
    (v.staff === undefined || Array.isArray(v.staff)) &&
    Array.isArray(v.orders) &&
    typeof v.addresses === "object" && v.addresses !== null &&
    typeof v.shipped === "object" && v.shipped !== null &&
    typeof v.orderSeq === "object" && v.orderSeq !== null &&
    typeof v.idempotency === "object" && v.idempotency !== null &&
    typeof v.clockOffsetMs === "number"
  );
}

const listeners = new Set<() => void>();
let cache: { raw: string | null; db: MockDb } | null = null;

/** Raw stored document for `useSyncExternalStore` (a string compares by value). Empty when nothing is stored. */
export function getDbSnapshot(): string {
  try {
    return getStorage()?.getItem(DB_STORAGE_KEY) ?? "";
  } catch {
    return "";
  }
}

/**
 * The current state. Treat it as read-only: operations clone it into a draft, change the draft and
 * `writeDb` it. A missing or malformed document yields a freshly seeded state (not written until needed).
 */
export function readDb(): MockDb {
  const raw = getDbSnapshot() || null;
  if (cache && cache.raw === raw) return cache.db;
  let db: MockDb | undefined;
  if (raw) {
    try {
      const parsed: unknown = JSON.parse(raw);
      // Documents saved before staff existed (or before users did) get the seeded accounts added.
      if (isDb(parsed)) db = { ...parsed, users: parsed.users ?? [structuredClone(DEMO_STORED_USER)], staff: parsed.staff ?? structuredClone(SEEDED_STAFF) };
    } catch {
      /* fall through to a fresh state */
    }
  }
  const base = db ?? freshDb();
  const next = seedIfNeeded(base);
  if (next !== base) {
    // Persist the seeded history without notifying subscribers (this runs during reads), so its dates stay put across reloads.
    const seededRaw = JSON.stringify(next);
    try {
      getStorage()?.setItem(DB_STORAGE_KEY, seededRaw);
      cache = { raw: seededRaw, db: next };
      return next;
    } catch {
      /* storage blocked: keep the seeded state in memory for this raw document */
    }
  }
  cache = { raw, db: next };
  return next;
}

/** Adds the demo order history once, for a browser with storage, relative to the adapter clock. */
function seedIfNeeded(db: MockDb): MockDb {
  if (db.demoSeeded || !isDemoSeedEnabled() || !getStorage() || !db.users.some((u) => u.id === DEMO_USER.id)) return db;
  return seedDemoOrders(structuredClone(db), currentTimeOf(db.clockOffsetMs));
}

export function writeDb(db: MockDb): void {
  const raw = JSON.stringify(db);
  try {
    getStorage()?.setItem(DB_STORAGE_KEY, raw);
  } catch {
    /* storage full or blocked: the next read falls back to the last stored state */
  }
  cache = { raw, db };
  listeners.forEach((l) => l());
}

/** Clears the mock backend (sign-out of everything, orders, address edits). */
export function resetDb(): void {
  try {
    getStorage()?.removeItem(DB_STORAGE_KEY);
  } catch {
    /* ignore */
  }
  cache = null;
  listeners.forEach((l) => l());
}

export function subscribeDb(onChange: () => void): () => void {
  listeners.add(onChange);
  if (typeof window !== "undefined") window.addEventListener("storage", onChange);
  return () => {
    listeners.delete(onChange);
    if (typeof window !== "undefined") window.removeEventListener("storage", onChange);
  };
}
