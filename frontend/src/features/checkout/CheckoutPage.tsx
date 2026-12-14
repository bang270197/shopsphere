"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useMemo, useRef, useState } from "react";
import { Breadcrumb } from "@/components/Breadcrumb";
import { useHydrated } from "@/components/useHydrated";
import { useCart } from "@/features/cart/useCart";
import { useAddressBook, useSession } from "@/features/identity/useSession";
import { isCommerceError, placeOrder, quoteOrder } from "@/lib/api";
import { formatVnd } from "@/lib/format";
import { PAYMENT_METHOD_LABEL } from "@/lib/labels/vi";
import type { OrderLineInput, OutOfStockDetails, PaymentMethod, PriceChangedDetails, Quote, StockShortage } from "@/lib/models/order";
import { AddressSection } from "./AddressSection";
import { CheckoutSkeleton } from "./CheckoutSkeleton";
import { checkoutRedirect } from "./guards";
import { ItemsSection } from "./ItemsSection";
import { PaymentSection } from "./PaymentSection";
import { SectionCard } from "./SectionCard";
import { MobileBar, SummaryPanel } from "./SummaryPanel";

type Notice =
  | { kind: "price"; previousTotal: number }
  | { kind: "stock"; lines: StockShortage[] }
  | { kind: "error"; message: string };

function newKey(): string {
  return globalThis.crypto?.randomUUID?.() ?? `k${Date.now()}${Math.random().toString(36).slice(2)}`;
}

/** Only identity and quantity leave the browser: never a price, name or total. */
function toOrderLines(lines: ReturnType<typeof useCart>["lines"]): OrderLineInput[] {
  return lines
    .filter((l) => !l.issue)
    .map((l) => ({ productId: l.ref.productId, ...(l.ref.variantSku ? { variantSku: l.ref.variantSku } : {}), quantity: l.quantity }));
}

/** /thanh-toan: address, read-only items, payment method and confirmation, with the system's quote beside them. */
export function CheckoutPage() {
  const router = useRouter();
  const hydrated = useHydrated();
  const { user } = useSession();
  const cart = useCart();
  const addresses = useAddressBook();

  // "default": follow the default address. "none": the chosen address was deleted, the customer must choose again.
  const [choice, setChoice] = useState<string>("default");
  const [method, setMethod] = useState<PaymentMethod>("COD");
  const [quote, setQuote] = useState<Quote | null>(null);
  const [notice, setNotice] = useState<Notice | null>(null);
  const [placing, setPlacing] = useState(false);
  const [placed, setPlaced] = useState(false);
  const [idempotencyKey] = useState(newKey);
  const noticeRef = useRef<HTMLDivElement>(null);

  const selected = choice === "default" ? (addresses.find((a) => a.isDefault) ?? addresses[0]) : choice === "none" ? undefined : addresses.find((a) => a.id === choice);

  const linesKey = JSON.stringify(toOrderLines(cart.lines));
  const cartReady = cart.status === "ready";

  const redirect = checkoutRedirect({
    ready: hydrated,
    signedIn: user !== null,
    cartReady,
    lineCount: cart.lines.length,
    canCheckout: cart.summary.canCheckout,
    placed,
  });
  useEffect(() => {
    if (redirect) router.replace(redirect);
  }, [redirect, router]);

  // The system prices the basket: only product, variant and quantity are sent.
  useEffect(() => {
    if (!cartReady || !user || linesKey === "[]") return;
    let cancelled = false;
    quoteOrder({ lines: JSON.parse(linesKey) as OrderLineInput[] }).then(
      (q) => {
        if (cancelled) return;
        setQuote(q);
      },
      (error: unknown) => {
        if (cancelled) return;
        if (isCommerceError(error, "OUT_OF_STOCK")) setNotice({ kind: "stock", lines: (error.details as OutOfStockDetails).lines });
        else setNotice({ kind: "error", message: "Không thể tính giá đơn hàng lúc này. Vui lòng quay lại giỏ hàng và thử lại." });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [cartReady, user, linesKey]);

  useEffect(() => {
    if (notice) noticeRef.current?.focus();
  }, [notice]);

  const priceAck = notice?.kind === "price";
  const blockedReason = !selected ? "Chọn địa chỉ giao hàng để đặt hàng." : !quote ? "Đang tính giá đơn hàng…" : null;
  const confirmLabel = priceAck ? "Xác nhận giá mới và đặt hàng" : "Đặt hàng";

  async function confirm() {
    if (!selected || !quote || placing) return;
    setPlacing(true);
    setNotice(null);
    try {
      const order = await placeOrder({
        lines: JSON.parse(linesKey) as OrderLineInput[],
        addressId: selected.id,
        paymentMethod: method,
        quoteToken: quote.quoteToken,
        idempotencyKey,
      });
      // The cart is kept: the ordered lines leave it only once the inventory check accepts the order (see useOrder).
      setPlaced(true);
      router.push(`/don-hang/${order.code}`);
    } catch (error) {
      setPlacing(false);
      if (isCommerceError(error, "PRICE_CHANGED")) {
        const fresh = (error.details as PriceChangedDetails).quote;
        setNotice({ kind: "price", previousTotal: quote.total });
        setQuote(fresh);
      } else if (isCommerceError(error, "OUT_OF_STOCK")) {
        setNotice({ kind: "stock", lines: (error.details as OutOfStockDetails).lines });
      } else if (isCommerceError(error, "UNAUTHENTICATED")) {
        setNotice({ kind: "error", message: "Phiên đăng nhập đã hết. Vui lòng đăng nhập lại." });
      } else if (isCommerceError(error, "INVALID_ADDRESS")) {
        setNotice({ kind: "error", message: "Địa chỉ giao hàng không còn hợp lệ. Vui lòng chọn lại." });
        setChoice("none");
      } else {
        setNotice({ kind: "error", message: "Không thể đặt hàng lúc này. Vui lòng thử lại." });
      }
    }
  }

  const loading = !hydrated || !user || !cartReady || redirect !== null || linesKey === "[]";
  const summaryLine = useMemo(
    () => (selected ? `Giao đến ${selected.recipient}, ${selected.street}, ${selected.ward}, ${selected.district}, ${selected.province}` : null),
    [selected],
  );

  return (
    <div className="mx-auto max-w-7xl px-3 pb-0 pt-4 md:px-8 lg:pb-12">
      <Breadcrumb items={[{ label: "Trang chủ", href: "/" }, { label: "Giỏ hàng", href: "/gio-hang" }, { label: "Thanh toán" }]} />
      <h1 className="mt-3 font-display text-2xl font-bold tracking-tight md:text-3xl">Thanh toán</h1>

      <div className="mt-4">
        {loading ? (
          <CheckoutSkeleton />
        ) : (
          <>
            <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_22rem]">
              <div className="space-y-5">
                <AddressSection
                  addresses={addresses}
                  selectedId={selected?.id}
                  onSelect={setChoice}
                  onDeleted={(id) => {
                    if (selected?.id === id) setChoice("none");
                  }}
                />
                <ItemsSection quote={quote} />
                <PaymentSection value={method} onChange={setMethod} />
                <SectionCard number={4} id="checkout-confirm" title="Xác nhận đơn hàng">
                  <div ref={noticeRef} tabIndex={-1} className="outline-none">
                    {notice && <NoticeBox notice={notice} total={quote?.total} />}
                  </div>
                  <dl className="space-y-1.5 text-sm">
                    <div className="flex gap-2">
                      <dt className="shrink-0 text-ink-soft">Địa chỉ:</dt>
                      <dd>{summaryLine ?? <span className="text-ink-soft">Chưa chọn địa chỉ giao hàng</span>}</dd>
                    </div>
                    <div className="flex gap-2">
                      <dt className="shrink-0 text-ink-soft">Thanh toán:</dt>
                      <dd>{PAYMENT_METHOD_LABEL[method]}</dd>
                    </div>
                  </dl>
                  <div className="mt-4 hidden items-center justify-between gap-4 border-t border-line pt-4 lg:flex">
                    <div>
                      <p className="text-sm text-ink-soft">Tổng cộng</p>
                      <p data-testid="confirm-total" className="font-display text-2xl font-bold leading-tight">
                        {quote ? formatVnd(quote.total) : "…"}
                      </p>
                    </div>
                    <button
                      type="button"
                      disabled={blockedReason !== null || placing}
                      aria-describedby={blockedReason ? "checkout-blocked" : undefined}
                      onClick={confirm}
                      className="grid min-h-12 min-w-48 place-items-center rounded-tile bg-lagoon px-8 text-base font-semibold text-shell hover:bg-lagoon-deep disabled:cursor-not-allowed disabled:bg-line disabled:text-ink-soft"
                    >
                      {placing ? "Đang đặt hàng…" : confirmLabel}
                    </button>
                  </div>
                  {blockedReason && (
                    <p id="checkout-blocked" className="mt-2 text-sm font-medium text-amber-deep lg:text-right">
                      {blockedReason}
                    </p>
                  )}
                  <p className="mt-3 text-xs text-ink-soft lg:hidden">Kiểm tra lại thông tin rồi bấm &quot;{confirmLabel}&quot; ở thanh phía dưới.</p>
                </SectionCard>
              </div>
              <div className="lg:sticky lg:top-28">
                <SummaryPanel quote={quote} />
              </div>
            </div>
            <MobileBar quote={quote} label={confirmLabel} disabled={blockedReason !== null || placing} busy={placing} onConfirm={confirm} describedBy={blockedReason ? "checkout-blocked" : undefined} />
          </>
        )}
      </div>
    </div>
  );
}

function NoticeBox({ notice, total }: { notice: Notice; total?: number }) {
  const box = "mb-4 rounded-tile px-4 py-3 text-sm leading-6";
  if (notice.kind === "price") {
    return (
      <div role="alert" className={`${box} bg-amber-soft text-amber-deep`}>
        <p className="font-semibold">Giá đã thay đổi</p>
        <p>
          Tổng tiền đơn hàng đã đổi từ {formatVnd(notice.previousTotal)} thành {total !== undefined ? formatVnd(total) : "mức mới"}. Hãy xem lại các sản phẩm ở trên và bấm &quot;Xác nhận giá mới và đặt hàng&quot; nếu bạn đồng ý.
        </p>
      </div>
    );
  }
  if (notice.kind === "stock") {
    return (
      <div role="alert" className={`${box} bg-sale-soft text-sale-deep`}>
        <p className="font-semibold">Một số sản phẩm không đủ số lượng</p>
        <ul className="mt-1 list-disc pl-5">
          {notice.lines.map((l) => (
            <li key={`${l.productId}${l.variantSku ?? ""}`}>
              {l.name}: bạn chọn {l.requested}, hiện chỉ còn {l.available}.
            </li>
          ))}
        </ul>
        <Link href="/gio-hang" className="mt-2 inline-block font-semibold underline">
          Quay lại giỏ hàng để điều chỉnh
        </Link>
      </div>
    );
  }
  return (
    <div role="alert" className={`${box} bg-sale-soft text-sale-deep`}>
      {notice.message}
    </div>
  );
}
