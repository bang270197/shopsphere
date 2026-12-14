"use client";

import { useSearchParams } from "next/navigation";
import { useMemo } from "react";
import { STAFF_ADMIN } from "@/lib/labels/admin";
import { can } from "@/lib/permissions";
import { ListSkeleton, LoadFailure } from "../shared/LoadStates";
import { useStaff } from "../useStaff";
import { StaffFilters } from "./StaffFilters";
import { STAFF_ROW_GRID, StaffRow } from "./StaffRow";
import { parseStaffSearch, toStaffQuery } from "./staffUrl";
import { useStaffList } from "./useStaffAdmin";

const T = STAFF_ADMIN;

function ListHeader() {
  const cell = "text-xs font-semibold text-ink-soft";
  return (
    <div aria-hidden="true" className={`${STAFF_ROW_GRID} hidden border-b border-line bg-mist/60 px-4 py-2 pl-5 xl:grid`}>
      <span className={cell}>{T.columns.account}</span>
      <span className={cell}>{T.columns.phone}</span>
      <span className={cell}>{T.columns.role}</span>
      <span className={cell}>{T.columns.status}</span>
      <span className={cell}>{T.columns.lastLogin}</span>
      <span className={`${cell} text-right`}>{T.columns.actions}</span>
    </div>
  );
}

/** /admin/nhan-vien: every staff account, searchable and filterable by role and status, state in the URL (needs `staff.view`; changing needs `staff.manage`). */
export function StaffListPage() {
  const { access } = useStaff();
  const params = useSearchParams();
  const state = useMemo(() => parseStaffSearch(params), [params]);
  const query = useMemo(() => toStaffQuery(state), [state]);
  const load = useStaffList(query);
  const result = load.status === "ready" ? load.data : null;
  const listSearch = params.toString() || undefined;

  return (
    <div className="space-y-4">
      <header>
        <h1 className="font-display text-2xl font-bold tracking-tight">{T.title}</h1>
        <p className="mt-1 max-w-[70ch] text-sm text-ink-soft">{T.intro}</p>
      </header>

      {!can(access.staff, "staff.manage") && (
        <p className="rounded-tile bg-slate-soft px-4 py-2.5 text-sm font-medium text-slate-deep" data-testid="read-only-note">
          {T.readOnly}
        </p>
      )}

      <StaffFilters state={state} />

      {load.status === "loading" && <ListSkeleton label={T.loading} rows={4} rowClass="h-16" />}
      {(load.status === "error" || load.status === "forbidden" || load.status === "missing") && <LoadFailure message={T.loadError} retryLabel={T.retry} onRetry={load.reload} />}

      {result && result.total === 0 && (
        <div className="flex flex-col items-center rounded-slot border-2 border-dashed border-line bg-shell px-6 py-12 text-center">
          <span aria-hidden="true" className="mb-4 size-10 rounded-full border-4 border-marigold" />
          <p className="font-display text-lg font-semibold">{result.overall > 0 ? T.noMatch.title : T.empty.title}</p>
          <p className="mt-1.5 max-w-[48ch] text-sm text-ink-soft">{result.overall > 0 ? T.noMatch.message : T.empty.message}</p>
        </div>
      )}

      {result && result.total > 0 && (
        <>
          <p role="status" className="text-sm text-ink-soft">
            {T.count(result.total, result.overall)}
          </p>
          <div className="overflow-hidden rounded-slot ring-1 ring-line">
            <ListHeader />
            <ul aria-label={T.title}>
              {result.items.map((staff) => (
                <StaffRow key={staff.id} staff={staff} isSelf={staff.id === access.staff?.id} listSearch={listSearch} />
              ))}
            </ul>
          </div>
        </>
      )}
    </div>
  );
}
