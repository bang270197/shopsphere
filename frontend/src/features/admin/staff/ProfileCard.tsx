"use client";

import { useState } from "react";
import { updateStaffProfile } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import { STAFF_ADMIN } from "@/lib/labels/admin";
import type { Staff } from "@/lib/models/staff";
import { profileFieldErrors, staffErrorMessage } from "./staffErrors";

const T = STAFF_ADMIN.account;
const input = "mt-1 block min-h-10 w-full rounded-tile border-2 border-line bg-shell px-3 text-sm focus:border-lagoon aria-[invalid=true]:border-sale";

function Row({ label, children, testId }: { label: string; children: React.ReactNode; testId?: string }) {
  return (
    <div className="py-2.5">
      <dt className="text-xs text-ink-soft">{label}</dt>
      <dd className="mt-0.5 min-w-0 break-words text-sm font-medium" data-testid={testId}>
        {children}
      </dd>
    </div>
  );
}

/** The account information: a read view, and for staff managers an inline form for name and phone (the email is the sign-in identity). */
export function ProfileCard({ staff, canManage, onSaved }: { staff: Staff; canManage: boolean; onSaved: (staff: Staff) => void }) {
  const [editing, setEditing] = useState(false);
  const [name, setName] = useState(staff.name);
  const [phone, setPhone] = useState(staff.phone);
  const [fields, setFields] = useState<{ name?: string; phone?: string }>({});
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  function open() {
    setName(staff.name);
    setPhone(staff.phone);
    setFields({});
    setError(null);
    setEditing(true);
  }

  async function save(event: React.FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    setFields({});
    try {
      const updated = await updateStaffProfile(staff.id, { name, phone });
      setEditing(false);
      onSaved(updated);
    } catch (e) {
      const found = profileFieldErrors(e);
      setFields(found);
      if (Object.keys(found).length === 0) setError(staffErrorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section aria-labelledby="profile-title" className="rounded-slot bg-shell p-4 ring-1 ring-line md:p-5">
      <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-2">
        <h2 id="profile-title" className="font-display text-lg font-bold">
          {T.title}
        </h2>
        {canManage && !editing && (
          <button type="button" onClick={open} className="min-h-9 whitespace-nowrap rounded-tile border-2 border-line px-3 text-sm font-semibold hover:bg-mist">
            {T.edit}
          </button>
        )}
      </div>

      {!editing ? (
        <dl className="mt-2 divide-y divide-line">
          <Row label={T.name} testId="profile-name">
            {staff.name}
          </Row>
          <Row label={T.email} testId="profile-email">
            {staff.email}
          </Row>
          <Row label={T.phone} testId="profile-phone">
            {staff.phone}
          </Row>
          <Row label={T.createdAt}>
            <time dateTime={staff.createdAt}>{formatDateTime(staff.createdAt)}</time>
          </Row>
          <Row label={T.lastLogin}>{staff.lastLoginAt ? <time dateTime={staff.lastLoginAt}>{formatDateTime(staff.lastLoginAt)}</time> : STAFF_ADMIN.neverSignedIn}</Row>
        </dl>
      ) : (
        <form onSubmit={(e) => void save(e)} noValidate className="mt-3 space-y-3">
          <div>
            <label htmlFor="staff-name" className="text-sm font-semibold">
              {T.name}
            </label>
            <input id="staff-name" value={name} onChange={(e) => setName(e.target.value)} autoComplete="off" aria-invalid={fields.name ? true : undefined} aria-describedby={fields.name ? "staff-name-error" : undefined} className={input} />
            {fields.name && (
              <p id="staff-name-error" role="alert" className="mt-1 text-sm font-medium text-sale-deep">
                {fields.name}
              </p>
            )}
          </div>
          <div>
            <label htmlFor="staff-email" className="text-sm font-semibold">
              {T.email}
            </label>
            <input id="staff-email" value={staff.email} readOnly aria-describedby="staff-email-note" className={`${input} bg-mist text-ink-soft`} />
            <p id="staff-email-note" className="mt-1 text-xs text-ink-soft">
              {T.emailNote}
            </p>
          </div>
          <div>
            <label htmlFor="staff-phone" className="text-sm font-semibold">
              {T.phone}
            </label>
            <input id="staff-phone" value={phone} onChange={(e) => setPhone(e.target.value)} inputMode="tel" autoComplete="off" aria-invalid={fields.phone ? true : undefined} aria-describedby={fields.phone ? "staff-phone-error" : undefined} className={input} />
            {fields.phone && (
              <p id="staff-phone-error" role="alert" className="mt-1 text-sm font-medium text-sale-deep">
                {fields.phone}
              </p>
            )}
          </div>
          {error && (
            <p role="alert" className="rounded-tile bg-sale-soft px-3 py-2 text-sm font-medium text-sale-deep">
              {error}
            </p>
          )}
          <div className="flex flex-wrap justify-end gap-2">
            <button type="button" onClick={() => setEditing(false)} className="min-h-10 rounded-tile border-2 border-line px-4 text-sm font-semibold hover:bg-mist">
              {T.cancel}
            </button>
            <button type="submit" disabled={busy} className="min-h-10 rounded-tile bg-lagoon px-5 text-sm font-semibold text-shell hover:bg-lagoon-deep disabled:opacity-60">
              {busy ? T.saving : T.save}
            </button>
          </div>
        </form>
      )}
    </section>
  );
}
