import { beforeEach, describe, expect, it } from "vitest";
import { LAST_LISTING_KEY, readLastListing, safeListingHref } from "./lastListing";

beforeEach(() => window.sessionStorage.clear());

describe("last listing", () => {
  it("defaults to the home page", () => {
    expect(readLastListing()).toBe("/");
  });
  it("returns the remembered same-site listing", () => {
    window.sessionStorage.setItem(LAST_LISTING_KEY, "/danh-muc/laptop?trang=2");
    expect(readLastListing()).toBe("/danh-muc/laptop?trang=2");
  });
  it("rejects values that could leave the site", () => {
    expect(safeListingHref("//evil.example")).toBe("/");
    expect(safeListingHref("https://evil.example")).toBe("/");
    expect(safeListingHref("/\\evil.example")).toBe("/");
    expect(safeListingHref(null)).toBe("/");
  });
});
