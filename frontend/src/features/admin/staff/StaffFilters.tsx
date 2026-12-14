"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { STAFF_ADMIN, STAFF_ROLE_LABEL } from "@/lib/labels/admin";
import type { StaffRole } from "@/lib/models/staff";
import { STAFF_PATH, buildStaffHref, hasActiveStaffFilters, type StaffListState } from "./staffUrl";

const F = STAFF_ADMIN.filters;
const select = "mt-1 block min-h-10 w-full rounded-tile border-2 border-line bg-shell px-2.5 text-sm focus:border-lagoon";

/** Search plus role and status. Every change writes the URL (the search after a short pause). */
export function StaffFilters({ state }: { state: StaffListState }) {
  const router = useRouter();
  const [text, setText] = useState(state.q);
  const latest = useRef(state);
  useEffect(() => {
    latest.current = state;
  });
  const [lastQ, setLastQ] = useState(state.q);
  if (state.q !== lastQ) {
    setLastQ(state.q);
    if (state.q !== text.trim()) setText(state.q);
  }
  useEffect(() => {
    if (text.trim() === latest.current.q) return;
    const timer = setTimeout(() => router.replace(buildStaffHref(latest.current, { q: text.trim() }), { scroll: false }), 300);
    return () => clearTimeout(timer);
  }, [text, router]);

  const go = (patch: Partial<StaffListState>) => router.replace(buildStaffHref(state, patch), { scroll: false });
  return (
    <form role="search" aria-label={F.group} onSubmit={(e) => e.preventDefault()} className="rounded-slot bg-shell p-3 ring-1 ring-line md:p-4">
      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-[minmax(0,2fr)_minmax(0,1fr)_minmax(0,1fr)]">
        <div className="sm:col-span-2 xl:col-span-1">
          <label htmlFor="staff-search" className="text-sm font-semibold">
            {STAFF_ADMIN.search}
          </label>
          <input
            id="staff-search"
            type="search"
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder={STAFF_ADMIN.searchPlaceholder}
            autoComplete="off"
            className="mt-1 block min-h-10 w-full rounded-tile border-2 border-line bg-shell px-3 text-sm placeholder:text-ink-soft/70 focus:border-lagoon"
          />
        </div>
        <div>
          <label htmlFor="staff-role-filter" className="text-sm font-semibold">
            {F.role}
          </label>
          <select id="staff-role-filter" value={state.role ?? ""} onChange={(e) => go({ role: (e.target.value || undefined) as StaffRole | undefined })} className={select}>
            <option value="">{F.any}</option>
            <option value="ADMIN">{STAFF_ROLE_LABEL.ADMIN}</option>
            <option value="STAFF">{STAFF_ROLE_LABEL.STAFF}</option>
          </select>
        </div>
        <div>
          <label htmlFor="staff-status-filter" className="text-sm font-semibold">
            {F.status}
          </label>
          <select id="staff-status-filter" value={state.active === undefined ? "" : state.active ? "1" : "0"} onChange={(e) => go({ active: e.target.value === "" ? undefined : e.target.value === "1" })} className={select}>
            <option value="">{F.any}</option>
            <option value="1">{STAFF_ADMIN.status.active}</option>
            <option value="0">{STAFF_ADMIN.status.inactive}</option>
          </select>
        </div>
      </div>
      {hasActiveStaffFilters(state) && (
        <div className="mt-2">
          <Link href={STAFF_PATH} replace scroll={false} className="inline-flex min-h-10 items-center px-1 text-sm font-semibold text-sale hover:underline">
            {F.clear}
          </Link>
        </div>
      )}
    </form>
  );
}
