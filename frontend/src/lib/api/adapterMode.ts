/**
 * Which adapter backs `lib/api`. Today only the in-browser mock exists; when the real client lands it is
 * selected with `NEXT_PUBLIC_API_ADAPTER=real`. Anything that only makes sense against the mock (the
 * simulation panel, the state gallery's fixtures) asks here instead of guessing.
 */
export function isMockAdapter(): boolean {
  return process.env.NEXT_PUBLIC_API_ADAPTER !== "real";
}

/**
 * Simulation tools (fast-forward, staff transitions, late payment, refunds) exist only for the mock adapter
 * and never in a production build, so a shipped storefront cannot reach them.
 */
export function simulationToolsEnabled(): boolean {
  return process.env.NODE_ENV !== "production" && isMockAdapter();
}

/** The developer-only state gallery is reachable outside production builds only. */
export function devToolsEnabled(): boolean {
  return process.env.NODE_ENV !== "production";
}
