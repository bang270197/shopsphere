import type { ReactNode } from "react";
import { Breadcrumb } from "@/components/Breadcrumb";

const POINTS = ["Giỏ hàng của bạn luôn được giữ lại", "Địa chỉ giao hàng lưu sẵn, thanh toán nhanh hơn", "Hồ sơ và thông tin nhận hàng ở cùng một nơi"];

/** Frame for sign-in and sign-up: a quiet brand panel beside the form on desktop, the form alone on phones. */
export function AuthShell({ crumb, title, intro, panelTitle, children }: { crumb: string; title: string; intro: string; panelTitle: string; children: ReactNode }) {
  return (
    <div className="mx-auto max-w-7xl px-3 pb-12 pt-4 md:px-8">
      <Breadcrumb items={[{ label: "Trang chủ", href: "/" }, { label: crumb }]} />
      <div className="mt-4 grid overflow-hidden rounded-slot bg-shell ring-1 ring-line md:grid-cols-[minmax(0,5fr)_minmax(0,7fr)]">
        <aside aria-hidden="true" className="relative hidden overflow-hidden bg-lagoon-deep p-8 text-shell md:block lg:p-10">
          <svg viewBox="0 0 200 200" className="pointer-events-none absolute -bottom-16 -right-20 size-80 text-shell/15" fill="none" stroke="currentColor" strokeWidth="1.5">
            <circle cx="100" cy="100" r="95" />
            <ellipse cx="100" cy="100" rx="95" ry="38" transform="rotate(-24 100 100)" />
            <ellipse cx="100" cy="100" rx="95" ry="38" transform="rotate(36 100 100)" />
          </svg>
          <span className="absolute bottom-24 right-24 size-3.5 rounded-full bg-marigold" />
          <p className="font-display text-3xl font-bold leading-tight tracking-tight">{panelTitle}</p>
          <ul className="mt-8 space-y-4 text-sm leading-6 text-shell/90">
            {POINTS.map((point) => (
              <li key={point} className="flex gap-3">
                <span className="mt-1.5 size-2 shrink-0 rounded-full bg-marigold" />
                {point}
              </li>
            ))}
          </ul>
        </aside>
        <div className="p-5 md:p-8 lg:p-10">
          <h1 className="font-display text-2xl font-bold tracking-tight md:text-3xl">{title}</h1>
          <p className="mt-1.5 text-sm text-ink-soft">{intro}</p>
          <div className="mt-6 max-w-md">{children}</div>
        </div>
      </div>
    </div>
  );
}
