const vnd = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 0 });

/** The one VND formatter: `1250000` becomes `1.250.000₫`. Never hand-format prices. */
export function formatVnd(amount: number): string {
  return `${vnd.format(Math.round(amount))}₫`;
}

/** Whole-percent discount between a list price and a sale price. */
export function discountPercent(price: number, salePrice: number): number {
  if (price <= 0 || salePrice >= price) return 0;
  return Math.round((1 - salePrice / price) * 100);
}

/** Compact sold count in Vietnamese style: 980, 1,2k, 15k. */
export function formatSold(count: number): string {
  if (count < 1000) return String(count);
  const thousands = Math.round(count / 100) / 10;
  return `${String(thousands).replace(".", ",")}k`;
}

const dateTime = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  day: "2-digit",
  month: "2-digit",
  year: "numeric",
  hour: "2-digit",
  minute: "2-digit",
  hour12: false,
});

/** ISO timestamp as Vietnamese local time, e.g. `12/12/2026 14:05` (the store's time zone, whatever the browser's). */
export function formatDateTime(iso: string): string {
  const parts = Object.fromEntries(dateTime.formatToParts(new Date(iso)).map((p) => [p.type, p.value]));
  return `${parts.day}/${parts.month}/${parts.year} ${parts.hour}:${parts.minute}`;
}

/** ISO calendar date `2026-12-15` as `15/12/2026`. Pure string work: no time zone can shift the day. */
export function formatIsoDate(isoDate: string): string {
  const [y, m, d] = isoDate.split("-");
  return y && m && d ? `${d}/${m}/${y}` : isoDate;
}

/** Whole minutes left in a countdown as `mm:ss`; never negative. */
export function formatCountdown(ms: number): string {
  const total = Math.max(0, Math.ceil(ms / 1000));
  return `${String(Math.floor(total / 60)).padStart(2, "0")}:${String(total % 60).padStart(2, "0")}`;
}
