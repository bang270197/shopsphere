import { STAFF_ADMIN } from "@/lib/labels/admin";

/** Đang hoạt động / Đã vô hiệu hóa: a dot and the words, never colour alone. */
export function ActiveBadge({ active }: { active: boolean }) {
  return (
    <span className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-semibold ${active ? "bg-green-soft text-green-deep" : "bg-slate-soft text-slate-deep"}`}>
      <span aria-hidden="true" className={`size-2 rounded-full ${active ? "bg-green-deep" : "bg-slate-deep"}`} />
      {active ? STAFF_ADMIN.status.active : STAFF_ADMIN.status.inactive}
    </span>
  );
}
