"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useMemo } from "react";
import { useRefreshWhileVisible } from "@/features/order/useRefreshWhileVisible";
import { ORDER_ADMIN } from "@/lib/labels/admin";
import { can } from "@/lib/permissions";
import { ListSkeleton, LoadFailure } from "../shared/LoadStates";
import { useStaff } from "../useStaff";
import { ADMIN_ORDERS_PATH, ADMIN_ORDER_PAGE_SIZE, buildAdminOrderHref, hasActiveFilters, parseAdminOrderSearch, toAdminOrderQuery } from "./adminOrderUrl";
import { OrderFilters } from "./OrderFilters";
import { ORDER_ROW_GRID, OrderRow } from "./OrderRow";
import { OrderStatusChips } from "./OrderStatusChips";
import { useAdminOrderList } from "./useAdminOrders";

const T = ORDER_ADMIN;
const outline = "min-h-10 rounded-tile border border-line bg-shell px-4 text-sm font-semibold hover:bg-mist";

function ListHeader() {
  const cell = "text-xs font-semibold text-ink-soft";
  return (
    <div aria-hidden="true" className={`${ORDER_ROW_GRID} hidden border-b border-line bg-mist/60 px-4 py-2 pl-5 xl:grid`}>
      <span className={cell}>{T.columns.order}</span>
      <span className={cell}>{T.columns.customer}</span>
      <span className={cell}>{T.columns.items}</span>
      <span className={`${cell} text-right`}>{T.columns.total}</span>
      <span className={cell}>{T.columns.status}</span>
      <span className={cell}>{T.columns.payment}</span>
      <span className={`${cell} text-right`}>{T.columns.actions}</span>
    </div>
  );
}

/** /admin/don-hang: every order, searchable and filterable, state in the URL (needs `orders.view`; acting needs `orders.manage`). */
export function AdminOrderListPage() {
  const { access } = useStaff();
  const canManage = can(access.staff, "orders.manage");
  const params = useSearchParams();
  const router = useRouter();
  const state = useMemo(() => parseAdminOrderSearch(params), [params]);
  const query = useMemo(() => toAdminOrderQuery(state), [state]);
  const load = useAdminOrderList(query);
  useRefreshWhileVisible(load.reload);

  const page = load.status === "ready" ? load.data : null;
  const filtered = hasActiveFilters(state);
  const listSearch = params.toString() || undefined;

  return (
    <div className="space-y-4">
      <header>
        <h1 className="font-display text-2xl font-bold tracking-tight">{T.title}</h1>
        <p className="mt-1 max-w-[70ch] text-sm text-ink-soft">{T.intro}</p>
      </header>

      {!canManage && (
        <p className="rounded-tile bg-slate-soft px-4 py-2.5 text-sm font-medium text-slate-deep" data-testid="read-only-note">
          {T.readOnly}
        </p>
      )}

      <OrderStatusChips state={state} counts={page?.counts} />
      <OrderFilters state={state} />

      {load.status === "loading" && <ListSkeleton label={T.loading} />}
      {(load.status === "error" || load.status === "forbidden" || load.status === "missing") && <LoadFailure message={T.loadError} retryLabel={T.retry} onRetry={load.reload} />}

      {page && page.unverified > 0 && (
        <p role="status" className="rounded-tile bg-amber-soft px-4 py-2.5 text-sm font-medium text-amber-deep">
          {T.unverified(page.unverified)}
        </p>
      )}

      {page && page.total === 0 && (
        <div className="flex flex-col items-center rounded-slot border-2 border-dashed border-line bg-shell px-6 py-12 text-center">
          <span aria-hidden="true" className="mb-4 size-10 rounded-full border-4 border-marigold" />
          <p className="font-display text-lg font-semibold">{filtered || page.overall > 0 ? T.noMatch.title : T.empty.title}</p>
          <p className="mt-1.5 max-w-[48ch] text-sm text-ink-soft">{filtered || page.overall > 0 ? T.noMatch.message : T.empty.message}</p>
          {filtered && (
            <Link href={ADMIN_ORDERS_PATH} replace className={`${outline} mt-5 inline-flex items-center`}>
              {T.filters.clear}
            </Link>
          )}
        </div>
      )}

      {page && page.total > 0 && (
        <>
          <p role="status" className="text-sm text-ink-soft">
            {T.count(page.items.length, page.total)}
          </p>
          <div className="overflow-hidden rounded-slot ring-1 ring-line">
            <ListHeader />
            <ul aria-label={T.title}>
              {page.items.map((row) => (
                <OrderRow key={row.order.code} row={row} listSearch={listSearch} />
              ))}
            </ul>
          </div>
          {page.items.length < page.total && (
            <div className="flex justify-center">
              <button type="button" onClick={() => router.replace(buildAdminOrderHref(state, { page: state.page + 1 }), { scroll: false })} className={outline}>
                {T.loadMore} ({Math.min(ADMIN_ORDER_PAGE_SIZE, page.total - page.items.length)})
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
