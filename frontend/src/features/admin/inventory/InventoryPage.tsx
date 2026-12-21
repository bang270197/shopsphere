"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Toast, type ToastData } from "@/components/Toast";
import { INVENTORY_ADMIN } from "@/lib/labels/admin";
import type { AdminInventoryRow, AdminStockFilter, InventorySort, StockAdjustmentResult } from "@/lib/models/admin";
import { can } from "@/lib/permissions";
import { useCategoryTree } from "../categories/useCategoryTree";
import { STOCK_STYLE } from "../shared/statusStyles";
import { useStaff } from "../useStaff";
import { AdjustStockDialog } from "./AdjustStockDialog";
import { HoldsTab } from "./HoldsTab";
import { INVENTORY_PAGE_SIZE, INVENTORY_PATH, buildInventoryHref, hasActiveFilters, parseInventorySearch, toInventoryQuery, type InventoryState, type InventoryTab } from "./inventoryUrl";
import { SkuDetailDrawer } from "./SkuDetailDrawer";
import { SkuIdentity } from "./SkuIdentity";
import { StockBar } from "./StockBar";
import { StockSummary } from "./StockSummary";
import { useInventoryList } from "./useInventory";

const T = INVENTORY_ADMIN;
const outline = "min-h-10 rounded-tile border border-line bg-shell px-4 text-sm font-semibold hover:bg-mist";
const select = "mt-1 block min-h-10 w-full rounded-tile border-2 border-line bg-shell px-2.5 text-sm focus:border-lagoon";
const ROW_GRID = "grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-3 gap-y-2 xl:grid-cols-[minmax(0,1fr)_6rem_6.5rem_11rem_9rem] xl:gap-x-4";

function Tabs({ state, holdsUnits }: { state: InventoryState; holdsUnits?: number }) {
  const tabs: { id: InventoryTab; label: string }[] = [
    { id: "skus", label: T.tabs.skus },
    { id: "holds", label: holdsUnits !== undefined && holdsUnits > 0 ? `${T.tabs.holds} (${holdsUnits})` : T.tabs.holds },
  ];
  return (
    <div role="tablist" aria-label={T.tabs.group} className="flex gap-1 overflow-x-auto border-b border-line">
      {tabs.map((tab) => {
        const on = state.tab === tab.id;
        return (
          <Link
            key={tab.id}
            role="tab"
            aria-selected={on}
            href={buildInventoryHref(state, { tab: tab.id })}
            replace
            scroll={false}
            className={`-mb-px min-h-11 shrink-0 whitespace-nowrap border-b-4 px-4 py-2.5 text-sm font-semibold ${on ? "border-lagoon text-lagoon-deep" : "border-transparent text-ink-soft hover:text-ink"}`}
          >
            {tab.label}
          </Link>
        );
      })}
    </div>
  );
}

function Filters({ state }: { state: InventoryState }) {
  const router = useRouter();
  const tree = useCategoryTree();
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
    const timer = setTimeout(() => router.replace(buildInventoryHref(latest.current, { q: text.trim() }), { scroll: false }), 300);
    return () => clearTimeout(timer);
  }, [text, router]);

  const categories = tree.status === "ready" ? tree.tree : [];
  const category = categories.find((c) => c.id === state.categoryId);
  const go = (patch: Partial<InventoryState>) => router.replace(buildInventoryHref(state, patch), { scroll: false });
  const F = T.filters;
  return (
    <form role="search" aria-label={F.group} onSubmit={(e) => e.preventDefault()} className="rounded-slot bg-shell p-3 ring-1 ring-line md:p-4">
      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-[minmax(0,2fr)_repeat(4,minmax(0,1fr))]">
        <div className="sm:col-span-2 xl:col-span-1">
          <label htmlFor="inventory-search" className="text-sm font-semibold">
            {T.search}
          </label>
          <input
            id="inventory-search"
            type="search"
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder={T.searchPlaceholder}
            autoComplete="off"
            className="mt-1 block min-h-10 w-full rounded-tile border-2 border-line bg-shell px-3 text-sm placeholder:text-ink-soft/70 focus:border-lagoon"
          />
        </div>
        <div>
          <label htmlFor="inventory-category" className="text-sm font-semibold">
            {F.category}
          </label>
          <select id="inventory-category" value={state.categoryId ?? ""} onChange={(e) => go({ categoryId: e.target.value || undefined })} className={select}>
            <option value="">{F.allCategories}</option>
            {categories.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor="inventory-sub" className="text-sm font-semibold">
            {F.subcategory}
          </label>
          <select id="inventory-sub" value={state.subcategoryId ?? ""} disabled={!category} onChange={(e) => go({ subcategoryId: e.target.value || undefined })} className={`${select} disabled:bg-mist disabled:text-ink-soft`}>
            <option value="">{F.allSubcategories}</option>
            {category?.children.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor="inventory-status" className="text-sm font-semibold">
            {F.status}
          </label>
          <select id="inventory-status" value={state.status ?? ""} onChange={(e) => go({ status: (e.target.value || undefined) as AdminStockFilter | undefined })} className={select}>
            <option value="">{F.any}</option>
            <option value="IN_STOCK">{T.statusOptions.IN_STOCK}</option>
            <option value="LOW_STOCK">{T.statusOptions.LOW_STOCK}</option>
            <option value="OUT_OF_STOCK">{T.statusOptions.OUT_OF_STOCK}</option>
          </select>
        </div>
        <div>
          <label htmlFor="inventory-sort" className="text-sm font-semibold">
            {F.sort}
          </label>
          <select id="inventory-sort" value={state.sort} onChange={(e) => go({ sort: e.target.value as InventorySort })} className={select}>
            {(Object.keys(T.sortOptions) as InventorySort[]).map((key) => (
              <option key={key} value={key}>
                {T.sortOptions[key]}
              </option>
            ))}
          </select>
        </div>
      </div>
      {hasActiveFilters(state) && (
        <div className="mt-2">
          <Link href={INVENTORY_PATH} replace scroll={false} className="inline-flex min-h-10 items-center px-1 text-sm font-semibold text-sale hover:underline">
            {F.clear}
          </Link>
        </div>
      )}
    </form>
  );
}

function Figure({ label, children, align = "right" }: { label: string; children: React.ReactNode; align?: "right" | "left" }) {
  return (
    <div className={`min-w-0 flex-1 ${align === "right" ? "xl:text-right" : ""}`}>
      <p className="text-xs text-ink-soft xl:hidden">{label}</p>
      {children}
    </div>
  );
}

function Row({ row, canAdjust, onAdjust, onDetail }: { row: AdminInventoryRow; canAdjust: boolean; onAdjust: (row: AdminInventoryRow) => void; onDetail: (row: AdminInventoryRow) => void }) {
  const style = STOCK_STYLE[row.status];
  const text = "min-h-9 whitespace-nowrap rounded-tile px-2.5 text-sm font-semibold hover:bg-mist";
  return (
    <li data-sku={row.sku} className={`${ROW_GRID} border-t border-line bg-shell px-3 py-3 first:border-t-0 md:px-4`}>
      <SkuIdentity row={row} />
      <div className="col-span-2 flex gap-4 xl:contents">
        <Figure label={T.columns.onHand}>
          <p className="font-display text-lg font-bold tabular-nums" data-cell="on-hand">
            {row.onHand}
          </p>
        </Figure>
        <Figure label={T.columns.reserved}>
          <p className="flex items-baseline gap-1.5 xl:justify-end">
            <span className={`font-display text-lg font-bold tabular-nums ${row.reserved > 0 ? "text-amber-deep" : "text-ink-soft"}`} data-cell="reserved">
              {row.reserved}
            </span>
            {row.holds.orders > 0 && <span className="text-xs text-ink-soft">{T.holdsCount(row.holds.orders)}</span>}
          </p>
        </Figure>
        <Figure label={T.columns.available} align="left">
          <p className="flex items-baseline gap-2">
            <span className="font-display text-lg font-bold tabular-nums" data-cell="available">
              {row.available}
            </span>
            <span className={`flex items-center gap-1.5 text-xs font-semibold ${style.text}`}>
              <span aria-hidden="true" className={`size-2 shrink-0 rounded-full ${style.dot}`} />
              {T.statusOptions[row.status]}
            </span>
          </p>
          <div className="mt-1.5">
            <StockBar onHand={row.onHand} reserved={row.reserved} available={row.available} status={row.status} />
          </div>
        </Figure>
      </div>
      <div className="col-start-2 row-start-1 flex items-center justify-end gap-0.5 xl:col-start-auto xl:row-start-auto">
        {canAdjust && (
          <button type="button" aria-label={T.adjustLabel(row.productName, row.sku)} onClick={() => onAdjust(row)} className={`${text} text-lagoon`}>
            {T.adjust}
          </button>
        )}
        <button type="button" aria-label={T.detailLabel(row.productName, row.sku)} onClick={() => onDetail(row)} className={text}>
          {T.detail}
        </button>
      </div>
    </li>
  );
}

function ListHeader() {
  const cell = "text-xs font-semibold text-ink-soft";
  return (
    <div aria-hidden="true" className={`hidden border-b border-line bg-mist/60 px-4 py-2 xl:grid ${ROW_GRID}`}>
      <span className={cell}>{T.columns.product}</span>
      <span className={`${cell} text-right`}>{T.columns.onHand}</span>
      <span className={`${cell} text-right`}>{T.columns.reserved}</span>
      <span className={cell}>{T.columns.available}</span>
      <span className={`${cell} text-right`}>{T.columns.actions}</span>
    </div>
  );
}

export function InventoryPage() {
  const { access } = useStaff();
  const canAdjust = can(access.staff, "inventory.adjust");
  const params = useSearchParams();
  const router = useRouter();
  const state = useMemo(() => parseInventorySearch(params), [params]);
  const query = useMemo(() => toInventoryQuery(state), [state]);
  const load = useInventoryList(query);
  const [adjusting, setAdjusting] = useState<AdminInventoryRow | null>(null);
  const [detail, setDetail] = useState<AdminInventoryRow | null>(null);
  const [toast, setToast] = useState<ToastData | null>(null);
  const toastId = useRef(0);
  const closeToast = useCallback(() => setToast(null), []);

  const page = load.status === "ready" ? load.data : null;
  const filtered = hasActiveFilters(state);
  // The dialog and drawer show the SKU as it reads now (a hold may lapse while they are open).
  const live = (row: AdminInventoryRow | null) => (row ? (page?.items.find((r) => r.key === row.key) ?? row) : null);
  const adjustingRow = live(adjusting);
  const detailRow = live(detail);

  const saved = (result: StockAdjustmentResult) => {
    toastId.current += 1;
    setToast({ id: toastId.current, title: T.toast.saved(result.row.sku, result.movement.before, result.movement.after) });
  };

  return (
    <div className="space-y-4">
      <header>
        <h1 className="font-display text-2xl font-bold tracking-tight">{T.title}</h1>
        <p className="mt-1 max-w-[70ch] text-sm text-ink-soft">{T.intro}</p>
        <p className="mt-1 text-xs font-semibold text-ink-soft">{T.formula}</p>
      </header>

      {!canAdjust && (
        <p className="rounded-tile bg-slate-soft px-4 py-2.5 text-sm font-medium text-slate-deep" data-testid="read-only-note">
          {T.readOnly}
        </p>
      )}

      {page && state.tab === "skus" && <StockSummary summary={page.summary} active={state.status} onPick={(status) => router.replace(buildInventoryHref(state, { status }), { scroll: false })} />}

      <Tabs state={state} holdsUnits={page?.summary.reservedUnits} />

      {state.tab === "holds" ? (
        <HoldsTab />
      ) : (
        <>
          <Filters state={state} />

          {load.status === "loading" && (
            <div role="status" aria-label={T.loading} className="space-y-2">
              {[0, 1, 2, 3, 4].map((i) => (
                <div key={i} className="h-16 animate-pulse rounded-tile bg-line" />
              ))}
            </div>
          )}

          {(load.status === "error" || load.status === "forbidden" || load.status === "missing") && (
            <div role="alert" className="flex flex-wrap items-center gap-3 rounded-tile bg-sale-soft px-4 py-3 text-sm font-medium text-sale-deep">
              <span>{T.loadError}</span>
              <button type="button" onClick={load.reload} className="rounded-tile border border-sale px-3 py-1 font-semibold hover:bg-shell">
                {T.retry}
              </button>
            </div>
          )}

          {page && page.total === 0 && (
            <div className="flex flex-col items-center rounded-slot border-2 border-dashed border-line bg-shell px-6 py-12 text-center">
              <span aria-hidden="true" className="hold-stripes mb-4 size-10 rounded-full" />
              <p className="font-display text-lg font-semibold">{filtered ? T.noMatch.title : T.empty.title}</p>
              <p className="mt-1.5 max-w-[48ch] text-sm text-ink-soft">{filtered ? T.noMatch.message : T.empty.message}</p>
              {filtered && (
                <Link href={INVENTORY_PATH} replace className={`${outline} mt-5 inline-flex items-center`}>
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
                    <Row key={row.key} row={row} canAdjust={canAdjust} onAdjust={setAdjusting} onDetail={setDetail} />
                  ))}
                </ul>
              </div>
              {page.items.length < page.total && (
                <div className="flex justify-center">
                  <button type="button" onClick={() => router.replace(buildInventoryHref(state, { page: state.page + 1 }), { scroll: false })} className={outline}>
                    {T.loadMore} ({Math.min(INVENTORY_PAGE_SIZE, page.total - page.items.length)})
                  </button>
                </div>
              )}
            </>
          )}
        </>
      )}

      {canAdjust && adjustingRow && <AdjustStockDialog row={adjustingRow} onClose={() => setAdjusting(null)} onSaved={saved} />}
      {detailRow && <SkuDetailDrawer row={detailRow} onClose={() => setDetail(null)} />}
      <Toast toast={toast} onClose={closeToast} />
    </div>
  );
}
