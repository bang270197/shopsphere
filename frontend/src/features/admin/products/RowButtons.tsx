"use client";

import { ChevronIcon, CloseIcon } from "@/components/Icons";

const arrow = "grid size-9 place-items-center rounded-full text-ink-soft hover:bg-mist hover:text-ink disabled:opacity-30 disabled:hover:bg-transparent";

/** Move up, move down and remove for one row of an ordered list (specs, images). */
export function RowButtons({ index, total, labels, onMove, onRemove }: { index: number; total: number; labels: { up: string; down: string; remove: string }; onMove: (to: number) => void; onRemove: () => void }) {
  return (
    <div className="flex items-center">
      <button type="button" aria-label={labels.up} disabled={index === 0} onClick={() => onMove(index - 1)} className={arrow}>
        <ChevronIcon className="size-4 rotate-180" />
      </button>
      <button type="button" aria-label={labels.down} disabled={index === total - 1} onClick={() => onMove(index + 1)} className={arrow}>
        <ChevronIcon className="size-4" />
      </button>
      <button type="button" aria-label={labels.remove} onClick={onRemove} className={`${arrow} hover:text-sale`}>
        <CloseIcon className="size-4" />
      </button>
    </div>
  );
}

export function moveItem<T>(list: readonly T[], from: number, to: number): T[] {
  if (to < 0 || to >= list.length) return [...list];
  const next = [...list];
  const [item] = next.splice(from, 1);
  next.splice(to, 0, item);
  return next;
}
