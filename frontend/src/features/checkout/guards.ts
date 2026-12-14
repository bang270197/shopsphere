import { signInHref } from "@/features/identity/safeNext";

export const CHECKOUT_PATH = "/thanh-toan";
export const CART_PATH = "/gio-hang";

export interface CheckoutGuardInput {
  /** Browser storage has been read (not the server or first paint). */
  ready: boolean;
  signedIn: boolean;
  cartReady: boolean;
  /** Lines in the cart, valid or not. */
  lineCount: number;
  /** Every line can be bought (cart summary `canCheckout`). */
  canCheckout: boolean;
  /** An order has just been placed: the cart was emptied on purpose, do not bounce back to it. */
  placed: boolean;
}

/**
 * Where checkout must send the visitor instead of showing the page, or `null` to stay: unsigned
 * visitors sign in first (the Owner wants saved addresses); an empty cart, or one with lines that can
 * no longer be bought, goes back to the cart.
 */
export function checkoutRedirect(input: CheckoutGuardInput): string | null {
  if (!input.ready || input.placed) return null;
  if (!input.signedIn) return signInHref(CHECKOUT_PATH);
  if (!input.cartReady) return null;
  if (input.lineCount === 0 || !input.canCheckout) return CART_PATH;
  return null;
}
