/** Remembers the last category/search page so the cart's "Tiếp tục mua sắm" can return there. */
export const LAST_LISTING_KEY = "shopsphere.lastListing";

/** Only same-site paths are accepted, so a tampered value can never send the shopper elsewhere. */
export function safeListingHref(value: string | null): string {
  return value && value.startsWith("/") && !value.startsWith("//") && !value.includes("\\") ? value : "/";
}

export function readLastListing(): string {
  try {
    return safeListingHref(window.sessionStorage.getItem(LAST_LISTING_KEY));
  } catch {
    return "/";
  }
}
