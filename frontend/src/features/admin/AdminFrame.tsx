"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useRef, type ReactNode } from "react";
import { Logo } from "@/components/Logo";
import { staffSignOut } from "@/lib/api";
import { ADMIN_BRAND, ADMIN_SHELL, STAFF_ROLE_LABEL } from "@/lib/labels/admin";
import type { Staff } from "@/lib/models/staff";
import { ADMIN_SIGN_IN_PATH, adminSignInHref, navItemFor, permissionForPath, visibleNav } from "./adminNav";
import { isLeavingAdmin, signOutOfAdmin } from "./adminSignOutFlow";
import { ForbiddenPage } from "./ForbiddenPage";
import { useStaff } from "./useStaff";
import { can } from "@/lib/permissions";

function Skeleton() {
  return (
    <div id="main" role="status" aria-label={ADMIN_SHELL.loading} className="min-h-dvh p-6">
      <div className="h-8 w-56 animate-pulse rounded bg-line" />
      <div className="mt-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {[0, 1, 2, 3].map((i) => (
          <div key={i} className="h-28 animate-pulse rounded-tile bg-line" />
        ))}
      </div>
    </div>
  );
}

const ROLE_STYLE = { ADMIN: "bg-marigold-soft text-amber-deep", STAFF: "bg-slate-soft text-slate-deep" } as const;

export function RoleBadge({ role }: { role: Staff["role"] }) {
  return <span className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ${ROLE_STYLE[role]}`}>{STAFF_ROLE_LABEL[role]}</span>;
}

function Shell({ staff, children }: { staff: Staff; children: ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const items = visibleNav(staff);
  const current = navItemFor(pathname);
  return (
    <div className="min-h-dvh md:grid md:grid-cols-[13.5rem_minmax(0,1fr)] md:grid-rows-[auto_1fr] lg:grid-cols-[15rem_minmax(0,1fr)]">
      <header className="flex min-h-14 flex-wrap items-center gap-x-3 gap-y-1 border-b border-line bg-shell px-3 py-2 md:col-start-2 md:row-start-1 md:justify-end md:px-6">
        <Link href="/admin" aria-label={`${ADMIN_BRAND}, trang tổng quan`} className="mr-auto md:hidden">
          <Logo />
        </Link>
        <Link href="/" className="rounded-tile px-2.5 py-1.5 text-sm font-medium text-lagoon hover:bg-lagoon-soft">
          {ADMIN_SHELL.viewShop}
        </Link>
        <span className="hidden h-5 w-px bg-line sm:block" aria-hidden="true" />
        <p className="flex items-center gap-2 text-sm">
          <span className="max-w-44 truncate font-semibold sm:max-w-60">{staff.name}</span>
          <RoleBadge role={staff.role} />
        </p>
        <button type="button" onClick={() => void signOutOfAdmin(router)} className="rounded-tile border border-line px-3 py-1.5 text-sm font-semibold hover:bg-mist">
          {ADMIN_SHELL.signOut}
        </button>
      </header>

      <aside className="border-b border-line bg-shell md:col-start-1 md:row-span-2 md:row-start-1 md:border-b-0 md:border-r">
        <div className="hidden h-14 items-center border-b border-line px-4 md:flex">
          <Link href="/admin" aria-label={`${ADMIN_BRAND}, trang tổng quan`} className="flex flex-col leading-tight">
            <Logo />
            <span className="ml-[2.625rem] -mt-1 text-xs font-medium text-ink-soft">Quản trị</span>
          </Link>
        </div>
        <nav aria-label={ADMIN_SHELL.nav} className="px-2 py-2 md:sticky md:top-0 md:px-3 md:py-3">
          <ul className="no-scrollbar flex gap-1 overflow-x-auto md:flex-col md:overflow-visible">
            {items.map((item) => {
              const active = current?.href === item.href;
              return (
                <li key={item.href} className="shrink-0">
                  <Link
                    href={item.href}
                    aria-current={active ? "page" : undefined}
                    className={`flex min-h-10 items-center whitespace-nowrap rounded-tile px-3 text-sm font-semibold md:border-l-4 ${active ? "bg-lagoon-soft text-lagoon-deep md:border-lagoon" : "text-ink-soft hover:bg-mist md:border-transparent"}`}
                  >
                    {item.label}
                  </Link>
                </li>
              );
            })}
          </ul>
        </nav>
      </aside>

      <main id="main" className="min-w-0 px-3 py-5 md:col-start-2 md:row-start-2 md:px-6 md:py-6">
        {children}
      </main>
    </div>
  );
}

/**
 * Frame and guard for `/admin/**`. The sign-in page is shown bare. Everything else needs a working staff session
 * (re-validated against the account on each navigation): without one the visitor goes to the staff sign-in carrying the
 * path as `next`; with one but without the section's permission the 403 page replaces the content inside the shell.
 */
export function AdminFrame({ children }: { children: ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const { status, access } = useStaff();
  const { staff, loss } = access;
  const onSignIn = pathname === ADMIN_SIGN_IN_PATH;

  // The path already sent to sign-in: dropping the dead session below changes `loss`, and a second redirect must not replace the first.
  const sentFrom = useRef<string | null>(null);

  useEffect(() => {
    if (staff) sentFrom.current = null;
    if (onSignIn || status !== "ready" || staff || isLeavingAdmin() || sentFrom.current === pathname) return;
    sentFrom.current = pathname;
    router.replace(adminSignInHref(pathname, loss));
    // A session that no longer works is dropped, so it cannot come back to life later.
    if (loss) void staffSignOut();
  }, [onSignIn, status, staff, loss, pathname, router]);

  if (onSignIn) return <main id="main" className="min-h-dvh">{children}</main>;
  if (status === "loading" || !staff) return <Skeleton />;

  const needed = permissionForPath(pathname);
  const allowed = needed === undefined || can(staff, needed);
  return <Shell staff={staff}>{allowed ? children : <ForbiddenPage staff={staff} />}</Shell>;
}
