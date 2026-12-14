import Link from "next/link";
import { formatDateTime } from "@/lib/format";
import { STAFF_ADMIN } from "@/lib/labels/admin";
import type { Staff } from "@/lib/models/staff";
import { RoleBadge } from "../AdminFrame";
import { ActiveBadge } from "./StaffBadges";
import { staffAccountHref } from "./staffUrl";

const T = STAFF_ADMIN;

/** Columns on wide screens: account, phone, role, status, last sign-in, view. Below that each row stacks. */
export const STAFF_ROW_GRID = "grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 gap-y-2 xl:grid-cols-[minmax(0,1fr)_8rem_8.5rem_10.5rem_9.5rem_4rem] xl:gap-x-3";

export function StaffRow({ staff, isSelf, listSearch }: { staff: Staff; isSelf: boolean; listSearch?: string }) {
  const href = staffAccountHref(staff.id, listSearch);
  return (
    <li data-staff={staff.id} data-active={staff.active} className={`${STAFF_ROW_GRID} border-l-4 ${staff.active ? "border-l-green-deep bg-shell" : "border-l-slate-deep bg-mist/50"} border-t border-t-line px-3 py-3 first:border-t-0 md:px-4`}>
      <div className="min-w-0">
        <Link href={href} className={`inline-flex min-h-8 max-w-full items-center gap-2 text-sm font-semibold hover:underline ${staff.active ? "text-lagoon-deep" : "text-ink-soft"}`}>
          <span className="truncate">{staff.name}</span>
          {isSelf && <span className="shrink-0 rounded-full bg-lagoon-soft px-2 py-0.5 text-xs font-semibold text-lagoon-deep">{T.you}</span>}
        </Link>
        <p className="truncate text-xs text-ink-soft">{staff.email}</p>
      </div>
      <p className="col-start-2 row-start-1 text-right text-xs tabular-nums text-ink-soft xl:col-start-2 xl:text-left xl:text-sm">
        <span className="sr-only">{T.columns.phone}: </span>
        {staff.phone}
      </p>
      <div className="col-span-2 flex flex-wrap items-center gap-x-3 gap-y-1.5 xl:contents">
        <div className="xl:col-start-3 xl:row-start-1">
          <span className="sr-only">{T.columns.role}: </span>
          <RoleBadge role={staff.role} />
        </div>
        <div className="xl:col-start-4 xl:row-start-1">
          <span className="sr-only">{T.columns.status}: </span>
          <ActiveBadge active={staff.active} />
        </div>
        <p className="text-xs text-ink-soft xl:col-start-5 xl:row-start-1 xl:text-sm" data-cell="last-login">
          <span className="sr-only">{T.columns.lastLogin}: </span>
          {staff.lastLoginAt ? <time dateTime={staff.lastLoginAt}>{formatDateTime(staff.lastLoginAt)}</time> : T.neverSignedIn}
        </p>
      </div>
      <Link
        href={href}
        aria-label={T.viewLabel(staff.name)}
        className="hidden min-h-9 items-center justify-center whitespace-nowrap rounded-tile border border-line px-3 text-sm font-semibold hover:bg-mist xl:col-start-6 xl:row-start-1 xl:inline-flex"
      >
        {T.view}
      </Link>
    </li>
  );
}
