"use client";

import { useRef, useState } from "react";
import { Dialog } from "@/components/Dialog";
import { cancelOrder, isCommerceError } from "@/lib/api";
import { formatVnd } from "@/lib/format";
import type { IllegalTransitionDetails, Order } from "@/lib/models/order";

/** The reasons the Owner listed; none is required. */
export const CANCEL_REASONS = ["Đổi ý", "Đặt nhầm sản phẩm", "Tìm được giá tốt hơn", "Lý do khác"] as const;
const OTHER = "Lý do khác";
const OTHER_MAX = 200;

export const CANCEL_TOO_LATE_MESSAGE = "Đơn hàng đã chuyển sang bước xử lý nên không thể hủy.";
export const CANCEL_LAPSED_MESSAGE = "Thời gian giữ hàng đã kết thúc nên đơn hàng đã hết hạn và không thể hủy.";

/** The reason as stored: the chosen label, plus the free text for "Lý do khác". Empty when the customer gave none. */
export function cancelReasonText(choice: string | null, other: string): string | undefined {
  if (!choice) return undefined;
  const text = other.trim().slice(0, OTHER_MAX);
  return choice === OTHER && text ? `${OTHER}: ${text}` : choice;
}

interface Props {
  order: Order;
  open: boolean;
  onClose: () => void;
  /** The order was cancelled (the cancelled order as the adapter returned it). */
  onCancelled: (order: Order) => void;
  /** The adapter refused because the order moved on: the page re-reads it. */
  onRefused: () => void;
}

interface FormProps extends Omit<Props, "open"> {
  keep: React.RefObject<HTMLButtonElement | null>;
}

function CancelForm({ order, onClose, onCancelled, onRefused, keep }: FormProps) {
  const [choice, setChoice] = useState<string | null>(null);
  const [other, setOther] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [refused, setRefused] = useState(false);
  const paid = order.payment.status === "SUCCEEDED";

  async function confirm() {
    setBusy(true);
    setError(null);
    try {
      const cancelled = await cancelOrder(order.code, cancelReasonText(choice, other));
      onClose();
      onCancelled(cancelled);
    } catch (e) {
      if (isCommerceError(e, "ILLEGAL_TRANSITION")) {
        const from = (e.details as IllegalTransitionDetails | undefined)?.from;
        setError(from === "EXPIRED" ? CANCEL_LAPSED_MESSAGE : CANCEL_TOO_LATE_MESSAGE);
        setRefused(true);
        onRefused();
      } else {
        setError("Không thể hủy đơn hàng lúc này. Vui lòng thử lại.");
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      {!refused && (
        <>
          <p className="text-sm leading-6">
            Đơn hàng <span className="font-semibold">{order.code}</span> sẽ bị hủy và hàng đang giữ cho bạn được nhả về kho.
            {paid && ` Số tiền đã thanh toán (${formatVnd(order.payment.amount)}) sẽ được hoàn lại (mô phỏng).`}
          </p>
          <fieldset className="mt-4">
            <legend className="text-sm font-semibold">
              Lý do hủy <span className="font-normal text-ink-soft">(không bắt buộc)</span>
            </legend>
            <div className="mt-2 grid gap-2 sm:grid-cols-2">
              {CANCEL_REASONS.map((reason) => (
                <label
                  key={reason}
                  className={`flex min-h-11 cursor-pointer items-center gap-2.5 rounded-tile border-2 px-3 text-sm font-medium has-[:focus-visible]:outline has-[:focus-visible]:outline-[3px] has-[:focus-visible]:outline-lagoon ${choice === reason ? "border-lagoon bg-lagoon-soft text-lagoon-deep" : "border-line hover:border-lagoon"}`}
                >
                  <input type="radio" name="cancel-reason" value={reason} checked={choice === reason} onChange={() => setChoice(reason)} className="size-4 accent-lagoon" />
                  {reason}
                </label>
              ))}
            </div>
            {choice === OTHER && (
              <div className="mt-3">
                <label htmlFor="cancel-reason-other" className="text-sm text-ink-soft">
                  Bạn có thể cho chúng tôi biết thêm
                </label>
                <textarea
                  id="cancel-reason-other"
                  value={other}
                  onChange={(e) => setOther(e.target.value)}
                  maxLength={OTHER_MAX}
                  rows={3}
                  className="mt-1 block w-full rounded-tile border-2 border-line bg-shell px-3 py-2 text-sm focus:border-lagoon"
                />
              </div>
            )}
          </fieldset>
        </>
      )}
      {error && (
        <p role="alert" className="mt-3 rounded-tile bg-sale-soft px-3 py-2 text-sm text-sale-deep">
          {error}
        </p>
      )}
      <div className="mt-5 flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
        <button ref={keep} type="button" onClick={onClose} className="min-h-11 rounded-tile border-2 border-line bg-shell px-5 text-sm font-semibold hover:bg-mist">
          {refused ? "Đóng" : "Giữ đơn hàng"}
        </button>
        {!refused && (
          <button type="button" onClick={confirm} disabled={busy} className="min-h-11 rounded-tile bg-sale px-5 text-sm font-semibold text-shell hover:bg-sale-deep disabled:opacity-60">
            Hủy đơn hàng
          </button>
        )}
      </div>
    </>
  );
}

/**
 * Confirms a customer cancel: says what happens (hold released; a paid order is refunded, simulated), takes an optional
 * reason and calls the adapter, which owns the rule. A refusal (staff moved the order on in the meantime) is explained
 * and the page re-reads the order.
 */
export function CancelOrderDialog({ open, onClose, ...rest }: Props) {
  const keep = useRef<HTMLButtonElement>(null);
  return (
    <Dialog open={open} onClose={onClose} title="Hủy đơn hàng này?" initialFocus={keep}>
      <CancelForm {...rest} onClose={onClose} keep={keep} />
    </Dialog>
  );
}
