"use client";

import { useId, useState } from "react";
import { setStaffPermissions } from "@/lib/api";
import { PERMISSION_HINT, PERMISSION_LABEL, STAFF_ADMIN } from "@/lib/labels/admin";
import type { Permission, Staff } from "@/lib/models/staff";
import { PERMISSIONS, defaultPermissions, dependentsIn, samePermissions, setPermission, withImplied } from "@/lib/permissions";
import { PERMISSION_GROUPS } from "./permissionGroups";
import { staffErrorMessage } from "./staffErrors";

const T = STAFF_ADMIN.permissions;
const outline = "min-h-10 rounded-tile border-2 border-line bg-shell px-4 text-sm font-semibold hover:bg-mist disabled:opacity-50";

interface CellProps {
  permission: Permission;
  verb: string;
  checked: boolean;
  disabled: boolean;
  /** Why the box cannot be unchecked right now, printed under the hint. */
  reason?: string;
  onChange: (on: boolean) => void;
}

function Cell({ permission, verb, checked, disabled, reason, onChange }: CellProps) {
  const hintId = useId();
  return (
    <label
      className={`flex items-start gap-3 rounded-tile border-2 p-3 has-[:focus-visible]:outline has-[:focus-visible]:outline-[3px] has-[:focus-visible]:outline-lagoon ${checked ? "border-lagoon/60 bg-lagoon-soft/50" : "border-line bg-shell"} ${disabled ? "cursor-not-allowed" : "cursor-pointer hover:border-lagoon"}`}
    >
      <input
        type="checkbox"
        data-permission={permission}
        checked={checked}
        disabled={disabled}
        aria-label={PERMISSION_LABEL[permission]}
        aria-describedby={hintId}
        onChange={(e) => onChange(e.target.checked)}
        className="mt-0.5 size-5 shrink-0 accent-lagoon"
      />
      <span id={hintId} className="min-w-0">
        <span className="block text-sm font-semibold" aria-hidden="true">
          {verb}
        </span>
        <span className="mt-0.5 block text-xs leading-5 text-ink-soft">{PERMISSION_HINT[permission]}</span>
        {reason && <span className="mt-1 block text-xs font-medium text-amber-deep">{reason}</span>}
      </span>
    </label>
  );
}

interface Props {
  staff: Staff;
  /** The signed-in staff member holds `staff.manage`. */
  canManage: boolean;
  /** The account being shown is the signed-in one. */
  isSelf: boolean;
  onSaved: (staff: Staff) => void;
}

/**
 * The permission editor: one row per function with its "view" and "manage" boxes. Boxes edit a draft; Save writes it through the
 * adapter. "Manage" brings its "view" along and a "view" that a held "manage" needs stays on and says why. An Admin's boxes are all
 * on and locked. The adapter has the last word, so a refusal (including a stale screen) is shown, not assumed away.
 */
export function PermissionEditor({ staff, canManage, isSelf, onSaved }: Props) {
  const locked = staff.role === "ADMIN";
  const editable = canManage && !locked;
  const [draft, setDraft] = useState<Permission[]>(staff.permissions);
  const [savedKey, setSavedKey] = useState(staff.permissions.join(","));
  const [error, setError] = useState<string | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  // The account changed underneath (another tab, a role switch): show what is saved.
  if (savedKey !== staff.permissions.join(",")) {
    setSavedKey(staff.permissions.join(","));
    setDraft(staff.permissions);
    setError(null);
  }

  const shown = locked ? [...PERMISSIONS] : draft;
  const dirty = !samePermissions(draft, staff.permissions);
  const change = (permission: Permission, on: boolean) => {
    setDraft((current) => setPermission(current, permission, on));
    setNote(null);
    setError(null);
  };

  async function save() {
    setBusy(true);
    setError(null);
    try {
      const updated = await setStaffPermissions(staff.id, withImplied(draft));
      setNote(null);
      onSaved(updated);
    } catch (e) {
      setError(staffErrorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  function boxFor(permission: Permission, verb: string) {
    const needed = dependentsIn(shown, permission).map((p) => PERMISSION_LABEL[p]);
    const selfLocked = isSelf && permission === "staff.manage" && shown.includes(permission);
    const reason = !editable ? undefined : needed.length > 0 ? T.neededFor(needed.join(", ")) : selfLocked ? T.selfManage : undefined;
    const disabled = !editable || needed.length > 0 || selfLocked;
    return <Cell key={permission} permission={permission} verb={verb} checked={shown.includes(permission)} disabled={disabled} reason={reason} onChange={(on) => change(permission, on)} />;
  }

  return (
    <section aria-labelledby="perm-title" className="rounded-slot bg-shell ring-1 ring-line">
      <header className="border-b border-line px-4 py-3 md:px-5">
        <h2 id="perm-title" className="font-display text-lg font-bold">
          {T.title}
        </h2>
        <p className="mt-0.5 max-w-[70ch] text-sm text-ink-soft">{T.intro}</p>
        {locked && (
          <p className="mt-2 rounded-tile bg-marigold-soft px-3 py-2 text-sm font-medium text-amber-deep" data-testid="admin-locked">
            {T.adminLocked}
          </p>
        )}
        {!canManage && !locked && (
          <p className="mt-2 rounded-tile bg-slate-soft px-3 py-2 text-sm font-medium text-slate-deep" data-testid="permissions-read-only">
            {T.viewOnly}
          </p>
        )}
      </header>

      <div className="hidden grid-cols-[9.5rem_minmax(0,1fr)_minmax(0,1fr)] gap-3 border-b border-line bg-mist/60 px-4 py-2 text-xs font-semibold text-ink-soft lg:grid lg:px-5" aria-hidden="true">
        <span>{T.function}</span>
        <span>{T.viewColumn}</span>
        <span>{T.actionColumn}</span>
      </div>
      <ul>
        {PERMISSION_GROUPS.map((group) => (
          <li key={group.id} role="group" aria-label={group.label} data-group={group.id} className="grid gap-2 border-t border-line px-4 py-3 first:border-t-0 md:grid-cols-2 md:gap-3 md:px-5 lg:grid-cols-[9.5rem_minmax(0,1fr)_minmax(0,1fr)]">
            <p className="pt-1 font-display md:col-span-2 lg:col-span-1 text-base font-semibold">{group.label}</p>
            <div>{group.view && boxFor(group.view, T.viewColumn)}</div>
            <div>{group.manage && boxFor(group.manage, group.manageVerb ?? "Quản lý")}</div>
          </li>
        ))}
      </ul>

      <footer className="flex flex-wrap items-center gap-x-4 gap-y-2 border-t border-line px-4 py-3 md:px-5">
        <p className="mr-auto text-sm text-ink-soft" role="status">
          {locked ? T.summary(PERMISSIONS.length, PERMISSIONS.length) : T.summary(withImplied(draft).length, PERMISSIONS.length)}
          {dirty && <span className="ml-3 font-semibold text-amber-deep">{T.unsaved}</span>}
        </p>
        {editable && (
          <>
            <button
              type="button"
              onClick={() => {
                setDraft(defaultPermissions(staff.role));
                setError(null);
                setNote(T.resetDone);
              }}
              className={outline}
            >
              {T.reset}
            </button>
            {dirty && (
              <button
                type="button"
                onClick={() => {
                  setDraft(staff.permissions);
                  setNote(null);
                  setError(null);
                }}
                className={outline}
              >
                {T.discard}
              </button>
            )}
            <button type="button" onClick={() => void save()} disabled={busy || !dirty} className="min-h-10 rounded-tile bg-lagoon px-5 text-sm font-semibold text-shell hover:bg-lagoon-deep disabled:opacity-50">
              {busy ? T.saving : T.save}
            </button>
          </>
        )}
      </footer>
      {!locked && draft.length === 0 && (
        <p className="mx-4 mb-3 rounded-tile bg-amber-soft px-3 py-2 text-sm font-medium text-amber-deep md:mx-5">{T.none}</p>
      )}
      {note && (
        <p role="status" className="mx-4 mb-3 text-sm text-ink-soft md:mx-5">
          {note}
        </p>
      )}
      {error && (
        <p role="alert" className="mx-4 mb-3 rounded-tile bg-sale-soft px-3 py-2 text-sm font-medium text-sale-deep md:mx-5">
          {error}
        </p>
      )}
    </section>
  );
}
