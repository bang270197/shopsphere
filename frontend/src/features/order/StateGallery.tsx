"use client";

import { FIXTURE_STATES, FIXTURE_NOW, ORDER_FIXTURES } from "@/lib/mock/order-fixtures";
import { formatDateTime } from "@/lib/format";
import { PAYMENT_METHOD_LABEL } from "@/lib/labels/vi";
import { OrderStateBanner } from "./OrderStateBanner";
import { OrderStateExtras } from "./OrderStateExtras";
import { orderStateViewModel } from "./orderStateViewModel";
import { OrderStatusCard, PaymentStatusCard } from "./StatusCards";

/**
 * Dev-only review page: every designed order state for COD and Mock Payment, drawn from deterministic
 * fixtures against a fixed clock, with the same components the real order page uses.
 */
export function StateGallery() {
  return (
    <div className="mx-auto max-w-5xl px-3 pb-16 pt-6 md:px-8">
      <header>
        <h1 className="font-display text-3xl font-bold tracking-tight">Thư viện trạng thái đơn hàng</h1>
        <p className="mt-2 max-w-[70ch] text-sm leading-6 text-ink-soft">
          Trang chỉ dùng khi phát triển, không có trong bản chạy thật. Mười trạng thái bên dưới dùng dữ liệu cố định, tính tại {formatDateTime(new Date(FIXTURE_NOW).toISOString())}; mỗi trạng thái có đủ hai thẻ riêng cho trạng thái đơn hàng và trạng thái thanh toán.
        </p>
        <nav aria-label="Các trạng thái" className="mt-4 flex flex-wrap gap-2">
          {FIXTURE_STATES.map((s) => (
            <a key={s.state} href={`#trang-thai-${s.number}`} className="rounded-full border border-line bg-shell px-3 py-1.5 text-sm font-medium hover:bg-lagoon-soft">
              {s.number}. {s.title}
            </a>
          ))}
        </nav>
      </header>

      {FIXTURE_STATES.map((s) => (
        <section key={s.state} id={`trang-thai-${s.number}`} aria-labelledby={`trang-thai-${s.number}-heading`} className="mt-12 scroll-mt-28">
          <h2 id={`trang-thai-${s.number}-heading`} className="font-display text-2xl font-bold tracking-tight">
            {s.number}. {s.title}
          </h2>
          <div className="mt-4 space-y-10">
            {ORDER_FIXTURES.filter((f) => f.state === s.state).map((f) => {
              const model = orderStateViewModel(f.order, FIXTURE_NOW);
              return (
                <article key={f.id} data-fixture={f.id} className="space-y-4">
                  <p className="text-sm">
                    <span className="rounded-full bg-ink px-2.5 py-1 text-xs font-semibold text-shell">{PAYMENT_METHOD_LABEL[f.order.payment.method]}</span>
                    <span className="ml-2 text-ink-soft">{f.caption}</span>
                  </p>
                  <OrderStateBanner model={model} code={f.order.code} headingAs="h3" />
                  <OrderStateExtras model={model} />
                  <div className="grid gap-4 md:grid-cols-2">
                    <OrderStatusCard order={f.order} />
                    <PaymentStatusCard order={f.order} notes={model.paymentNotes} />
                  </div>
                </article>
              );
            })}
          </div>
        </section>
      ))}
    </div>
  );
}
