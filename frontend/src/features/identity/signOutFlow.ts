import { signOut } from "@/lib/api";

let leaving = false;

/** True for a moment after the customer chose "Đăng xuất", so route guards do not bounce them to sign-in on the way out. */
export function isSigningOut(): boolean {
  return leaving;
}

/** Ends the session (the cart is untouched) and goes to the home page. */
export async function signOutAndGoHome(router: { replace: (href: string) => void }): Promise<void> {
  leaving = true;
  try {
    await signOut();
    router.replace("/");
  } finally {
    setTimeout(() => (leaving = false), 3000);
  }
}

/** Tests only: forgets a sign-out that is still "in progress". */
export function resetSigningOut(): void {
  leaving = false;
}
