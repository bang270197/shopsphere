import { now } from "./runtime";

/** Adapter time for a given simulation offset: the injected clock plus the fast-forward. */
export function currentTimeOf(clockOffsetMs: number): number {
  return now() + clockOffsetMs;
}
