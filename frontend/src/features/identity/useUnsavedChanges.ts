"use client";

import { useCallback, useEffect, useState } from "react";

/**
 * Warns before the customer loses typed changes. A hard navigation (reload, close, address bar) gets the
 * browser's own prompt; a click on any in-app link is held until the customer confirms. The browser's back
 * button cannot be intercepted by the App Router, so it is covered only by the native prompt on reload/close.
 */
export function useUnsavedChanges(dirty: boolean, navigate: (href: string) => void) {
  const [pending, setPending] = useState<string | null>(null);

  useEffect(() => {
    if (!dirty) return;
    const beforeUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault();
      event.returnValue = "";
    };
    const onClick = (event: MouseEvent) => {
      if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      const anchor = (event.target as Element | null)?.closest?.("a[href]") as HTMLAnchorElement | null;
      if (!anchor || (anchor.target && anchor.target !== "_self") || anchor.hasAttribute("download")) return;
      const url = new URL(anchor.href, window.location.href);
      if (url.origin !== window.location.origin) return;
      const href = `${url.pathname}${url.search}${url.hash}`;
      if (href === `${window.location.pathname}${window.location.search}${window.location.hash}`) return;
      event.preventDefault();
      event.stopPropagation();
      setPending(href);
    };
    window.addEventListener("beforeunload", beforeUnload);
    document.addEventListener("click", onClick, true);
    return () => {
      window.removeEventListener("beforeunload", beforeUnload);
      document.removeEventListener("click", onClick, true);
    };
  }, [dirty]);

  const stay = useCallback(() => setPending(null), []);
  const leave = useCallback(() => {
    if (pending) navigate(pending);
    setPending(null);
  }, [pending, navigate]);
  /** Runs `go` now when nothing is unsaved, otherwise asks first. */
  const guard = useCallback((href: string) => (dirty ? setPending(href) : navigate(href)), [dirty, navigate]);

  return { pending, stay, leave, guard };
}
