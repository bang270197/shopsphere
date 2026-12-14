import { describe, expect, it } from "vitest";
import { checkoutRedirect, type CheckoutGuardInput } from "./guards";

const ok: CheckoutGuardInput = { ready: true, signedIn: true, cartReady: true, lineCount: 2, canCheckout: true, placed: false };

describe("checkoutRedirect", () => {
  it("stays on checkout for a signed-in customer with a buyable cart", () => expect(checkoutRedirect(ok)).toBeNull());
  it("waits until browser storage has been read", () => {
    expect(checkoutRedirect({ ...ok, ready: false, signedIn: false })).toBeNull();
    expect(checkoutRedirect({ ...ok, cartReady: false, lineCount: 0 })).toBeNull();
  });
  it("sends visitors who are not signed in to sign in, then back to checkout", () => {
    expect(checkoutRedirect({ ...ok, signedIn: false })).toBe("/dang-nhap?next=%2Fthanh-toan");
  });
  it("sends an empty cart back to the cart", () => expect(checkoutRedirect({ ...ok, lineCount: 0, canCheckout: false })).toBe("/gio-hang"));
  it("sends a cart with lines that can no longer be bought back to the cart", () => expect(checkoutRedirect({ ...ok, canCheckout: false })).toBe("/gio-hang"));
  it("does not bounce back to the cart after an order was placed (the cart is emptied on purpose)", () => {
    expect(checkoutRedirect({ ...ok, lineCount: 0, canCheckout: false, placed: true })).toBeNull();
  });
});
