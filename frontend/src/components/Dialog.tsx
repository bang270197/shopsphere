"use client";

import { useEffect, useId, useRef, type ReactNode } from "react";
import { CloseIcon } from "./Icons";

const FOCUSABLE = 'a[href], button:not(:disabled), input:not(:disabled), select:not(:disabled), textarea:not(:disabled), [tabindex]:not([tabindex="-1"])';

interface DialogProps {
  open: boolean;
  onClose: () => void;
  title: string;
  children: ReactNode;
  /** Focus lands here on open; defaults to the first focusable element. */
  initialFocus?: React.RefObject<HTMLElement | null>;
  /** `drawer` is a full-height panel on the right edge (inventory history, 0020); the default is the centered dialog. */
  placement?: "center" | "drawer";
}

/**
 * Modal dialog: a bottom sheet on phones, centered on larger screens. Traps focus, closes on Escape
 * or a click on the backdrop, locks page scroll and returns focus to whatever opened it.
 */
export function Dialog({ open, onClose, title, children, initialFocus, placement = "center" }: DialogProps) {
  const titleId = useId();
  const panel = useRef<HTMLDivElement>(null);
  const onCloseRef = useRef(onClose);

  useEffect(() => {
    onCloseRef.current = onClose;
  }, [onClose]);

  useEffect(() => {
    if (!open) return;
    const opener = document.activeElement as HTMLElement | null;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    const first = initialFocus?.current ?? panel.current?.querySelector<HTMLElement>(FOCUSABLE);
    first?.focus();

    function onKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        event.stopPropagation();
        onCloseRef.current();
        return;
      }
      if (event.key !== "Tab" || !panel.current) return;
      const items = [...panel.current.querySelectorAll<HTMLElement>(FOCUSABLE)];
      if (items.length === 0) return;
      const firstItem = items[0];
      const lastItem = items[items.length - 1];
      if (event.shiftKey && document.activeElement === firstItem) {
        event.preventDefault();
        lastItem.focus();
      } else if (!event.shiftKey && document.activeElement === lastItem) {
        event.preventDefault();
        firstItem.focus();
      }
    }
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("keydown", onKeyDown);
      document.body.style.overflow = previousOverflow;
      opener?.focus?.();
    };
  }, [open, initialFocus]);

  if (!open) return null;
  const drawer = placement === "drawer";
  return (
    <div className={`fixed inset-0 z-[60] bg-ink/50 ${drawer ? "flex justify-end" : "grid place-items-end md:place-items-center md:p-6"}`} onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div ref={panel} role="dialog" aria-modal="true" aria-labelledby={titleId} className={`flex w-full flex-col overflow-hidden bg-shell shadow-2xl ${drawer ? "h-dvh max-w-lg md:rounded-l-slot" : "max-h-[92dvh] rounded-t-slot md:max-w-xl md:rounded-slot"}`}>
        <div className="flex items-center justify-between gap-3 border-b border-line px-5 py-3.5">
          <h2 id={titleId} className="font-display text-lg font-bold">
            {title}
          </h2>
          <button type="button" onClick={onClose} aria-label="Đóng" className="-mr-2 grid size-10 place-items-center rounded-full text-ink-soft hover:bg-mist">
            <CloseIcon className="size-5" />
          </button>
        </div>
        <div className="overflow-y-auto px-5 py-4">{children}</div>
      </div>
    </div>
  );
}
