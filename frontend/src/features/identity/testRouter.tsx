import { vi } from "vitest";

/** Shared fakes for component tests: the router and next/link as a plain anchor. Call `vi.mock` in the test file with these. */
export const router = { push: vi.fn(), replace: vi.fn() };
export const pathnameRef = { current: "/" };

export function resetRouter(pathname = "/") {
  router.push.mockClear();
  router.replace.mockClear();
  pathnameRef.current = pathname;
}
