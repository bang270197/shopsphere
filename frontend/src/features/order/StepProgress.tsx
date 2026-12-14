import { useId } from "react";
import { formatDateTime } from "@/lib/format";
import { DELIVERY_PROGRESS_HEADING, TRACKING } from "@/lib/labels/vi";
import { OrderStateIcon } from "./OrderStateIcon";
import type { StateIconName } from "./orderStateViewModel";
import type { TrackingStep, TrackingTerminal } from "./trackingViewModel";

type MarkerState = "done" | "current" | "upcoming";

/** The step's status icon: a check when done, a marked ring in progress, an empty dashed circle when not reached. Decorative: the text beside it says the same. */
export function StepMarker({ state }: { state: MarkerState }) {
  if (state === "done") {
    return (
      <span className="grid size-8 shrink-0 place-items-center rounded-full bg-lagoon text-shell">
        <svg viewBox="0 0 24 24" className="size-4" fill="none" stroke="currentColor" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <path d="m5 12.5 4.5 4.5L19 7.5" />
        </svg>
      </span>
    );
  }
  if (state === "current") {
    return (
      <span aria-hidden="true" className="grid size-8 shrink-0 place-items-center rounded-full bg-shell ring-4 ring-marigold">
        <span className="size-3 rounded-full bg-lagoon" />
      </span>
    );
  }
  return <span aria-hidden="true" className="size-8 shrink-0 rounded-full border-2 border-dashed border-line bg-shell" />;
}

const STAGE_ICON: Record<TrackingStep["stage"], StateIconName> = { 1: "check", 2: "package", 3: "truck", 4: "check-double" };

function Time({ at }: { at?: string }) {
  if (!at) {
    return (
      <p className="text-xs text-ink-soft">
        <span aria-hidden="true">—</span>
        <span className="sr-only">{TRACKING.noTime}</span>
      </p>
    );
  }
  return (
    <p className="text-xs font-medium text-ink">
      <time dateTime={at}>{formatDateTime(at)}</time>
    </p>
  );
}

function Rail({ lit }: { lit: boolean }) {
  return <span aria-hidden="true" className={`mt-1 w-0.5 flex-1 md:ml-2 md:mt-0 md:h-0.5 md:w-auto ${lit ? "bg-lagoon" : "bg-line"}`} />;
}

/**
 * The tracking step progress (ticket 0015): an ordered list, a row on desktop and a column on phones. Each step has a
 * name, a status icon, the time it was reached (or "—"), a short description and its state written out
 * ("Đã hoàn thành" / "Đang diễn ra" / "Chưa diễn ra"), so state is never colour alone; the current one is
 * `aria-current="step"`. A cancelled order ends in one terminal node and draws no upcoming steps.
 */
export function StepProgress({ steps, terminal }: { steps: TrackingStep[]; terminal?: TrackingTerminal }) {
  const headingId = useId();
  const count = steps.length + (terminal ? 1 : 0);
  return (
    <section aria-labelledby={headingId} className="rounded-slot bg-shell p-4 ring-1 ring-line md:p-5">
      <h2 id={headingId} className="font-display text-base font-semibold">
        {DELIVERY_PROGRESS_HEADING}
      </h2>
      <ol data-testid="step-progress" className="mt-4 grid gap-0 md:grid-cols-[repeat(var(--steps),minmax(0,1fr))] md:gap-3" style={{ "--steps": count } as React.CSSProperties}>
        {steps.map((step, index) => {
          const last = index === steps.length - 1 && !terminal;
          return (
            <li key={step.stage} aria-current={step.state === "current" ? "step" : undefined} data-step-state={step.state} data-stage={step.stage} className="flex gap-3 md:flex-col">
              <div className="flex flex-col items-center md:flex-row">
                <StepMarker state={step.state} />
                {!last && <Rail lit={step.state === "done"} />}
              </div>
              <div className={`min-w-0 flex-1 rounded-tile p-3 ${last ? "" : "mb-3 md:mb-0"} ${step.state === "current" ? "bg-lagoon-soft ring-1 ring-lagoon/30" : step.state === "upcoming" ? "bg-mist/60" : "bg-mist"}`}>
                <p className="flex items-start gap-2 text-sm font-semibold leading-5">
                  <OrderStateIcon name={STAGE_ICON[step.stage]} className={`mt-0.5 size-4 shrink-0 ${step.state === "upcoming" ? "text-ink-soft/60" : "text-lagoon"}`} />
                  {step.label}
                </p>
                <p className={`mt-1 text-xs ${step.state === "upcoming" ? "text-ink-soft" : "font-semibold text-lagoon-deep"}`}>{step.stateLabel}</p>
                <div className="mt-0.5">
                  <Time at={step.at} />
                </div>
                <p className="mt-2 text-xs leading-5 text-ink-soft">{step.description}</p>
              </div>
            </li>
          );
        })}
        {terminal && (
          <li data-step-state="terminal" data-terminal={terminal.kind} className="flex gap-3 md:flex-col">
            <div className="flex flex-col items-center md:flex-row">
              <span aria-hidden="true" className="grid size-8 shrink-0 place-items-center rounded-full bg-sale-deep text-shell">
                <OrderStateIcon name={terminal.kind === "cancelled" ? "x-circle" : "clock-off"} className="size-4" />
              </span>
            </div>
            <div className="min-w-0 flex-1 rounded-tile bg-sale-soft p-3 ring-1 ring-sale/25">
              <p className="text-sm font-semibold leading-5 text-sale-deep">{terminal.label}</p>
              <p className="mt-1 text-xs font-semibold text-sale-deep">{TRACKING.terminalState}</p>
              <div className="mt-0.5">
                <Time at={terminal.at} />
              </div>
              {terminal.who && <p className="mt-2 text-xs leading-5 text-ink">{terminal.who}.</p>}
              {terminal.reason && <p className="mt-1 text-xs leading-5 text-ink-soft">Lý do: {terminal.reason}</p>}
            </div>
          </li>
        )}
      </ol>
    </section>
  );
}
