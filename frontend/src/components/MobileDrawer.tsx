"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { CategoryIcon } from "@/features/catalog/CategoryIcon";
import { useCatalogData } from "@/features/catalog/useCatalog";
import { listCategoriesSync } from "@/lib/api/catalog";
import { TONE_CLASSES } from "@/lib/tones";
import { useSession } from "@/features/identity/useSession";
import { ChevronIcon, CloseIcon, MenuIcon } from "./Icons";

/** Mobile navigation: a left drawer with the category tree and the main shortcuts. */
export function MobileDrawer() {
  const categories = useCatalogData(listCategoriesSync);
  const [open, setOpen] = useState(false);
  const { user } = useSession();
  const closeButton = useRef<HTMLButtonElement>(null);
  const close = () => setOpen(false);

  useEffect(() => {
    if (!open) return;
    closeButton.current?.focus();
    document.body.style.overflow = "hidden";
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    document.addEventListener("keydown", onKey);
    return () => {
      document.body.style.overflow = "";
      document.removeEventListener("keydown", onKey);
    };
  }, [open]);

  return (
    <div className="md:hidden">
      <button
        type="button"
        aria-label="Mở menu danh mục"
        aria-expanded={open}
        onClick={() => setOpen(true)}
        className="grid size-11 place-items-center rounded-full hover:bg-mist"
      >
        <MenuIcon />
      </button>

      {open && (
        <div className="fixed inset-0 z-50">
          <div className="absolute inset-0 bg-ink/50" onClick={close} aria-hidden="true" />
          <div
            role="dialog"
            aria-modal="true"
            aria-label="Menu danh mục"
            className="absolute inset-y-0 left-0 flex w-[min(20rem,88vw)] flex-col bg-shell shadow-xl"
          >
            <div className="flex items-center justify-between border-b border-line px-4 py-3">
              <span className="font-display text-lg font-bold">Danh mục</span>
              <button
                ref={closeButton}
                type="button"
                aria-label="Đóng menu"
                onClick={close}
                className="grid size-11 place-items-center rounded-full hover:bg-mist"
              >
                <CloseIcon />
              </button>
            </div>
            <nav aria-label="Danh mục" className="flex-1 overflow-y-auto">
              <ul className="divide-y divide-line">
                {categories.map((category) => {
                  const tone = TONE_CLASSES[category.tone];
                  return (
                    <li key={category.slug}>
                      <details className="group">
                        <summary className="flex min-h-12 cursor-pointer list-none items-center gap-3 px-4 py-2 font-medium [&::-webkit-details-marker]:hidden">
                          <span className={`grid size-9 shrink-0 place-items-center rounded-full ${tone.bg} ${tone.fg}`}>
                            <CategoryIcon icon={category.icon} className="size-5" />
                          </span>
                          <span className="flex-1">{category.name}</span>
                          <ChevronIcon className="size-4 text-ink-soft transition-transform group-open:rotate-180" />
                        </summary>
                        <ul className="bg-mist px-4 py-2 pl-[4.25rem]">
                          <li>
                            <Link
                              href={`/danh-muc/${category.slug}`}
                              onClick={close}
                              className="flex min-h-10 items-center text-sm font-semibold text-lagoon"
                            >
                              Xem tất cả
                            </Link>
                          </li>
                          {category.children.map((child) => (
                            <li key={child.slug}>
                              <Link
                                href={`/danh-muc/${category.slug}?nhom=${child.slug}`}
                                onClick={close}
                                className="flex min-h-10 items-center text-sm text-ink-soft"
                              >
                                {child.name}
                              </Link>
                            </li>
                          ))}
                        </ul>
                      </details>
                    </li>
                  );
                })}
              </ul>
            </nav>
            <div className="grid grid-cols-2 gap-px border-t border-line bg-line text-sm font-medium">
              {[
                { href: "/flash-sale", label: "Flash sale" },
                { href: "/khuyen-mai", label: "Khuyến mãi" },
                { href: "/hang-moi", label: "Hàng mới" },
                { href: "/ho-tro/trung-tam-tro-giup", label: "Hỗ trợ" },
                { href: "/don-hang", label: "Đơn hàng của tôi" },
                user ? { href: "/tai-khoan", label: "Tài khoản của tôi" } : { href: "/dang-nhap", label: "Đăng nhập / Đăng ký" },
              ].map((item) => (
                <Link key={item.href} href={item.href} onClick={close} className="grid min-h-12 place-items-center bg-shell">
                  {item.label}
                </Link>
              ))}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
