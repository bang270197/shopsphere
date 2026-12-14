import { resetDb } from "./mockDb";
import { resetRuntime, setClock, setDemoSeed, setStorage, type MockStorage } from "./runtime";
import { signIn } from "./identity";
import { DEMO_PASSWORD, DEMO_USER } from "../mock/users";

/** Test helpers: an in-memory store, a controllable clock and a signed-in demo user. */
export function memoryStorage(): MockStorage {
  const map = new Map<string, string>();
  return {
    getItem: (k) => map.get(k) ?? null,
    setItem: (k, v) => void map.set(k, v),
    removeItem: (k) => void map.delete(k),
  };
}

export const T0 = Date.UTC(2026, 11, 12, 3, 0, 0); // 12/12/2026 10:00 in Vietnam

export interface Fixture {
  storage: MockStorage;
  /** Moves the fake clock to `T0 + ms`. */
  at(ms: number): void;
  /** Moves the fake clock forward by `ms`. */
  advance(ms: number): void;
}

/** `seeded: true` keeps the demo order history (15 orders) the mock database starts with; tests default to an empty history. */
export async function setup({ signedIn = true, seeded = false }: { signedIn?: boolean; seeded?: boolean } = {}): Promise<Fixture> {
  resetRuntime();
  setDemoSeed(seeded);
  const storage = memoryStorage();
  setStorage(storage);
  resetDb();
  let t = T0;
  setClock(() => t);
  if (signedIn) await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
  return { storage, at: (ms) => void (t = T0 + ms), advance: (ms) => void (t += ms) };
}

export function teardown(): void {
  resetRuntime();
}

/** Signs in a seeded back-office account (ticket 0017). The staff session is kept apart from the customer session. */
export async function signInStaff(email: string, password: string): Promise<void> {
  const { staffSignIn } = await import("./staff");
  await staffSignIn({ email, password });
}
export const signInAsAdmin = () => signInStaff("admin@shopsphere.vn", "quantri123");
export const signInAsStaff = () => signInStaff("thuha@shopsphere.vn", "nhanvien123");
