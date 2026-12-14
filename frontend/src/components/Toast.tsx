"use client";

import Link from "next/link";
import { useEffect } from "react";
import { CloseIcon } from "./Icons";

export interface ToastData {
  /** Changes on every new toast so the dismiss timer restarts. */
  id: number;
  title: string;
  detail?: string;
  /** A link, or a button that runs `onClick` (e.g. undo). */
  action?: { label: string; href: string } | { label: string; onClick: () => void };
}

/** Auto-dismissing confirmation, announced politely to screen readers. Bottom-right on desktop; above the sticky bar on mobile. */
export function Toast({ toast, onClose, duration = 6000 }: { toast: ToastData | null; onClose: () => void; duration?: number }) {
  const id = toast?.id;
  useEffect(() => {
    if (id === undefined) return;
    const timer = window.setTimeout(onClose, duration);
    return () => window.clearTimeout(timer);
  }, [id, duration, onClose]);

  return (
    <div className="pointer-events-none fixed inset-x-3 bottom-24 z-50 flex justify-center md:inset-x-auto md:bottom-6 md:right-6" role="status" aria-live="polite">
      {toast && (
        <div className="pointer-events-auto flex w-full max-w-sm items-start gap-3 rounded-tile border border-line border-l-4 border-l-lagoon bg-shell p-3.5 shadow-lg">
          <span aria-hidden="true" className="mt-0.5 grid size-6 shrink-0 place-items-center rounded-full bg-lagoon text-shell">
            <svg viewBox="0 0 20 20" className="size-4" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
              <path d="m4.5 10.5 3.5 3.5 7.5-8" />
            </svg>
          </span>
          <div className="min-w-0 flex-1">
            <p className="text-sm font-semibold">{toast.title}</p>
            {toast.detail && <p className="mt-0.5 line-clamp-2 text-xs text-ink-soft">{toast.detail}</p>}
            {toast.action && "href" in toast.action && (
              <Link href={toast.action.href} className="mt-2 inline-block text-sm font-semibold text-lagoon hover:underline">
                {toast.action.label}
              </Link>
            )}
            {toast.action && "onClick" in toast.action && (
              <button type="button" onClick={toast.action.onClick} className="mt-2 inline-block text-sm font-semibold text-lagoon hover:underline">
                {toast.action.label}
              </button>
            )}
          </div>
          <button type="button" onClick={onClose} aria-label="Đóng thông báo" className="-m-1 grid size-8 shrink-0 place-items-center rounded-full text-ink-soft hover:bg-mist">
            <CloseIcon className="size-4" />
          </button>
        </div>
      )}
    </div>
  );
}
