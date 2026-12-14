const ITEMS = [
  { title: "Giao hàng toàn quốc", text: "Nhận hàng trong 1 đến 3 ngày" },
  { title: "Thanh toán linh hoạt", text: "COD, chuyển khoản, ví điện tử, thẻ" },
  { title: "Hỗ trợ khách hàng", text: "8:00 đến 22:00, hotline 1900 6868" },
];

export function TrustStrip() {
  return (
    <section aria-label="Cam kết của ShopSphere" className="border-t border-line bg-shell">
      <ul className="mx-auto grid max-w-7xl grid-cols-1 gap-x-4 gap-y-4 px-4 py-6 sm:grid-cols-3 md:px-8">
        {ITEMS.map((item) => (
          <li key={item.title} className="flex items-start gap-3">
            <span aria-hidden="true" className="mt-1 size-3 shrink-0 rounded-full bg-marigold ring-4 ring-marigold-soft" />
            <div>
              <p className="text-sm font-semibold">{item.title}</p>
              <p className="text-xs text-ink-soft">{item.text}</p>
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}
