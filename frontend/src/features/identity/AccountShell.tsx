"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { Breadcrumb } from "@/components/Breadcrumb";
import { Avatar } from "./Avatar";
import { signInHref } from "./safeNext";
import { isSigningOut, signOutAndGoHome } from "./signOutFlow";
import { useSession } from "./useSession";

export const ACCOUNT_NAV = [
  { href: "/tai-khoan", label: "Thông tin cá nhân", short: "Thông tin" },
  { href: "/tai-khoan/cap-nhat", label: "Cập nhật hồ sơ", short: "Cập nhật" },
  { href: "/tai-khoan/dia-chi", label: "Địa chỉ giao hàng", short: "Địa chỉ" },
  { href: "/don-hang", label: "Đơn hàng của tôi", short: "Đơn hàng" },
] as const;

function Skeleton() {
  return (
    <div className="mx-auto max-w-7xl px-3 pb-12 pt-4 md:px-8" role="status" aria-label="Đang tải tài khoản">
      <div className="h-5 w-48 animate-pulse rounded bg-line" />
      <div className="mt-4 grid gap-5 md:grid-cols-[16rem_minmax(0,1fr)] lg:grid-cols-[18rem_minmax(0,1fr)]">
        <div className="h-32 animate-pulse rounded-slot bg-line md:h-72" />
        <div className="h-80 animate-pulse rounded-slot bg-line" />
      </div>
    </div>
  );
}

/**
 * Frame and guard for `/tai-khoan/**`: no session (or an expired one) goes to sign-in carrying the path
 * as `next`. Menu on the left from tablet up, tabs on top on phones.
 */
export function AccountShell({ children }: { children: ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const { status, user } = useSession();

  useEffect(() => {
    if (status === "ready" && !user && !isSigningOut()) router.replace(signInHref(pathname));
  }, [status, user, pathname, router]);

  if (status === "loading" || !user) return <Skeleton />;

  const current = ACCOUNT_NAV.find((item) => item.href === pathname) ?? ACCOUNT_NAV[0];
  const signOutButton = "min-h-11 rounded-tile px-3 text-sm font-semibold text-ink-soft hover:bg-mist";

  return (
    <div className="mx-auto max-w-7xl px-3 pb-12 pt-4 md:px-8">
      <Breadcrumb items={[{ label: "Trang chủ", href: "/" }, ...(current.href === "/tai-khoan" ? [{ label: "Tài khoản" }] : [{ label: "Tài khoản", href: "/tai-khoan" }, { label: current.label }])]} />
      <div className="mt-4 grid grid-cols-1 items-start gap-4 md:grid-cols-[16rem_minmax(0,1fr)] md:gap-6 lg:grid-cols-[18rem_minmax(0,1fr)]">
        <aside className="rounded-slot bg-shell p-3 ring-1 ring-line md:p-4">
          <div className="flex items-center gap-3 px-1 pb-3 md:pb-4">
            <Avatar name={user.name} />
            <div className="min-w-0 flex-1">
              <p className="truncate font-display text-base font-semibold">{user.name}</p>
              <p className="truncate text-sm text-ink-soft">{user.email}</p>
            </div>
            <button type="button" onClick={() => void signOutAndGoHome(router)} className={`${signOutButton} border-2 border-line md:hidden`}>
              Đăng xuất
            </button>
          </div>
          <nav aria-label="Tài khoản" className="border-t border-line pt-3">
            <ul className="grid grid-cols-4 gap-1 rounded-tile bg-mist p-1 md:flex md:flex-col md:bg-transparent md:p-0">
              {ACCOUNT_NAV.map((item) => {
                const active = item.href === current.href;
                return (
                  <li key={item.href}>
                    <Link
                      href={item.href}
                      aria-current={active ? "page" : undefined}
                      aria-label={item.label}
                      className={`grid min-h-11 place-items-center rounded-tile px-2 text-center text-sm font-semibold md:flex md:place-items-start md:items-center md:px-3 md:text-left ${active ? "bg-shell text-lagoon-deep shadow-sm md:bg-lagoon-soft md:shadow-none" : "text-ink-soft hover:bg-shell md:hover:bg-mist"}`}
                    >
                      <span className="md:hidden">{item.short}</span>
                      <span className="hidden md:inline">{item.label}</span>
                    </Link>
                  </li>
                );
              })}
              <li className="hidden md:block">
                <button type="button" onClick={() => void signOutAndGoHome(router)} className={`${signOutButton} w-full text-left`}>
                  Đăng xuất
                </button>
              </li>
            </ul>
          </nav>
        </aside>
        <div className="min-w-0">{children}</div>
      </div>
    </div>
  );
}
