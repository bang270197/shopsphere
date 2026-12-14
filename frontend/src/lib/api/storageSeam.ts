/**
 * The injectable persistence seam shared by the mock database and the catalog store. It lives apart from
 * `runtime.ts` so the catalog store can read it without importing the runtime (which reads the catalog).
 */
export type MockStorage = Pick<Storage, "getItem" | "setItem" | "removeItem">;

let storage: MockStorage | null = null;

/** Injects a storage (tests); `null` restores `window.localStorage`. */
export function setStorage(next: MockStorage | null): void {
  storage = next;
}

/** The injected storage, else `window.localStorage`; `null` on the server or when the browser blocks it. */
export function getStorage(): MockStorage | null {
  if (storage) return storage;
  try {
    return typeof window === "undefined" ? null : window.localStorage;
  } catch {
    return null;
  }
}
