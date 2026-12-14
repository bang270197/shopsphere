"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { STATUS_PARAM } from "@/features/order/orderListUrl";
import { DASHBOARD } from "@/lib/labels/admin";
import { DASHBOARD_FULFILMENT_LINK } from "@/lib/labels/fulfilment";
import type { FulfilmentTab } from "@/lib/models/admin";
import type { DashboardStats } from "@/lib/models/admin";
import type { Permission } from "@/lib/models/staff";
import { can } from "@/lib/permissions";
import { fulfilmentHref } from "./fulfilment/fulfilmentUrl";
import { DayColumns, StatusBars } from "./DashboardCharts";
import { useDashboard } from "./useDashboard";
import { useStaff } from "./useStaff";

const card = "relative rounded-tile bg-shell p-4 ring-1 ring-line";

/** A figure with its definition under it. The title links to its screen only when the staff member may open it. */
function StatTile({ label, value, note, href, accent = false, extra }: { label: string; value: number; note: ReactNode; href?: string; accent?: boolean; extra?: { label: string; href: string } }) {
  return (
    <article className={`${card} ${accent ? "border-l-4 border-marigold" : ""}`}>
      <h2 className="text-sm font-semibold text-ink-soft">
        {href ? (
          <Link href={href} className="after:absolute after:inset-0 hover:text-lagoon hover:underline">
            {label}
          </Link>
        ) : (
          label
        )}
      </h2>
      <p className="mt-1 font-display text-3xl font-bold tabular-nums leading-tight">{value.toLocaleString("vi-VN")}</p>
      <p className="mt-1 text-xs leading-5 text-ink-soft">{note}</p>
      {extra && (
        <Link href={extra.href} className="relative z-10 mt-2 inline-flex min-h-8 items-center text-xs font-semibold text-lagoon hover:underline">
          {extra.label} <span aria-hidden="true" className="ml-1">→</span>
        </Link>
      )}
    </article>
  );
}

function StockPanel({ stats, href }: { stats: DashboardStats; href: (filter: "sap-het" | "het-hang") => string | undefined }) {
  const rows = [
    { key: "sap-het" as const, label: DASHBOARD.low, note: DASHBOARD.lowNote, value: stats.lowStockSkus, tone: "bg-amber-soft text-amber-deep" },
    { key: "het-hang" as const, label: DASHBOARD.out, note: DASHBOARD.outNote, value: stats.outOfStockSkus, tone: "bg-sale-soft text-sale-deep" },
  ];
  return (
    <section aria-labelledby="dash-stock" className={card}>
      <h2 id="dash-stock" className="font-display text-base font-bold">
        {DASHBOARD.stockTitle}
      </h2>
      <p className="mt-1 text-xs leading-5 text-ink-soft">{DASHBOARD.stockNote}</p>
      <ul className="mt-3 space-y-2">
        {rows.map((row) => {
          const target = href(row.key);
          const inner = (
            <>
              <span className="min-w-0 flex-1">
                <span className="block text-sm font-semibold">{row.label}</span>
                <span className="block text-xs text-ink-soft">{row.note}</span>
              </span>
              <span className={`rounded-full px-3 py-1 font-display text-xl font-bold tabular-nums ${row.tone}`}>{row.value}</span>
            </>
          );
          return (
            <li key={row.key}>
              {target ? (
                <Link href={target} className="flex items-center gap-3 rounded-tile border border-line px-3 py-2 hover:bg-mist">
                  {inner}
                </Link>
              ) : (
                <div className="flex items-center gap-3 rounded-tile border border-line px-3 py-2">{inner}</div>
              )}
            </li>
          );
        })}
      </ul>
      {stats.lowStockSkus + stats.outOfStockSkus === 0 && <p className="mt-3 text-sm text-ink-soft">{DASHBOARD.stockOk}</p>}
    </section>
  );
}

export function DashboardPage() {
  const { access } = useStaff();
  const load = useDashboard();
  const staff = access.staff;
  const link = (permission: Permission, href: string) => (can(staff, permission) ? href : undefined);
  // A queue figure opens the order list filtered to that status; staff who may only work the board go straight to it. With both, the board is one more link.
  const queue = (status: string, tab: FulfilmentTab) => {
    const board = link("fulfilment.manage", fulfilmentHref(tab));
    const list = link("orders.view", `/admin/don-hang?trang-thai=${status}`);
    return { href: list ?? board, extra: list && board ? { label: DASHBOARD_FULFILMENT_LINK, href: board } : undefined };
  };

  return (
    <div className="space-y-5">
      <header>
        <h1 className="font-display text-2xl font-bold tracking-tight">{DASHBOARD.title}</h1>
        <p className="mt-1 text-sm text-ink-soft">{DASHBOARD.intro}</p>
      </header>

      {load.status === "loading" && (
        <div role="status" aria-label="Đang tải số liệu" className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {[0, 1, 2, 3].map((i) => (
            <div key={i} className="h-28 animate-pulse rounded-tile bg-line" />
          ))}
        </div>
      )}

      {load.status === "error" && (
        <div role="alert" className="flex flex-wrap items-center gap-3 rounded-tile bg-sale-soft px-4 py-3 text-sm font-medium text-sale-deep">
          <span>{DASHBOARD.loadError}</span>
          <button type="button" onClick={load.retry} className="rounded-tile border border-sale px-3 py-1 font-semibold hover:bg-shell">
            {DASHBOARD.retry}
          </button>
        </div>
      )}

      {load.status === "ready" && (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <StatTile label={DASHBOARD.totalOrders} value={load.stats.totalOrders} note={DASHBOARD.totalOrdersNote} href={link("orders.view", "/admin/don-hang")} />
            <StatTile label={DASHBOARD.awaiting} value={load.stats.awaitingProcessing} note={DASHBOARD.awaitingNote} {...queue(STATUS_PARAM.CONFIRMED, "prepare")} accent />
            <StatTile label={DASHBOARD.inDelivery} value={load.stats.inDelivery} note={DASHBOARD.inDeliveryNote} {...queue(STATUS_PARAM.SHIPPED, "shipping")} />
            <StatTile label={DASHBOARD.totalProducts} value={load.stats.totalProducts} note={DASHBOARD.hiddenProducts(load.stats.hiddenProducts)} href={link("products.view", "/admin/san-pham")} />
          </div>

          <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,5fr)_minmax(0,7fr)]">
            <StockPanel stats={load.stats} href={(filter) => link("inventory.view", `/admin/ton-kho?tinh-trang=${filter}`)} />
            <section aria-labelledby="dash-status" className={card}>
              <h2 id="dash-status" className="font-display text-base font-bold">
                {DASHBOARD.byStatusTitle}
              </h2>
              <p className="mb-3 mt-1 text-xs text-ink-soft">{DASHBOARD.byStatusNote}</p>
              <StatusBars rows={load.stats.byStatus} />
            </section>
          </div>

          <section aria-labelledby="dash-days" className={card}>
            <h2 id="dash-days" className="font-display text-base font-bold">
              {DASHBOARD.perDayTitle}
            </h2>
            <p className="mb-3 mt-1 text-xs text-ink-soft">{DASHBOARD.perDayNote}</p>
            <DayColumns days={load.stats.perDay} />
          </section>
        </>
      )}
    </div>
  );
}
