"use client";

import { usePathname, useSearchParams } from "next/navigation";
import { useEffect } from "react";
import { LAST_LISTING_KEY } from "./lastListing";

/** Renders nothing; records the current listing URL (path + query) for the cart's continue-shopping link. */
export function RememberListing() {
  const pathname = usePathname();
  const search = useSearchParams().toString();
  useEffect(() => {
    try {
      window.sessionStorage.setItem(LAST_LISTING_KEY, search ? `${pathname}?${search}` : pathname);
    } catch {
      // Storage unavailable (private mode): the link falls back to the home page.
    }
  }, [pathname, search]);
  return null;
}
