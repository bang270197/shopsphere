import { useId } from "react";
import { formatDateTime } from "@/lib/format";
import { DELIVERY_PROGRESS_HEADING, DELIVERY_STEP_STATE_LABEL } from "@/lib/labels/vi";
import type { DeliveryStep } from "./orderStateViewModel";
import { StepMarker } from "./StepProgress";

/**
 * Delivery progress as an ordered list: a row on desktop, a column on phones. Drawn only for orders that
 * really entered processing (the view model decides); state is also written out, never colour alone.
 */
export function DeliveryProgress({ steps }: { steps: DeliveryStep[] }) {
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className="rounded-slot bg-shell p-4 ring-1 ring-line md:p-5">
      <h2 id={headingId} className="font-display text-base font-semibold">
        {DELIVERY_PROGRESS_HEADING}
      </h2>
      <ol className="mt-4 grid gap-0 md:grid-cols-[repeat(var(--steps),minmax(0,1fr))] md:gap-3" style={{ "--steps": steps.length } as React.CSSProperties}>
        {steps.map((step, index) => (
          <li key={step.stage} aria-current={step.state === "current" ? "step" : undefined} data-step-state={step.state} className="relative flex gap-3 md:flex-col">
            <div className="flex flex-col items-center md:flex-row">
              <StepMarker state={step.state} />
              {index < steps.length - 1 && (
                <span aria-hidden="true" className={`mt-1 w-0.5 flex-1 md:ml-2 md:mt-0 md:h-0.5 md:w-auto ${step.state === "done" ? "bg-lagoon" : "bg-line"}`} />
              )}
            </div>
            <div className="min-w-0 pb-5 md:mt-2 md:pb-0 [li:last-child>&]:pb-0">
              <p className="text-sm font-semibold leading-5">{step.label}</p>
              <p className={`text-xs ${step.state === "upcoming" ? "text-ink-soft" : "font-medium text-lagoon-deep"}`}>{DELIVERY_STEP_STATE_LABEL[step.state]}</p>
              {step.at && <p className="text-xs text-ink-soft">{formatDateTime(step.at)}</p>}
            </div>
          </li>
        ))}
      </ol>
    </section>
  );
}
