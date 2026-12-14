"use client";

import { useId, useState } from "react";
import { SHIPPING_INFO_HEADING, TRACKING } from "@/lib/labels/vi";
import type { ShippingRow } from "./trackingViewModel";

function CopyButton({ value, label }: { value: string; label: string }) {
  const [result, setResult] = useState<"idle" | "copied" | "failed">("idle");
  async function copy() {
    try {
      await navigator.clipboard.writeText(value);
      setResult("copied");
    } catch {
      setResult("failed");
    }
  }
  return (
    <span className="inline-flex items-center gap-2">
      <button type="button" onClick={() => void copy()} aria-label={`${TRACKING.copy} ${label.toLowerCase()}`} className="min-h-8 rounded-tile border border-line bg-shell px-3 text-xs font-semibold text-lagoon hover:bg-lagoon-soft">
        {TRACKING.copy}
      </button>
      <span role="status" aria-live="polite" className="text-xs text-ink-soft">
        {result === "copied" ? TRACKING.copied : result === "failed" ? TRACKING.copyFailed : ""}
      </span>
    </span>
  );
}

/**
 * The shipping information card: only the fields staff entered (carrier, tracking code, estimated date). Nothing is
 * generated, and no link to a carrier website is invented. With nothing entered it says so.
 */
export function TrackingShippingCard({ rows }: { rows: ShippingRow[] }) {
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className="rounded-slot bg-shell p-4 ring-1 ring-line md:p-5">
      <h2 id={headingId} className="font-display text-base font-semibold">
        {SHIPPING_INFO_HEADING}
      </h2>
      {rows.length === 0 ? (
        <p data-testid="shipping-empty" className="mt-2 rounded-tile border-2 border-dashed border-line bg-mist px-3 py-2.5 text-sm leading-6 text-ink-soft">
          {TRACKING.shippingEmpty}
        </p>
      ) : (
        <dl className="mt-3 grid gap-x-8 gap-y-3 text-sm sm:grid-cols-[auto_1fr]">
          {rows.map((row) => (
            <div key={row.label} className="contents">
              <dt className="text-ink-soft">{row.label}</dt>
              <dd className="flex flex-wrap items-center gap-x-3 gap-y-1 font-medium">
                <span data-testid={row.copyable ? "tracking-code" : undefined} className={row.copyable ? "break-all font-mono tracking-wide" : undefined}>
                  {row.value}
                </span>
                {row.copyable && <CopyButton value={row.value} label={row.label} />}
              </dd>
            </div>
          ))}
        </dl>
      )}
    </section>
  );
}
