"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { CategoryIcon } from "@/features/catalog/CategoryIcon";
import { useCatalogData } from "@/features/catalog/useCatalog";
import { listCategoriesSync } from "@/lib/api/catalog";
import { TONE_CLASSES } from "@/lib/tones";
import { ChevronIcon, MenuIcon } from "./Icons";

/** Grace period before a pointer-leave closes the menu: lets the pointer cross the gap between the button and the panel. */
export const HOVER_CLOSE_DELAY_MS = 200;

/**
 * Desktop category dropdown: opens on click, hover or keyboard; closes on Escape, focus leaving, or shortly after the pointer leaves. It lists the categories
 * staff leave visible (0018): the seed in the server HTML, the saved catalog right after hydration.
 */
export function MegaMenu() {
  const categories = useCatalogData(listCategoriesSync);
  const [open, setOpen] = useState(false);
  const wrapper = useRef<HTMLDivElement>(null);
  const closeTimer = useRef<ReturnType<typeof setTimeout>>(undefined);

  const cancelClose = () => clearTimeout(closeTimer.current);
  const openNow = () => {
    cancelClose();
    setOpen(true);
  };
  const closeNow = () => {
    cancelClose();
    setOpen(false);
  };
  const closeSoon = () => {
    cancelClose();
    closeTimer.current = setTimeout(() => setOpen(false), HOVER_CLOSE_DELAY_MS);
  };

  useEffect(() => cancelClose, []);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        clearTimeout(closeTimer.current);
        setOpen(false);
      }
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open]);

  return (
    <div
      ref={wrapper}
      onMouseEnter={openNow}
      onMouseLeave={closeSoon}
      onBlur={(e) => {
        if (!wrapper.current?.contains(e.relatedTarget as Node | null)) closeNow();
      }}
    >
      <button
        type="button"
        aria-expanded={open}
        aria-controls="mega-menu-panel"
        onClick={() => {
          cancelClose();
          setOpen((v) => !v);
        }}
        className="inline-flex items-center gap-2 rounded-tile bg-lagoon px-4 py-2 text-sm font-semibold text-shell hover:bg-lagoon-deep"
      >
        <MenuIcon className="size-5" />
        Danh mục
        <ChevronIcon className={`size-4 transition-transform ${open ? "rotate-180" : ""}`} />
      </button>

      <div
        id="mega-menu-panel"
        hidden={!open}
        className="absolute inset-x-0 top-full z-40 border-y border-line bg-shell shadow-lg"
      >
        <ul className="mx-auto grid max-w-7xl grid-cols-4 gap-x-8 gap-y-6 px-8 py-6">
          {categories.map((category) => {
            const tone = TONE_CLASSES[category.tone];
            return (
              <li key={category.slug}>
                <Link
                  href={`/danh-muc/${category.slug}`}
                  onClick={closeNow}
                  className="flex items-center gap-2.5 font-display font-semibold hover:text-lagoon"
                >
                  <span className={`grid size-9 shrink-0 place-items-center rounded-full ${tone.bg} ${tone.fg}`}>
                    <CategoryIcon icon={category.icon} className="size-5" />
                  </span>
                  {category.name}
                </Link>
                <ul className="mt-2 space-y-1 pl-[2.875rem]">
                  {category.children.map((child) => (
                    <li key={child.slug}>
                      <Link
                        href={`/danh-muc/${category.slug}?nhom=${child.slug}`}
                        onClick={closeNow}
                        className="text-sm text-ink-soft hover:text-lagoon hover:underline"
                      >
                        {child.name}
                      </Link>
                    </li>
                  ))}
                </ul>
              </li>
            );
          })}
        </ul>
      </div>
    </div>
  );
}
