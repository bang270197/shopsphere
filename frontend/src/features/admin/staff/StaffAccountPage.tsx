"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useCallback, useRef, useState } from "react";
import { Toast, type ToastData } from "@/components/Toast";
import { STAFF_ADMIN, STAFF_ROLE_LABEL } from "@/lib/labels/admin";
import { can } from "@/lib/permissions";
import { RoleBadge } from "../AdminFrame";
import { ListSkeleton, LoadFailure } from "../shared/LoadStates";
import { useStaff } from "../useStaff";
import { StatusDialog } from "./AccountDialogs";
import { ChangeHistory } from "./ChangeHistory";
import { PermissionEditor } from "./PermissionEditor";
import { ProfileCard } from "./ProfileCard";
import { RoleCard } from "./RoleCard";
import { ActiveBadge } from "./StaffBadges";
import { staffListHrefFromParam } from "./staffUrl";
import { useStaffAccount } from "./useStaffAdmin";

const T = STAFF_ADMIN;

function Missing({ listHref }: { listHref: string }) {
  return (
    <section className="mx-auto max-w-xl rounded-tile bg-shell p-8 text-center ring-1 ring-line">
      <h1 className="font-display text-xl font-bold">{T.notFound.title}</h1>
      <p className="mx-auto mt-2 max-w-[46ch] text-sm leading-6 text-ink-soft">{T.notFound.body}</p>
      <Link href={listHref} className="mt-5 inline-flex min-h-10 items-center rounded-tile bg-lagoon px-5 text-sm font-semibold text-shell hover:bg-lagoon-deep">
        {T.notFound.back}
      </Link>
    </section>
  );
}

/**
 * /admin/nhan-vien/[id]: one account: profile, role, permissions by function, activation and the change history. Reading needs
 * `staff.view`; every change needs `staff.manage` and goes through the adapter, which enforces the safety rules.
 */
export function StaffAccountPage({ id }: { id: string }) {
  const { access } = useStaff();
  const me = access.staff;
  const params = useSearchParams();
  const load = useStaffAccount(id);
  const listHref = staffListHrefFromParam(params.get("from"));
  const canManage = can(me, "staff.manage");
  const [statusTarget, setStatusTarget] = useState<boolean | null>(null);
  const [toast, setToast] = useState<ToastData | null>(null);
  const toastId = useRef(0);
  const closeToast = useCallback(() => setToast(null), []);
  const say = (title: string, detail?: string) => {
    toastId.current += 1;
    setToast({ id: toastId.current, title, detail });
  };

  const back = (
    <Link href={listHref} className="inline-flex min-h-9 items-center gap-1.5 text-sm font-semibold text-lagoon hover:underline">
      <span aria-hidden="true">←</span>
      {T.back}
    </Link>
  );

  if (load.status === "loading") return <ListSkeleton label={T.account.loading} rows={4} rowClass="h-24" />;
  if (load.status === "missing") return <Missing listHref={listHref} />;
  if (load.status !== "ready") {
    return (
      <div className="space-y-4">
        {back}
        <LoadFailure message={T.account.loadError} retryLabel={T.retry} onRetry={load.reload} />
      </div>
    );
  }

  const { staff, changes } = load.data;
  const isSelf = me?.id === staff.id;
  const saved = (title: string, detail?: string) => {
    load.reload();
    say(title, detail);
  };

  return (
    <div className="space-y-4">
      {back}
      <header className="flex flex-wrap items-start justify-between gap-x-6 gap-y-3">
        <div className="min-w-0">
          <h1 className="font-display text-2xl font-bold tracking-tight">{staff.name}</h1>
          <p className="mt-0.5 text-sm text-ink-soft">{staff.email}</p>
          <p className="mt-2 flex flex-wrap items-center gap-2">
            <RoleBadge role={staff.role} />
            <ActiveBadge active={staff.active} />
            {isSelf && <span className="rounded-full bg-lagoon-soft px-2.5 py-0.5 text-xs font-semibold text-lagoon-deep">{T.you}</span>}
          </p>
        </div>
        {canManage && !isSelf && (
          <button
            type="button"
            onClick={() => setStatusTarget(!staff.active)}
            className={`min-h-10 whitespace-nowrap rounded-tile px-4 text-sm font-semibold ${staff.active ? "border-2 border-sale bg-shell text-sale-deep hover:bg-sale-soft" : "bg-lagoon text-shell hover:bg-lagoon-deep"}`}
          >
            {staff.active ? T.statusChange.deactivate : T.statusChange.activate}
          </button>
        )}
      </header>

      {isSelf && (
        <p className="rounded-tile bg-slate-soft px-4 py-2.5 text-sm font-medium text-slate-deep" data-testid="self-note">
          {T.account.selfNote}
        </p>
      )}
      {!canManage && (
        <p className="rounded-tile bg-slate-soft px-4 py-2.5 text-sm font-medium text-slate-deep" data-testid="read-only-note">
          {T.readOnly}
        </p>
      )}

      {/* One column on phones; role and account side by side from tablet width; on wide screens the permissions take the left column and role, account and history stack on the right. */}
      <div className="grid items-start gap-4 md:grid-cols-2 xl:grid-cols-[minmax(0,1fr)_23rem] xl:grid-rows-[auto_auto_1fr]">
        <div className="min-w-0 md:col-start-1 md:row-start-1 xl:col-start-2">
          <RoleCard staff={staff} canManage={canManage} isSelf={isSelf} onChanged={(updated) => saved(T.role.done(updated.name, STAFF_ROLE_LABEL[updated.role]), T.permissions.savedDetail)} />
        </div>
        <div className="min-w-0 md:col-start-2 md:row-start-1 xl:row-start-2">
          <ProfileCard staff={staff} canManage={canManage} onSaved={() => saved(T.account.saved)} />
        </div>
        <div className="min-w-0 md:col-span-2 md:row-start-2 xl:col-span-1 xl:col-start-1 xl:row-span-3 xl:row-start-1">
          <PermissionEditor staff={staff} canManage={canManage} isSelf={isSelf} onSaved={() => saved(T.permissions.saved, T.permissions.savedDetail)} />
        </div>
        <div className="min-w-0 md:col-span-2 md:row-start-3 xl:col-span-1 xl:col-start-2 xl:row-start-3">
          <ChangeHistory changes={changes} />
        </div>
      </div>

      {statusTarget !== null && statusTarget !== staff.active && (
        <StatusDialog
          staff={staff}
          activate={statusTarget}
          onClose={() => setStatusTarget(null)}
          onDone={(updated) => saved(updated.active ? T.statusChange.activated(updated.name) : T.statusChange.deactivated(updated.name))}
        />
      )}
      <Toast toast={toast} onClose={closeToast} />
    </div>
  );
}
