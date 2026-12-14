"use client";

import { useEffect } from "react";

/** Time between re-reads of an order while the tab is visible. */
export const REFRESH_MS = 5000;

/**
 * Keeps a screen fresh: calls `refresh` every few seconds while the tab is visible, and at once when the tab
 * becomes visible or the window regains focus. (Mock now; polling or server events with the real API.)
 */
export function useRefreshWhileVisible(refresh: () => void, intervalMs: number = REFRESH_MS): void {
  useEffect(() => {
    const run = () => {
      if (document.visibilityState === "visible") refresh();
    };
    const timer = window.setInterval(run, intervalMs);
    window.addEventListener("focus", run);
    document.addEventListener("visibilitychange", run);
    return () => {
      window.clearInterval(timer);
      window.removeEventListener("focus", run);
      document.removeEventListener("visibilitychange", run);
    };
  }, [refresh, intervalMs]);
}
