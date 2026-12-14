"use client";

import { useState } from "react";
import { STAFF_ADMIN, STAFF_ROLE_LABEL } from "@/lib/labels/admin";
import type { Staff, StaffRole } from "@/lib/models/staff";
import { RoleDialog } from "./AccountDialogs";

const T = STAFF_ADMIN.role;
const ROLES: StaffRole[] = ["STAFF", "ADMIN"];

/** The role switch. Choosing the other role asks for confirmation first (it resets or locks the permissions) and the adapter decides. */
export function RoleCard({ staff, canManage, isSelf, onChanged }: { staff: Staff; canManage: boolean; isSelf: boolean; onChanged: (staff: Staff) => void }) {
  const [target, setTarget] = useState<StaffRole | null>(null);
  const locked = !canManage || isSelf;
  return (
    <section aria-labelledby="role-title" className="rounded-slot bg-shell p-4 ring-1 ring-line md:p-5">
      <h2 id="role-title" className="font-display text-lg font-bold">
        {T.title}
      </h2>
      <div role="radiogroup" aria-label={T.group} className="mt-3 grid gap-2">
        {ROLES.map((role) => {
          const on = staff.role === role;
          return (
            <label
              key={role}
              className={`flex items-start gap-3 rounded-tile border-2 p-3 has-[:focus-visible]:outline has-[:focus-visible]:outline-[3px] has-[:focus-visible]:outline-lagoon ${on ? "border-lagoon bg-lagoon-soft/50" : "border-line"} ${locked ? "cursor-not-allowed" : "cursor-pointer hover:border-lagoon"}`}
            >
              <input type="radio" name="staff-role" value={role} checked={on} disabled={locked} onChange={() => setTarget(role)} className="mt-0.5 size-5 shrink-0 accent-lagoon" />
              <span>
                <span className="block text-sm font-semibold">{STAFF_ROLE_LABEL[role]}</span>
                <span className="mt-0.5 block text-xs leading-5 text-ink-soft">{T[role].note}</span>
              </span>
            </label>
          );
        })}
      </div>
      {isSelf && <p className="mt-2 text-sm font-medium text-slate-deep">{T.selfLocked}</p>}
      {target && target !== staff.role && <RoleDialog staff={staff} to={target} onClose={() => setTarget(null)} onDone={onChanged} />}
    </section>
  );
}
