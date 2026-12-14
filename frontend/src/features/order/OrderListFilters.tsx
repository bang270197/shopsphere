"use client";

import { useRouter } from "next/navigation";
import { useId, useRef, useState, type FormEvent } from "react";
import { Dialog } from "@/components/Dialog";
import { SearchIcon } from "@/components/Icons";
import { assertDateRangeMessage } from "./dateRangeMessage";
import { ORDER_STATUS_LABEL, PAYMENT_STATUS_LABEL } from "@/lib/labels/vi";
import type { OrderStatus, PaymentStatus } from "@/lib/models/order";
import { useAdapterNow } from "./useHoldCountdown";
import {
  DATE_PRESET_DAYS,
  PAYMENT_FILTER_OPTIONS,
  STATUS_FILTER_OPTIONS,
  activePreset,
  buildOrderListHref,
  presetRange,
  sheetFilterCount,
  type OrderListState,
} from "./orderListUrl";

const field = "min-h-11 w-full rounded-tile border-2 border-line bg-shell px-3 text-sm focus:border-lagoon";
const label = "mb-1.5 block text-sm font-medium";

/** Order-code search: one box, submitted with Enter or the button; the code is matched partly, ignoring case and spaces. */
function SearchBox({ state, onSubmit }: { state: OrderListState; onSubmit: (q: string) => void }) {
  const id = useId();
  const [text, setText] = useState(state.q ?? "");
  const submit = (e: FormEvent) => {
    e.preventDefault();
    onSubmit(text.trim());
  };
  return (
    <form role="search" onSubmit={submit} className="flex min-w-0 flex-1 gap-2">
      <div className="min-w-0 flex-1">
        <label htmlFor={id} className="sr-only">
          Tìm theo mã đơn hàng
        </label>
        <input
          id={id}
          type="search"
          value={text}
          onChange={(e) => setText(e.target.value)}
          placeholder="Mã đơn hàng"
          autoComplete="off"
          maxLength={40}
          className={`${field} font-mono placeholder:font-sans`}
        />
      </div>
      <button type="submit" className="flex min-h-11 items-center gap-2 rounded-tile bg-lagoon px-4 text-sm font-semibold text-shell hover:bg-lagoon-deep">
        <SearchIcon className="size-4" />
        Tìm
      </button>
    </form>
  );
}

interface FieldsProps {
  state: OrderListState;
  /** Navigates to the list with the patch applied. */
  apply: (patch: Parameters<typeof buildOrderListHref>[1]) => void;
}

/** Status, payment status and placed-date range. A change applies at once (it writes the URL); an inverted range shows why and applies nothing. */
function FilterFields({ state, apply }: FieldsProps) {
  const prefix = useId();
  const nowMs = useAdapterNow();
  const [draft, setDraft] = useState({ from: state.from ?? "", to: state.to ?? "" });
  const [dateError, setDateError] = useState<string | null>(null);
  const preset = nowMs === null ? undefined : activePreset(state.from, state.to, nowMs);

  const setRange = (from: string, to: string) => {
    setDraft({ from, to });
    const message = assertDateRangeMessage(from || undefined, to || undefined);
    setDateError(message);
    if (!message) apply({ from: from || undefined, to: to || undefined });
  };

  return (
    <div className="grid gap-4 lg:grid-cols-[repeat(2,minmax(0,15rem))_minmax(0,1fr)] lg:items-start">
      {state.tab === "all" && (
        <div>
          <label htmlFor={`${prefix}-don`} className={label}>
            Trạng thái đơn hàng
          </label>
          <select id={`${prefix}-don`} value={state.status ?? ""} onChange={(e) => apply({ status: (e.target.value || undefined) as OrderStatus | undefined })} className={field}>
            <option value="">Tất cả trạng thái</option>
            {STATUS_FILTER_OPTIONS.map((s) => (
              <option key={s} value={s}>
                {ORDER_STATUS_LABEL[s]}
              </option>
            ))}
          </select>
        </div>
      )}
      <div>
        <label htmlFor={`${prefix}-tt`} className={label}>
          Trạng thái thanh toán
        </label>
        <select id={`${prefix}-tt`} value={state.payment ?? ""} onChange={(e) => apply({ payment: (e.target.value || undefined) as PaymentStatus | undefined })} className={field}>
          <option value="">Tất cả</option>
          {PAYMENT_FILTER_OPTIONS.map((s) => (
            <option key={s} value={s}>
              {PAYMENT_STATUS_LABEL[s]}
            </option>
          ))}
        </select>
      </div>
      <fieldset className={`min-w-0 ${state.tab === "all" ? "" : "lg:col-span-2"}`}>
        <legend className={label}>Ngày đặt hàng</legend>
        <div className="flex flex-wrap gap-2">
          {DATE_PRESET_DAYS.map((days) => (
            <button
              key={days}
              type="button"
              aria-pressed={preset === days}
              disabled={nowMs === null}
              onClick={() => {
                if (nowMs === null) return;
                if (preset === days) setRange("", "");
                else {
                  const range = presetRange(days, nowMs);
                  setRange(range.from, range.to);
                }
              }}
              className={`min-h-11 rounded-tile border-2 px-3 text-sm font-semibold ${preset === days ? "border-lagoon bg-lagoon-soft text-lagoon-deep" : "border-line bg-shell text-ink-soft hover:border-lagoon"}`}
            >
              {days} ngày
            </button>
          ))}
          <div className="flex min-w-0 flex-[1_1_16rem] items-center gap-2">
            <label className="sr-only" htmlFor={`${prefix}-tu`}>
              Từ ngày
            </label>
            <input id={`${prefix}-tu`} type="date" value={draft.from} max={draft.to || undefined} onChange={(e) => setRange(e.target.value, draft.to)} className={`${field} min-w-0`} />
            <span aria-hidden="true" className="text-ink-soft">
              đến
            </span>
            <label className="sr-only" htmlFor={`${prefix}-den`}>
              Đến ngày
            </label>
            <input id={`${prefix}-den`} type="date" value={draft.to} min={draft.from || undefined} onChange={(e) => setRange(draft.from, e.target.value)} className={`${field} min-w-0`} />
          </div>
        </div>
        {dateError && (
          <p role="alert" className="mt-2 text-sm font-medium text-sale-deep">
            {dateError}
          </p>
        )}
      </fieldset>
    </div>
  );
}

/**
 * Search box plus the filters. Wide screens show the filters inline; phones show a "Bộ lọc" button that opens them in a
 * bottom sheet. Every change is a navigation, so the URL always says what is on screen.
 */
export function OrderListFilters({ state, total }: { state: OrderListState; total: number | undefined }) {
  const router = useRouter();
  const [sheetOpen, setSheetOpen] = useState(false);
  const trigger = useRef<HTMLButtonElement>(null);
  const apply = (patch: Parameters<typeof buildOrderListHref>[1]) => router.push(buildOrderListHref(state, patch), { scroll: false });
  const count = sheetFilterCount(state);
  // Remount the date inputs when the URL's range changes elsewhere (a chip, "Xóa bộ lọc", Back).
  const fieldsKey = `${state.from ?? ""}|${state.to ?? ""}|${state.tab}`;

  return (
    <section aria-label="Tìm kiếm và bộ lọc" className="rounded-slot bg-shell p-3 ring-1 ring-line md:p-4">
      <div className="flex gap-2">
        <SearchBox key={state.q ?? ""} state={state} onSubmit={(q) => apply({ q: q || undefined })} />
        <button
          ref={trigger}
          type="button"
          aria-haspopup="dialog"
          onClick={() => setSheetOpen(true)}
          className="flex min-h-11 shrink-0 items-center gap-2 rounded-tile border-2 border-lagoon bg-shell px-3 text-sm font-semibold text-lagoon hover:bg-lagoon-soft lg:hidden"
        >
          <svg viewBox="0 0 24 24" aria-hidden="true" className="size-4 fill-none stroke-current" strokeWidth={2.2} strokeLinecap="round">
            <path d="M4 6h16M7 12h10M10 18h4" />
          </svg>
          Bộ lọc
          {count > 0 && <span className="grid min-w-5 place-items-center rounded-full bg-lagoon px-1.5 text-xs leading-5 text-shell">{count}</span>}
        </button>
      </div>
      <div className="mt-4 hidden border-t border-line pt-4 lg:block">
        <FilterFields key={fieldsKey} state={state} apply={apply} />
      </div>
      <Dialog open={sheetOpen} onClose={() => setSheetOpen(false)} title="Bộ lọc đơn hàng">
        <FilterFields key={`sheet-${fieldsKey}`} state={state} apply={apply} />
        <button type="button" onClick={() => setSheetOpen(false)} className="mt-5 w-full rounded-tile bg-lagoon py-3 text-sm font-semibold text-shell hover:bg-lagoon-deep">
          {total === undefined ? "Xem đơn hàng" : `Xem ${total} đơn hàng`}
        </button>
      </Dialog>
    </section>
  );
}
