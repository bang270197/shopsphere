"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ChevronIcon, UserIcon } from "@/components/Icons";
import { Avatar } from "./Avatar";
import { signOutAndGoHome } from "./signOutFlow";
import { useSession } from "./useSession";

const entry = "grid min-h-11 w-full items-center rounded-tile px-3 text-left text-sm font-medium hover:bg-mist";

/**
 * The header's account entry: "Đăng nhập / Đăng ký" when signed out, the customer's name with a small menu
 * (Tài khoản, Địa chỉ, Đăng xuất) when signed in. Server render and first paint show the signed-out link.
 */
export function HeaderAccount() {
  const router = useRouter();
  const pathname = usePathname();
  const { user } = useSession();
  // The menu belongs to the page it was opened on: navigating closes it.
  const [openedAt, setOpenedAt] = useState<string | null>(null);
  const open = openedAt === pathname;
  const setOpen = (value: boolean | ((o: boolean) => boolean)) => setOpenedAt((current) => ((typeof value === "function" ? value(current === pathname) : value) ? pathname : null));
  const root = useRef<HTMLDivElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (!open) return;
    const onPointer = (e: PointerEvent) => {
      if (!root.current?.contains(e.target as Node)) setOpenedAt(null);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        setOpenedAt(null);
        trigger.current?.focus();
      }
    };
    document.addEventListener("pointerdown", onPointer);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("pointerdown", onPointer);
      document.removeEventListener("keydown", onKey);
    };
  }, [open]);

  if (!user) {
    return (
      <Link href="/dang-nhap" className="flex min-h-11 items-center gap-2 rounded-full px-3 text-sm font-medium hover:bg-mist">
        <UserIcon />
        <span className="hidden lg:inline">Đăng nhập / Đăng ký</span>
        <span className="sr-only lg:hidden">Đăng nhập hoặc đăng ký</span>
      </Link>
    );
  }

  return (
    <div ref={root} className="relative" onBlur={(e) => !e.currentTarget.contains(e.relatedTarget) && setOpen(false)}>
      <button
        ref={trigger}
        type="button"
        aria-expanded={open}
        aria-controls="account-menu"
        onClick={() => setOpen((o) => !o)}
        className="flex min-h-11 items-center gap-2 rounded-full px-2 text-sm font-medium hover:bg-mist lg:pl-2 lg:pr-3"
      >
        <Avatar name={user.name} className="size-8 text-xs" />
        <span className="hidden max-w-36 truncate lg:inline">{user.name}</span>
        <span className="sr-only lg:hidden">Tài khoản của {user.name}</span>
        <ChevronIcon className="hidden size-4 lg:block" />
      </button>
      {open && (
        <div id="account-menu" className="absolute right-0 top-full z-50 mt-2 w-60 rounded-tile border border-line bg-shell p-1.5 shadow-lg">
          <div className="px-3 py-2">
            <p className="truncate text-sm font-semibold">{user.name}</p>
            <p className="truncate text-xs text-ink-soft">{user.email}</p>
          </div>
          <ul className="border-t border-line pt-1">
            <li>
              <Link href="/tai-khoan" className={entry}>
                Tài khoản
              </Link>
            </li>
            <li>
              <Link href="/don-hang" className={entry}>
                Đơn hàng của tôi
              </Link>
            </li>
            <li>
              <Link href="/tai-khoan/dia-chi" className={entry}>
                Địa chỉ
              </Link>
            </li>
            <li>
              <button type="button" onClick={() => void signOutAndGoHome(router)} className={`${entry} text-sale-deep`}>
                Đăng xuất
              </button>
            </li>
          </ul>
        </div>
      )}
    </div>
  );
}
