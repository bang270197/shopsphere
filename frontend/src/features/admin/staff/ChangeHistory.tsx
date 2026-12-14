import { formatDateTime } from "@/lib/format";
import { STAFF_ADMIN } from "@/lib/labels/admin";
import type { StaffChange, StaffChangeKind } from "@/lib/models/admin";
import { describeChange } from "./changeText";

const T = STAFF_ADMIN.history;
const DOT: Record<StaffChangeKind, string> = { PROFILE: "bg-slate-deep", ROLE: "bg-marigold", PERMISSIONS: "bg-lagoon", STATUS: "bg-sale" };

/** Who changed the account's role, permissions, status or profile, and when; newest first. */
export function ChangeHistory({ changes }: { changes: StaffChange[] }) {
  return (
    <section aria-labelledby="history-title" className="rounded-slot bg-shell p-4 ring-1 ring-line md:p-5">
      <h2 id="history-title" className="font-display text-lg font-bold">
        {T.title}
      </h2>
      {changes.length === 0 ? (
        <p className="mt-2 text-sm text-ink-soft" data-testid="history-empty">
          {T.empty}
        </p>
      ) : (
        <ol aria-label={T.title} className="mt-3 space-y-0">
          {changes.map((change, index) => {
            const { headline, details } = describeChange(change);
            return (
              <li key={change.id} data-change={change.kind} className="relative flex gap-3 pb-4 last:pb-0">
                {index < changes.length - 1 && <span aria-hidden="true" className="absolute left-[0.4375rem] top-4 h-full w-px bg-line" />}
                <span aria-hidden="true" className={`relative mt-1.5 size-3.5 shrink-0 rounded-full ring-4 ring-shell ${DOT[change.kind]}`} />
                <div className="min-w-0 text-sm">
                  <p className="font-semibold">{headline}</p>
                  {details.map((line) => (
                    <p key={line} className="mt-0.5 text-ink-soft">
                      {line}
                    </p>
                  ))}
                  <p className="mt-0.5 text-xs text-ink-soft">
                    <time dateTime={change.at}>{formatDateTime(change.at)}</time>, {T.by(change.byName)}
                  </p>
                </div>
              </li>
            );
          })}
        </ol>
      )}
    </section>
  );
}
