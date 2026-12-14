import { staffSignOut } from "@/lib/api";
import { ADMIN_SIGN_IN_PATH } from "./adminNav";

let leaving = false;

/** True for a moment after "Đăng xuất", so the guard does not add a `next` to the sign-in page the staff member is leaving to. */
export function isLeavingAdmin(): boolean {
  return leaving;
}

export async function signOutOfAdmin(router: { replace: (href: string) => void }): Promise<void> {
  leaving = true;
  try {
    await staffSignOut();
    router.replace(ADMIN_SIGN_IN_PATH);
  } finally {
    setTimeout(() => (leaving = false), 3000);
  }
}

/** Tests only. */
export function resetLeavingAdmin(): void {
  leaving = false;
}
