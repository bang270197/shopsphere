"use client";

import { useRef, useState, type ReactNode } from "react";
import { Dialog } from "@/components/Dialog";
import { setStaffActive, setStaffRole } from "@/lib/api";
import { STAFF_ADMIN, STAFF_ROLE_LABEL } from "@/lib/labels/admin";
import type { Staff, StaffRole } from "@/lib/models/staff";
import { staffErrorMessage } from "./staffErrors";

interface ShellProps {
  title: string;
  confirmLabel: string;
  busyLabel: string;
  keepLabel: string;
  danger?: boolean;
  onClose: () => void;
  /** Runs the change; resolves with the updated account, rejects with the adapter's error. */
  run: () => Promise<Staff>;
  onDone: (staff: Staff) => void;
  children: ReactNode;
}

/** A confirmation dialog: says what will happen, runs the adapter call and, when the adapter refuses (a safety rule, a stale screen), shows why and stays open. */
function ConfirmShell({ title, confirmLabel, busyLabel, keepLabel, danger, onClose, run, onDone, children }: ShellProps) {
  const keep = useRef<HTMLButtonElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function confirm() {
    setBusy(true);
    setError(null);
    try {
      const updated = await run();
      onClose();
      onDone(updated);
    } catch (e) {
      setError(staffErrorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} title={title} initialFocus={keep}>
      <div className="space-y-2 text-sm leading-6">{children}</div>
      {error && (
        <p role="alert" className="mt-3 rounded-tile bg-sale-soft px-3 py-2 text-sm font-medium text-sale-deep">
          {error}
        </p>
      )}
      <div className="mt-5 flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
        <button ref={keep} type="button" onClick={onClose} className="min-h-11 rounded-tile border-2 border-line bg-shell px-5 text-sm font-semibold hover:bg-mist">
          {keepLabel}
        </button>
        <button
          type="button"
          onClick={() => void confirm()}
          disabled={busy}
          className={`min-h-11 rounded-tile px-5 text-sm font-semibold text-shell disabled:opacity-60 ${danger ? "bg-sale hover:bg-sale-deep" : "bg-lagoon hover:bg-lagoon-deep"}`}
        >
          {busy ? busyLabel : confirmLabel}
        </button>
      </div>
    </Dialog>
  );
}

export function RoleDialog({ staff, to, onClose, onDone }: { staff: Staff; to: StaffRole; onClose: () => void; onDone: (staff: Staff) => void }) {
  const T = STAFF_ADMIN.role;
  return (
    <ConfirmShell
      title={to === "ADMIN" ? T.confirmAdmin(staff.name) : T.confirmStaff(staff.name)}
      confirmLabel={T.confirm}
      busyLabel={T.busy}
      keepLabel={T.keep}
      onClose={onClose}
      run={() => setStaffRole(staff.id, to)}
      onDone={onDone}
    >
      <p>
        {T.change(STAFF_ROLE_LABEL[staff.role], STAFF_ROLE_LABEL[to])} {to === "ADMIN" ? T.toAdminEffect : T.toStaffEffect}
      </p>
      <p className="text-ink-soft">{T.takesEffect}</p>
    </ConfirmShell>
  );
}

export function StatusDialog({ staff, activate, onClose, onDone }: { staff: Staff; activate: boolean; onClose: () => void; onDone: (staff: Staff) => void }) {
  const T = STAFF_ADMIN.statusChange;
  return (
    <ConfirmShell
      title={activate ? T.confirmActivate(staff.name) : T.confirmDeactivate(staff.name)}
      confirmLabel={activate ? T.confirmActivateBtn : T.confirmDeactivateBtn}
      busyLabel={T.busy}
      keepLabel={T.keep}
      danger={!activate}
      onClose={onClose}
      run={() => setStaffActive(staff.id, activate)}
      onDone={onDone}
    >
      <p>{activate ? T.activateEffect : T.deactivateEffect}</p>
    </ConfirmShell>
  );
}
