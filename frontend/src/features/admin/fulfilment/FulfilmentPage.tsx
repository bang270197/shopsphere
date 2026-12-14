"use client";

import { useCallback, useRef, useState } from "react";
import { useSearchParams } from "next/navigation";
import { Toast, type ToastData } from "@/components/Toast";
import { useRefreshWhileVisible } from "@/features/order/useRefreshWhileVisible";
import { isCommerceError, startPreparing } from "@/lib/api";
import { formatVnd } from "@/lib/format";
import { FULFILMENT_ADMIN, SIMULATED_SHIPPING_NOTICE } from "@/lib/labels/fulfilment";
import { ORDER_STATUS_LABEL } from "@/lib/labels/vi";
import type { FulfilmentItem } from "@/lib/models/admin";
import type { IllegalTransitionDetails, Order } from "@/lib/models/order";
import { ListSkeleton, LoadFailure } from "../shared/LoadStates";
import { useStaff } from "../useStaff";
import { CompleteDialog } from "./CompleteDialog";
import { FulfilmentCard } from "./FulfilmentCard";
import type { FulfilmentActionId } from "./fulfilmentActions";
import { FulfilmentTabs } from "./FulfilmentTabs";
import { parseFulfilmentTab } from "./fulfilmentUrl";
import { ShippingFormDialog } from "./ShippingFormDialog";
import { useFulfilmentBoard } from "./useFulfilmentBoard";

const T = FULFILMENT_ADMIN;

type DialogState = { kind: "handover" | "edit" | "complete"; order: Order };

/** /admin/xu-ly-giao-hang: the work board (needs `fulfilment.manage`). Four lists, oldest waiting first; one action per order; refreshes every few seconds and on focus. */
export function FulfilmentPage() {
  const { access } = useStaff();
  const params = useSearchParams();
  const tab = parseFulfilmentTab(params);
  const load = useFulfilmentBoard();
  useRefreshWhileVisible(load.reload);
  const [dialog, setDialog] = useState<DialogState | null>(null);
  const [busyCode, setBusyCode] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [toast, setToast] = useState<ToastData | null>(null);
  const toastId = useRef(0);
  const closeToast = useCallback(() => setToast(null), []);
  const say = (title: string, detail?: string) => {
    toastId.current += 1;
    setToast({ id: toastId.current, title, detail });
  };

  const board = load.status === "ready" ? load.data : null;
  const items = board?.lists[tab] ?? [];
  const staff = access.staff;

  async function start(item: FulfilmentItem) {
    setBusyCode(item.order.code);
    setNotice(null);
    try {
      const started = await startPreparing(item.order.code, item.order.status);
      load.reload();
      say(T.toast.started(started.code));
    } catch (e) {
      if (isCommerceError(e, "ILLEGAL_TRANSITION")) {
        const from = (e.details as IllegalTransitionDetails | undefined)?.from;
        setNotice(T.refused(from ? ORDER_STATUS_LABEL[from] : ""));
        load.reload();
      } else {
        setNotice(isCommerceError(e, "FORBIDDEN") ? T.forbidden : T.unknown);
      }
    } finally {
      setBusyCode(null);
    }
  }

  function onAction(id: FulfilmentActionId, item: FulfilmentItem) {
    setNotice(null);
    if (id === "start") void start(item);
    else if (id === "handover") setDialog({ kind: "handover", order: item.order });
    else if (id === "edit-shipping") setDialog({ kind: "edit", order: item.order });
    else setDialog({ kind: "complete", order: item.order });
  }

  return (
    <div className="space-y-4">
      <header>
        <h1 className="font-display text-2xl font-bold tracking-tight">{T.title}</h1>
        <p className="mt-1 max-w-[75ch] text-sm text-ink-soft">{T.intro}</p>
      </header>

      <FulfilmentTabs active={tab} counts={board?.counts} />

      <p className="flex items-center gap-2 text-sm text-ink-soft">
        <span aria-hidden="true" className="size-2 shrink-0 rounded-full bg-lagoon" />
        {T.tabNotes[tab]}
      </p>
      <p className="rounded-tile border-2 border-dashed border-line bg-shell px-3 py-2 text-xs font-semibold text-ink-soft">{SIMULATED_SHIPPING_NOTICE}</p>

      {notice && (
        <div role="alert" data-testid="refusal" className="flex flex-wrap items-center justify-between gap-3 rounded-tile bg-sale-soft px-4 py-3 text-sm font-medium text-sale-deep">
          <span>{notice}</span>
          <button type="button" onClick={() => setNotice(null)} className="rounded-tile border border-sale px-3 py-1 font-semibold hover:bg-shell">
            {T.dismiss}
          </button>
        </div>
      )}

      {load.status === "loading" && <ListSkeleton label={T.loading} rows={4} rowClass="h-28" />}
      {(load.status === "error" || load.status === "forbidden" || load.status === "missing") && <LoadFailure message={T.loadError} retryLabel={T.retry} onRetry={load.reload} />}

      {board && board.unverified > 0 && (
        <p role="status" className="rounded-tile bg-amber-soft px-4 py-2.5 text-sm font-medium text-amber-deep">
          {T.unverified(board.unverified)}
        </p>
      )}

      {board && items.length === 0 && (
        <div className="flex flex-col items-center rounded-slot border-2 border-dashed border-line bg-shell px-6 py-12 text-center" data-testid="empty">
          <span aria-hidden="true" className="mb-4 size-10 rounded-full border-4 border-marigold" />
          <p className="font-display text-lg font-semibold">{T.empty[tab].title}</p>
          <p className="mt-1.5 max-w-[48ch] text-sm text-ink-soft">{T.empty[tab].message}</p>
        </div>
      )}

      {board && items.length > 0 && (
        <div className="overflow-hidden rounded-slot ring-1 ring-line">
          <ul aria-label={T.tabs[tab]}>
            {items.map((item) => (
              <FulfilmentCard key={item.order.code} item={item} tab={tab} nowMs={board.asOf} staff={staff} busyCode={busyCode} onAction={onAction} />
            ))}
          </ul>
        </div>
      )}

      {(dialog?.kind === "handover" || dialog?.kind === "edit") && (
        <ShippingFormDialog
          mode={dialog.kind}
          order={dialog.order}
          onClose={() => setDialog(null)}
          onRefused={load.reload}
          onDone={(saved, changed) => {
            load.reload();
            if (dialog.kind === "handover") say(T.toast.handed(saved.code), T.toast.handedDetail);
            else say(changed ? T.toast.edited(saved.code) : T.toast.editedNone);
          }}
        />
      )}
      {dialog?.kind === "complete" && (
        <CompleteDialog
          order={dialog.order}
          onClose={() => setDialog(null)}
          onRefused={load.reload}
          onDone={(done, collected) => {
            load.reload();
            say(T.toast.completed(done.code), collected ? `${T.toast.completedCod} (${formatVnd(done.payment.amount)})` : undefined);
          }}
        />
      )}
      <Toast toast={toast} onClose={closeToast} />
    </div>
  );
}
