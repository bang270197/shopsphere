"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ORDER_ADMIN } from "@/lib/labels/admin";
import { PAYMENT_STATUS_LABEL } from "@/lib/labels/vi";
import type { PaymentMethod, PaymentStatus } from "@/lib/models/order";
import { PAYMENT_FILTER_OPTIONS } from "@/features/order/orderListUrl";
import { ADMIN_ORDERS_PATH, buildAdminOrderHref, hasActiveFilters, type AdminOrderListState } from "./adminOrderUrl";

const T = ORDER_ADMIN;
const select = "mt-1 block min-h-10 w-full rounded-tile border-2 border-line bg-shell px-2.5 text-sm focus:border-lagoon";

/** Search plus the payment, method and date filters. Every change writes the URL; an inverted date range explains itself and applies nothing. */
export function OrderFilters({ state }: { state: AdminOrderListState }) {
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
    const timer = setTimeout(() => router.replace(buildAdminOrderHref(latest.current, { q: text.trim() }), { scroll: false }), 300);
    return () => clearTimeout(timer);
  }, [text, router]);

  const [dates, setDates] = useState({ from: state.from ?? "", to: state.to ?? "" });
  const [lastRange, setLastRange] = useState(`${state.from ?? ""}|${state.to ?? ""}`);
  if (lastRange !== `${state.from ?? ""}|${state.to ?? ""}`) {
    setLastRange(`${state.from ?? ""}|${state.to ?? ""}`);
    setDates({ from: state.from ?? "", to: state.to ?? "" });
  }
  const inverted = dates.from !== "" && dates.to !== "" && dates.from > dates.to;
  const setRange = (next: { from: string; to: string }) => {
    setDates(next);
    if (next.from && next.to && next.from > next.to) return;
    router.replace(buildAdminOrderHref(state, { from: next.from || undefined, to: next.to || undefined }), { scroll: false });
  };

  const go = (patch: Partial<AdminOrderListState>) => router.replace(buildAdminOrderHref(state, patch), { scroll: false });
  const F = T.filters;
  return (
    <form role="search" aria-label={F.group} onSubmit={(e) => e.preventDefault()} className="rounded-slot bg-shell p-3 ring-1 ring-line md:p-4">
      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-[minmax(0,2fr)_repeat(4,minmax(0,1fr))]">
        <div className="sm:col-span-2 xl:col-span-1">
          <label htmlFor="admin-order-search" className="text-sm font-semibold">
            {T.search}
          </label>
          <input
            id="admin-order-search"
            type="search"
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder={T.searchPlaceholder}
            autoComplete="off"
            className="mt-1 block min-h-10 w-full rounded-tile border-2 border-line bg-shell px-3 text-sm placeholder:text-ink-soft/70 focus:border-lagoon"
          />
        </div>
        <div>
          <label htmlFor="admin-order-payment" className="text-sm font-semibold">
            {F.payment}
          </label>
          <select id="admin-order-payment" value={state.payment ?? ""} onChange={(e) => go({ payment: (e.target.value || undefined) as PaymentStatus | undefined })} className={select}>
            <option value="">{F.any}</option>
            {PAYMENT_FILTER_OPTIONS.map((status) => (
              <option key={status} value={status}>
                {PAYMENT_STATUS_LABEL[status]}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor="admin-order-method" className="text-sm font-semibold">
            {F.method}
          </label>
          <select id="admin-order-method" value={state.method ?? ""} onChange={(e) => go({ method: (e.target.value || undefined) as PaymentMethod | undefined })} className={select}>
            <option value="">{F.any}</option>
            <option value="COD">{T.methodOptions.COD}</option>
            <option value="MOCK_PAYMENT">{T.methodOptions.MOCK_PAYMENT}</option>
          </select>
        </div>
        <div>
          <label htmlFor="admin-order-from" className="text-sm font-semibold">
            {F.from}
          </label>
          <input id="admin-order-from" type="date" value={dates.from} onChange={(e) => setRange({ from: e.target.value, to: dates.to })} className={select} />
        </div>
        <div>
          <label htmlFor="admin-order-to" className="text-sm font-semibold">
            {F.to}
          </label>
          <input id="admin-order-to" type="date" value={dates.to} onChange={(e) => setRange({ from: dates.from, to: e.target.value })} className={select} />
        </div>
      </div>
      {(inverted || state.dateRangeInvalid) && (
        <p role="alert" className="mt-2 text-sm font-medium text-sale-deep">
          {F.dateInvalid}
        </p>
      )}
      {hasActiveFilters(state) && (
        <div className="mt-2">
          <Link href={ADMIN_ORDERS_PATH} replace scroll={false} className="inline-flex min-h-10 items-center px-1 text-sm font-semibold text-sale hover:underline">
            {F.clear}
          </Link>
        </div>
      )}
    </form>
  );
}
