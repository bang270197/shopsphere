import { PAYMENT_METHOD_LABEL } from "@/lib/labels/vi";
import type { PaymentMethod } from "@/lib/models/order";
import { SectionCard } from "./SectionCard";

const OPTIONS: { method: PaymentMethod; hint: string }[] = [
  { method: "COD", hint: "Trả tiền mặt cho nhân viên giao hàng khi nhận hàng." },
  { method: "MOCK_PAYMENT", hint: "Mô phỏng thanh toán trực tuyến, không phát sinh giao dịch thật. Hàng được giữ cho bạn 15 phút để hoàn tất thanh toán." },
];

export function PaymentSection({ value, onChange }: { value: PaymentMethod; onChange: (method: PaymentMethod) => void }) {
  return (
    <SectionCard number={3} id="checkout-payment" title="Phương thức thanh toán">
      <fieldset>
        <legend className="sr-only">Chọn phương thức thanh toán</legend>
        <div className="grid gap-3 md:grid-cols-2">
          {OPTIONS.map(({ method, hint }) => {
            const selected = value === method;
            return (
              <label key={method} className={`flex cursor-pointer gap-3 rounded-tile border-2 p-3.5 has-[:focus-visible]:outline has-[:focus-visible]:outline-[3px] has-[:focus-visible]:outline-lagoon ${selected ? "border-lagoon bg-lagoon-soft/50" : "border-line hover:border-lagoon"}`}>
                <input type="radio" name="payment-method" value={method} checked={selected} onChange={() => onChange(method)} className="mt-1 size-5 shrink-0 accent-lagoon" />
                <span className="text-sm">
                  <span className="block font-semibold">{PAYMENT_METHOD_LABEL[method]}</span>
                  <span className="mt-1 block text-ink-soft">{hint}</span>
                </span>
              </label>
            );
          })}
        </div>
      </fieldset>
    </SectionCard>
  );
}
