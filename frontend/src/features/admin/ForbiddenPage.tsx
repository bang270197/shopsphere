import Link from "next/link";
import { ADMIN_FORBIDDEN } from "@/lib/labels/admin";
import type { Staff } from "@/lib/models/staff";
import { firstAllowedHref } from "./adminNav";

/** The 403 page: the staff member is signed in but the section needs a permission they do not have. */
export function ForbiddenPage({ staff }: { staff: Staff }) {
  return (
    <section className="mx-auto max-w-xl rounded-tile bg-shell p-8 text-center ring-1 ring-line">
      <span aria-hidden="true" className="mx-auto grid size-12 place-items-center rounded-full bg-sale-soft font-display text-xl font-bold text-sale-deep">
        !
      </span>
      <h1 className="mt-4 font-display text-2xl font-bold tracking-tight">{ADMIN_FORBIDDEN.title}</h1>
      <p className="mx-auto mt-2 max-w-[46ch] text-sm leading-6 text-ink-soft">{ADMIN_FORBIDDEN.body}</p>
      <div className="mt-6 flex flex-wrap justify-center gap-3">
        <Link href={firstAllowedHref(staff)} className="rounded-tile bg-lagoon px-5 py-2.5 text-sm font-semibold text-shell hover:bg-lagoon-deep">
          {ADMIN_FORBIDDEN.toAllowed}
        </Link>
        <Link href="/" className="rounded-tile border border-line px-5 py-2.5 text-sm font-semibold hover:bg-mist">
          {ADMIN_FORBIDDEN.toShop}
        </Link>
      </div>
    </section>
  );
}
