"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Toast, type ToastData } from "@/components/Toast";
import { SnapshotArt } from "@/features/order/SnapshotArt";
import { setProductVisibility } from "@/lib/api";
import { ApiError } from "@/lib/api/errors";
import { formatVnd } from "@/lib/format";
import { PRODUCT_ADMIN } from "@/lib/labels/admin";
import type { AdminProductRow, AdminProductSort, AdminStockFilter, AdminVisibilityFilter } from "@/lib/models/admin";
import { can } from "@/lib/permissions";
import { useCategoryTree } from "../categories/useCategoryTree";
import { useStaff } from "../useStaff";
import { HideProductDialog } from "./HideProductDialog";
import { StockCell, VisibilityBadge } from "./ProductBadges";
import { PRODUCT_LIST_PATH, PRODUCT_PAGE_SIZE, buildProductListHref, hasActiveFilters, parseProductListSearch, toAdminQuery, type ProductListState } from "./productListUrl";
import { useProductList } from "./useProductAdmin";

const T = PRODUCT_ADMIN;

const primary = "inline-flex min-h-10 items-center rounded-tile bg-lagoon px-4 text-sm font-semibold text-shell hover:bg-lagoon-deep";
const outline = "min-h-10 rounded-tile border border-line bg-shell px-4 text-sm font-semibold hover:bg-mist";
const select = "mt-1 block min-h-10 w-full rounded-tile border-2 border-line bg-shell px-2.5 text-sm focus:border-lagoon";
/** Seven columns on wide screens; below that the price, stock and visibility sit under the name. */
const ROW_GRID = "grid grid-cols-[3rem_minmax(0,1fr)_auto] items-center gap-x-3 gap-y-1 xl:grid-cols-[3.5rem_minmax(0,1fr)_8rem_11rem_8.5rem_7.5rem_5.5rem] xl:gap-x-3";

function Filters({ state }: { state: ProductListState }) {
  const router = useRouter();
  const tree = useCategoryTree();
  const [text, setText] = useState(state.q);
  const latest = useRef(state);
  useEffect(() => {
    latest.current = state;
  });

  // Typing waits a moment before it changes the address; an outside change (clear filters) replaces the text.
  const [lastQ, setLastQ] = useState(state.q);
  if (state.q !== lastQ) {
    setLastQ(state.q);
    if (state.q !== text.trim()) setText(state.q);
  }
  useEffect(() => {
    if (text.trim() === latest.current.q) return;
    const timer = setTimeout(() => router.replace(buildProductListHref(latest.current, { q: text.trim() }), { scroll: false }), 300);
    return () => clearTimeout(timer);
  }, [text, router]);

  const categories = tree.status === "ready" ? tree.tree : [];
  const category = categories.find((c) => c.id === state.categoryId);
  const go = (patch: Partial<ProductListState>) => router.replace(buildProductListHref(state, patch), { scroll: false });

  return (
    <form role="search" aria-label={T.filters.group} onSubmit={(e) => e.preventDefault()} className="rounded-slot bg-shell p-3 ring-1 ring-line md:p-4">
      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-[minmax(0,2fr)_repeat(4,minmax(0,1fr))]">
        <div className="sm:col-span-2 xl:col-span-1">
          <label htmlFor="product-search" className="text-sm font-semibold">
            {T.search}
          </label>
          <input
            id="product-search"
            type="search"
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder={T.searchPlaceholder}
            autoComplete="off"
            className="mt-1 block min-h-10 w-full rounded-tile border-2 border-line bg-shell px-3 text-sm placeholder:text-ink-soft/70 focus:border-lagoon"
          />
        </div>
        <div>
          <label htmlFor="product-filter-category" className="text-sm font-semibold">
            {T.filters.category}
          </label>
          <select id="product-filter-category" value={state.categoryId ?? ""} onChange={(e) => go({ categoryId: e.target.value || undefined })} className={select}>
            <option value="">{T.filters.allCategories}</option>
            {categories.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor="product-filter-sub" className="text-sm font-semibold">
            {T.filters.subcategory}
          </label>
          <select id="product-filter-sub" value={state.subcategoryId ?? ""} disabled={!category} onChange={(e) => go({ subcategoryId: e.target.value || undefined })} className={`${select} disabled:bg-mist disabled:text-ink-soft`}>
            <option value="">{T.filters.allSubcategories}</option>
            {category?.children.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor="product-filter-visibility" className="text-sm font-semibold">
            {T.filters.visibility}
          </label>
          <select id="product-filter-visibility" value={state.visibility ?? ""} onChange={(e) => go({ visibility: (e.target.value || undefined) as AdminVisibilityFilter | undefined })} className={select}>
            <option value="">{T.filters.any}</option>
            <option value="visible">{T.visibilityOptions.visible}</option>
            <option value="hidden">{T.visibilityOptions.hidden}</option>
          </select>
        </div>
        <div>
          <label htmlFor="product-filter-stock" className="text-sm font-semibold">
            {T.filters.stock}
          </label>
          <select id="product-filter-stock" value={state.stock ?? ""} onChange={(e) => go({ stock: (e.target.value || undefined) as AdminStockFilter | undefined })} className={select}>
            <option value="">{T.filters.any}</option>
            <option value="IN_STOCK">{T.stockOptions.IN_STOCK}</option>
            <option value="LOW_STOCK">{T.stockOptions.LOW_STOCK}</option>
            <option value="OUT_OF_STOCK">{T.stockOptions.OUT_OF_STOCK}</option>
          </select>
        </div>
      </div>
      <div className="mt-3 flex flex-wrap items-end justify-between gap-3">
        <div className="w-full sm:w-56">
          <label htmlFor="product-sort" className="text-sm font-semibold">
            {T.filters.sort}
          </label>
          <select id="product-sort" value={state.sort} onChange={(e) => go({ sort: e.target.value as AdminProductSort })} className={select}>
            {(Object.keys(T.sortOptions) as AdminProductSort[]).map((key) => (
              <option key={key} value={key}>
                {T.sortOptions[key]}
              </option>
            ))}
          </select>
        </div>
        {hasActiveFilters(state) && (
          <Link href={PRODUCT_LIST_PATH} replace scroll={false} className="inline-flex min-h-10 items-center px-2 text-sm font-semibold text-sale hover:underline">
            {T.filters.clear}
          </Link>
        )}
      </div>
    </form>
  );
}

function Row({ row, canManage, onHide, onShow }: { row: AdminProductRow; canManage: boolean; onHide: (row: AdminProductRow) => void; onShow: (row: AdminProductRow) => void }) {
  const editHref = `${PRODUCT_LIST_PATH}/${row.id}`;
  const dim = row.listed ? "" : "text-ink-soft";
  const textButton = "min-h-9 whitespace-nowrap rounded-tile px-2.5 text-sm font-semibold hover:bg-mist";
  return (
    <li data-product-id={row.id} className={`${ROW_GRID} border-t border-line bg-shell px-3 py-3 first:border-t-0 md:px-4`}>
      <div className={`relative size-12 overflow-hidden rounded-tile ring-1 ring-line xl:size-14 ${row.listed ? "" : "opacity-60 grayscale"}`}>
        <SnapshotArt thumbnail={row.thumbnail} sizes="56px" />
      </div>

      <div className="contents">
        <div className="min-w-0 xl:self-center">
          <p className={`truncate font-semibold ${row.listed ? "text-ink" : "text-ink-soft"}`}>
            <Link href={editHref} title={row.name} className="hover:text-lagoon hover:underline">
              {row.name}
            </Link>
          </p>
          <p className="truncate text-xs text-ink-soft">
            <span>{T.skuLine(row.sku)}</span>
            {row.variantCount > 0 && <span className="ml-2 rounded-full bg-lagoon-soft px-2 py-0.5 font-semibold text-lagoon-deep">{T.variants(row.variantCount)}</span>}
          </p>
        </div>

        <div className="col-start-2 col-end-4 mt-1 flex flex-wrap items-center gap-x-4 gap-y-1.5 xl:contents">
          <p className={`min-w-0 text-sm xl:self-center ${dim}`}>
            <span className="xl:hidden text-ink-soft">{row.categoryName}</span>
            <span className="hidden xl:block">
              <span className="block truncate" title={row.categoryName}>{row.categoryName}</span>
              <span className="block truncate text-xs text-ink-soft" title={row.subcategoryName}>{row.subcategoryName}</span>
            </span>
          </p>
          <div className={`text-sm xl:self-center xl:text-right ${dim}`}>
            {row.salePrice !== undefined ? (
              <p className="tabular-nums">
                <span className="font-semibold text-sale">{formatVnd(row.salePrice)}</span>
                <s className="ml-1.5 text-xs text-ink-soft">
                  <span className="sr-only">{T.originalPrice}</span>
                  {formatVnd(row.price)}
                </s>
              </p>
            ) : (
              <p className="font-semibold tabular-nums">{formatVnd(row.price)}</p>
            )}
            {row.variantCount > 0 && <p className="hidden text-xs text-ink-soft xl:block">{T.priceFrom}</p>}
          </div>
          <StockCell status={row.stockStatus} available={row.available} reserved={row.reserved} />
          <div className="xl:self-center">
            <VisibilityBadge row={row} />
          </div>
        </div>
      </div>

      <div className="col-start-3 row-start-1 flex items-center justify-end gap-0.5 xl:col-start-auto xl:row-start-auto">
        {canManage ? (
          <>
            <Link href={editHref} aria-label={T.editLabel(row.name)} className={`${textButton} inline-flex items-center text-lagoon`}>
              {T.edit}
            </Link>
            {row.hidden ? (
              <button type="button" aria-label={T.showLabel(row.name)} onClick={() => onShow(row)} className={`${textButton} text-lagoon`}>
                {T.show}
              </button>
            ) : (
              <button type="button" aria-label={T.hideLabel(row.name)} onClick={() => onHide(row)} className={textButton}>
                {T.hide}
              </button>
            )}
          </>
        ) : (
          <Link href={editHref} aria-label={T.viewLabel(row.name)} className={`${textButton} inline-flex items-center text-lagoon`}>
            {T.view}
          </Link>
        )}
      </div>
    </li>
  );
}

function ListHeader() {
  const cell = "text-xs font-semibold text-ink-soft";
  return (
    <div aria-hidden="true" className={`hidden border-b border-line bg-mist/60 px-4 py-2 ${ROW_GRID} xl:grid`}>
      <span />
      <span className={cell}>{T.columns.product}</span>
      <span className={cell}>{T.columns.category}</span>
      <span className={`${cell} text-right`}>{T.columns.price}</span>
      <span className={cell}>{T.columns.stock}</span>
      <span className={cell}>{T.columns.visibility}</span>
      <span className={`${cell} text-right`}>{T.columns.actions}</span>
    </div>
  );
}

export function ProductListPage() {
  const { access } = useStaff();
  const canManage = can(access.staff, "products.manage");
  const params = useSearchParams();
  const router = useRouter();
  const state = useMemo(() => parseProductListSearch(params), [params]);
  const query = useMemo(() => toAdminQuery(state), [state]);
  const load = useProductList(query);
  const [hiding, setHiding] = useState<AdminProductRow | null>(null);
  const [toast, setToast] = useState<ToastData | null>(null);
  const toastId = useRef(0);

  const say = useCallback((title: string, action?: ToastData["action"]) => {
    toastId.current += 1;
    setToast({ id: toastId.current, title, action });
  }, []);
  const closeToast = useCallback(() => setToast(null), []);
  const fail = useCallback((error: unknown) => say(error instanceof ApiError ? error.message : T.toast.failed), [say]);

  const show = useCallback(
    async (row: { id: string; name: string }) => {
      try {
        await setProductVisibility(row.id, false);
        say(T.toast.shown(row.name), { label: T.toast.undo, onClick: () => void setProductVisibility(row.id, true).then(() => setToast(null), fail) });
      } catch (error) {
        fail(error);
      }
    },
    [say, fail],
  );

  const onHidden = useCallback(
    (row: { id: string; name: string }) => say(T.toast.hidden(row.name), { label: T.toast.undo, onClick: () => void setProductVisibility(row.id, false).then(() => setToast(null), fail) }),
    [say, fail],
  );

  const page = load.status === "ready" ? load.data : null;
  const filtered = hasActiveFilters(state);

  return (
    <div className="space-y-4">
      <header className="flex flex-wrap items-start justify-between gap-x-6 gap-y-3">
        <div className="min-w-0">
          <h1 className="font-display text-2xl font-bold tracking-tight">{T.title}</h1>
          <p className="mt-1 max-w-[62ch] text-sm text-ink-soft">{T.intro}</p>
        </div>
        {canManage && (
          <Link href={`${PRODUCT_LIST_PATH}/moi`} className={primary}>
            + {T.add}
          </Link>
        )}
      </header>

      {!canManage && (
        <p className="rounded-tile bg-slate-soft px-4 py-2.5 text-sm font-medium text-slate-deep" data-testid="read-only-note">
          {T.readOnly}
        </p>
      )}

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
          <span aria-hidden="true" className="mb-4 size-10 rounded-full border-4 border-marigold" />
          <p className="font-display text-lg font-semibold">{filtered ? T.noMatch.title : T.empty.title}</p>
          <p className="mt-1.5 max-w-[48ch] text-sm text-ink-soft">{filtered ? T.noMatch.message : T.empty.message}</p>
          {filtered ? (
            <Link href={PRODUCT_LIST_PATH} replace className={`${outline} mt-5 inline-flex items-center`}>
              {T.filters.clear}
            </Link>
          ) : (
            canManage && (
              <Link href={`${PRODUCT_LIST_PATH}/moi`} className={`${primary} mt-5`}>
                + {T.add}
              </Link>
            )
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
                <Row key={row.id} row={row} canManage={canManage} onHide={setHiding} onShow={(r) => void show(r)} />
              ))}
            </ul>
          </div>
          {page.items.length < page.total && (
            <div className="flex justify-center">
              <button type="button" onClick={() => router.replace(buildProductListHref(state, { page: state.page + 1 }), { scroll: false })} className={outline}>
                {T.loadMore} ({Math.min(PRODUCT_PAGE_SIZE, page.total - page.items.length)})
              </button>
            </div>
          )}
        </>
      )}

      {hiding && <HideProductDialog product={hiding} onClose={() => setHiding(null)} onHidden={onHidden} />}
      <Toast toast={toast} onClose={closeToast} />
    </div>
  );
}
