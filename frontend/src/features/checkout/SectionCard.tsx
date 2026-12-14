import type { ReactNode } from "react";

/** One numbered checkout step. The numbers are real: the sections are a sequence the customer works through. */
export function SectionCard({ number, id, title, aside, children }: { number: number; id: string; title: string; aside?: ReactNode; children: ReactNode }) {
  return (
    <section aria-labelledby={id} className="rounded-slot bg-shell ring-1 ring-line">
      <header className="flex items-center gap-3 border-b border-line px-4 py-3 md:px-5">
        <span aria-hidden="true" className="grid size-8 shrink-0 place-items-center rounded-full bg-lagoon font-display text-base font-bold text-shell">
          {number}
        </span>
        <h2 id={id} className="min-w-0 flex-1 font-display text-lg font-semibold">
          {title}
        </h2>
        {aside}
      </header>
      <div className="p-4 md:p-5">{children}</div>
    </section>
  );
}
