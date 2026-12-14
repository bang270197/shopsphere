"use client";

import { useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { CloseIcon } from "@/components/Icons";

interface FilterDrawerProps {
  /** Number of active filters, shown on the trigger. */
  activeCount: number;
  /** Total matches, shown on the confirm button. */
  total: number;
  children: React.ReactNode;
}

/** Bottom sheet holding the filter panel below the `lg` breakpoint. */
export function FilterDrawer({ activeCount, total, children }: FilterDrawerProps) {
  // The sheet is open only for the URL it was opened on, so choosing a filter (a navigation) closes it.
  const search = useSearchParams().toString();
  const [openFor, setOpenFor] = useState<string | null>(null);
  const open = openFor === search;
  const closeButton = useRef<HTMLButtonElement>(null);
  const close = () => setOpenFor(null);

  useEffect(() => {
    if (!open) return;
    closeButton.current?.focus();
    document.body.style.overflow = "hidden";
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpenFor(null);
    };
    document.addEventListener("keydown", onKey);
    return () => {
      document.body.style.overflow = "";
      document.removeEventListener("keydown", onKey);
    };
  }, [open]);

  return (
    <div className="lg:hidden">
      <button
        type="button"
        aria-haspopup="dialog"
        aria-expanded={open}
        onClick={() => setOpenFor(search)}
        className="flex min-h-11 shrink-0 items-center gap-2 whitespace-nowrap rounded-tile border-2 border-lagoon bg-shell px-4 text-sm font-semibold text-lagoon hover:bg-lagoon-soft"
      >
        <svg viewBox="0 0 24 24" aria-hidden="true" className="size-4 fill-none stroke-current" strokeWidth={2.2} strokeLinecap="round">
          <path d="M4 6h16M7 12h10M10 18h4" />
        </svg>
        Bộ lọc
        {activeCount > 0 && (
          <span className="grid min-w-5 place-items-center rounded-full bg-lagoon px-1.5 text-xs leading-5 text-shell">{activeCount}</span>
        )}
      </button>

      {open && (
        <div className="fixed inset-0 z-50">
          <div className="absolute inset-0 bg-ink/50" onClick={close} aria-hidden="true" />
          <div
            role="dialog"
            aria-modal="true"
            aria-label="Bộ lọc sản phẩm"
            className="absolute inset-x-0 bottom-0 flex max-h-[88dvh] flex-col rounded-t-slot bg-shell shadow-xl"
          >
            <div className="flex items-center justify-between border-b border-line px-4 py-2">
              <span className="font-display text-lg font-bold">Bộ lọc</span>
              <button ref={closeButton} type="button" aria-label="Đóng bộ lọc" onClick={close} className="grid size-11 place-items-center rounded-full hover:bg-mist">
                <CloseIcon />
              </button>
            </div>
            <div className="flex-1 overflow-y-auto px-4">{children}</div>
            <div className="border-t border-line p-3">
              <button type="button" onClick={close} className="w-full rounded-tile bg-lagoon py-3 text-sm font-semibold text-shell hover:bg-lagoon-deep">
                Xem {total} sản phẩm
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
