"use client";

import { useEffect, useRef, type ReactNode } from "react";
import { ChevronIcon } from "@/components/Icons";

interface ProductGalleryProps {
  /** One rendered image per entry (server-rendered so the client bundle stays small). */
  slides: ReactNode[];
  active: number;
  onActiveChange: (index: number) => void;
}

/**
 * Main image plus thumbnails. The main image is a scroll-snap strip: swipe on touch, arrows on
 * desktop, thumbnails everywhere. `active` is owned by the parent so a chosen variant can pick its image.
 */
export function ProductGallery({ slides, active, onActiveChange }: ProductGalleryProps) {
  const track = useRef<HTMLDivElement>(null);
  /** Index a programmatic scroll is heading to; scroll events are ignored until it arrives. */
  const heading = useRef<number | null>(null);
  const last = slides.length - 1;

  useEffect(() => {
    const el = track.current;
    if (!el || typeof el.scrollTo !== "function" || el.clientWidth === 0) return;
    if (Math.round(el.scrollLeft / el.clientWidth) === active) return;
    heading.current = active;
    const reduce = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
    el.scrollTo({ left: active * el.clientWidth, behavior: reduce ? "auto" : "smooth" });
    const timer = window.setTimeout(() => (heading.current = null), 700);
    return () => window.clearTimeout(timer);
  }, [active]);

  function onScroll() {
    const el = track.current;
    if (!el || el.clientWidth === 0) return;
    const index = Math.round(el.scrollLeft / el.clientWidth);
    if (heading.current !== null) {
      if (index === heading.current) heading.current = null;
      return;
    }
    if (index !== active) onActiveChange(Math.max(0, Math.min(last, index)));
  }

  const arrow = "absolute top-1/2 z-10 hidden size-10 -translate-y-1/2 place-items-center rounded-full border border-line bg-shell/95 text-ink shadow-md hover:bg-shell disabled:opacity-0 md:grid";

  return (
    <div>
      <div className="relative overflow-hidden rounded-slot border border-line bg-shell">
        <div
          ref={track}
          onScroll={onScroll}
          role="group"
          aria-roledescription="carousel"
          aria-label="Ảnh sản phẩm"
          className="no-scrollbar flex snap-x snap-mandatory overflow-x-auto"
        >
          {slides.map((slide, i) => (
            <div key={i} role="group" aria-roledescription="slide" aria-label={`Ảnh ${i + 1} trên ${slides.length}`} className="w-full shrink-0 snap-center">
              {slide}
            </div>
          ))}
        </div>
        <button type="button" aria-label="Ảnh trước" disabled={active === 0} onClick={() => onActiveChange(active - 1)} className={`${arrow} left-3`}>
          <ChevronIcon className="size-5 rotate-90" />
        </button>
        <button type="button" aria-label="Ảnh sau" disabled={active === last} onClick={() => onActiveChange(active + 1)} className={`${arrow} right-3`}>
          <ChevronIcon className="size-5 -rotate-90" />
        </button>
        <span className="pointer-events-none absolute bottom-3 right-3 rounded-full bg-ink/75 px-2.5 py-1 text-xs font-medium text-shell">
          {active + 1}/{slides.length}
        </span>
      </div>
      <ul className="mt-3 flex gap-2.5">
        {slides.map((slide, i) => (
          <li key={i} className="w-16 md:w-20">
            <button
              type="button"
              onClick={() => onActiveChange(i)}
              aria-label={`Xem ảnh ${i + 1}`}
              aria-current={i === active ? "true" : undefined}
              className={`block w-full overflow-hidden rounded-tile border-2 ${i === active ? "border-lagoon" : "border-line opacity-80 hover:opacity-100"}`}
            >
              {slide}
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}
