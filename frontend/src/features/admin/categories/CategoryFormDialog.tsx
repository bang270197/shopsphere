"use client";

import { useEffect, useRef, useState, type FormEvent } from "react";
import { Dialog } from "@/components/Dialog";
import { CategoryIcon } from "@/features/catalog/CategoryIcon";
import { FormAlert, TextField, primaryButton, secondaryButton } from "@/features/identity/FormField";
import { createCategory, updateCategory } from "@/lib/api";
import { ApiError } from "@/lib/api/errors";
import { ART_ICONS, CATEGORY_NAME_MAX, DEFAULT_ICON, DEFAULT_TONE, TONES, cleanName, slugFromName } from "@/lib/api/categoryRules";
import { CATEGORY_ADMIN, ICON_LABEL, TONE_LABEL } from "@/lib/labels/admin";
import type { AdminCategory, AdminSubcategory, CategoryFieldErrors } from "@/lib/models/admin";
import type { ArtIcon, Tone } from "@/lib/models/catalog";
import { TONE_CLASSES } from "@/lib/tones";

const T = CATEGORY_ADMIN.form;

export type CategoryFormMode =
  | { kind: "create" }
  | { kind: "create-child"; parent: AdminCategory }
  /** `parent` is set when the target is a subcategory. */
  | { kind: "edit"; target: AdminCategory | AdminSubcategory; parent?: AdminCategory };

type Fields = CategoryFieldErrors["fields"];

function isTopLevel(mode: CategoryFormMode): boolean {
  return mode.kind === "create" || (mode.kind === "edit" && mode.parent === undefined);
}

function titleOf(mode: CategoryFormMode): string {
  if (mode.kind === "create") return T.titleCreate;
  if (mode.kind === "create-child") return T.titleCreateChild(mode.parent.name);
  return T.titleEdit(mode.target.name);
}

/** The path a category answers on the storefront; a subcategory is a filter of its parent's page. */
function storefrontPath(mode: CategoryFormMode, slug: string): string {
  const shown = slug === "" ? "…" : slug;
  if (mode.kind === "create") return `/danh-muc/${shown}`;
  if (mode.kind === "create-child") return `/danh-muc/${mode.parent.slug}?nhom=${shown}`;
  return mode.parent ? `/danh-muc/${mode.parent.slug}?nhom=${shown}` : `/danh-muc/${shown}`;
}

/** Add or edit a category or subcategory. Rules are the adapter's; this dialog only shows its typed errors per field. */
export function CategoryFormDialog({ mode, onClose, onSaved }: { mode: CategoryFormMode; onClose: () => void; onSaved: (message: string) => void }) {
  const editing = mode.kind === "edit" ? mode.target : undefined;
  const top = isTopLevel(mode);
  const [name, setName] = useState(editing?.name ?? "");
  const [slugText, setSlugText] = useState(editing?.slug ?? "");
  const [slugTouched, setSlugTouched] = useState(editing !== undefined);
  // A top-level target carries tone and icon; a subcategory (it has a parent) does not.
  const editingTop = mode.kind === "edit" && mode.parent === undefined ? (mode.target as AdminCategory) : undefined;
  const [tone, setTone] = useState<Tone>(editingTop?.tone ?? DEFAULT_TONE);
  const [icon, setIcon] = useState<ArtIcon>(editingTop?.icon ?? DEFAULT_ICON);
  const [errors, setErrors] = useState<Fields>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const alertRef = useRef<HTMLDivElement>(null);

  // The dialog's own effect focuses its close button first; this runs after it, so typing can start at once.
  useEffect(() => {
    document.getElementById("category-name")?.focus();
  }, []);

  const slug = slugTouched ? slugText : slugFromName(name);
  const slugChanged = editing !== undefined && slug.trim() !== "" && slug !== editing.slug;
  const oldPath = editing ? storefrontPath(mode, editing.slug) : "";

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (busy) return;
    setBusy(true);
    setErrors({});
    setFormError(null);
    const input = { name, slug, ...(top ? { tone, icon } : {}) };
    try {
      if (mode.kind === "edit") await updateCategory(mode.target.id, input);
      else await createCategory(input, mode.kind === "create-child" ? mode.parent.id : undefined);
      onSaved(editing ? CATEGORY_ADMIN.toast.saved(cleanName(name)) : CATEGORY_ADMIN.toast.created(cleanName(name)));
      onClose();
    } catch (error) {
      setBusy(false);
      const fields = error instanceof ApiError && (error.code === "VALIDATION_FAILED" || error.code === "SLUG_TAKEN") ? (error.details as CategoryFieldErrors | undefined)?.fields : undefined;
      if (fields && Object.keys(fields).length > 0) {
        setErrors(fields);
        requestAnimationFrame(() => document.getElementById(`category-${fields.name ? "name" : "slug"}`)?.focus());
      } else {
        setFormError(error instanceof ApiError && error.code === "VALIDATION_FAILED" ? T.gone : error instanceof ApiError ? error.message : T.unknownError);
        requestAnimationFrame(() => alertRef.current?.focus());
      }
    }
  }

  return (
    <Dialog open onClose={onClose} title={titleOf(mode)}>
      <form onSubmit={(e) => void submit(e)} noValidate className="space-y-4">
        {formError && <FormAlert alertRef={alertRef}>{formError}</FormAlert>}

        <TextField
          id="category-name"
          label={T.name}
          value={name}
          onChange={(e) => setName(e.target.value)}
          error={errors.name}
          hint={<span aria-live="polite">{T.nameCount(cleanName(name).length, CATEGORY_NAME_MAX)}</span>}
          autoComplete="off"
        />

        <div>
          <TextField
            id="category-slug"
            label={T.slug}
            value={slug}
            onChange={(e) => {
              setSlugText(e.target.value);
              setSlugTouched(e.target.value !== "");
            }}
            error={errors.slug}
            hint={T.slugHint}
            autoComplete="off"
            spellCheck={false}
          />
          <p className="mt-1.5 break-all text-xs text-ink-soft">{T.slugPreview(storefrontPath(mode, slug))}</p>
          {slugChanged && (
            <p role="status" className="mt-2 rounded-tile bg-marigold-soft px-3 py-2 text-xs font-medium text-amber-deep">
              {T.slugChangeWarning(oldPath)}
            </p>
          )}
        </div>

        {top && (
          <>
            <fieldset>
              <legend className="text-sm font-semibold">{T.tone}</legend>
              <div className="mt-1.5 flex flex-wrap gap-2">
                {TONES.map((value) => {
                  const classes = TONE_CLASSES[value];
                  return (
                    <label key={value} className="cursor-pointer">
                      <input type="radio" name="category-tone" value={value} checked={tone === value} onChange={() => setTone(value)} className="peer sr-only" />
                      <span className={`flex min-h-9 items-center gap-2 rounded-full py-1 pl-1.5 pr-3 text-sm font-medium ring-1 ring-line peer-checked:ring-2 peer-checked:ring-lagoon peer-focus-visible:outline-3 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-lagoon ${classes.bg} ${classes.fg}`}>
                        <span aria-hidden="true" className="size-5 rounded-full bg-current opacity-80" />
                        {TONE_LABEL[value]}
                      </span>
                    </label>
                  );
                })}
              </div>
              {errors.tone && <p className="mt-1 text-xs font-medium text-sale-deep">{errors.tone}</p>}
            </fieldset>

            <fieldset>
              <legend className="text-sm font-semibold">{T.icon}</legend>
              <div className="mt-1.5 grid grid-cols-4 gap-2">
                {ART_ICONS.map((value) => (
                  <label key={value} className="cursor-pointer">
                    <input type="radio" name="category-icon" value={value} checked={icon === value} onChange={() => setIcon(value)} className="peer sr-only" />
                    <span className={`flex h-full flex-col items-center gap-1 rounded-tile px-1 py-2 text-center text-xs font-medium ring-1 ring-line peer-checked:ring-2 peer-checked:ring-lagoon peer-focus-visible:outline-3 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-lagoon ${TONE_CLASSES[tone].bg} ${TONE_CLASSES[tone].fg}`}>
                      <CategoryIcon icon={value} className="size-7" />
                      {ICON_LABEL[value]}
                    </span>
                  </label>
                ))}
              </div>
              {errors.icon && <p className="mt-1 text-xs font-medium text-sale-deep">{errors.icon}</p>}
            </fieldset>
          </>
        )}

        <div className="flex flex-col-reverse gap-3 pt-1 md:flex-row md:justify-end">
          <button type="button" onClick={onClose} className={`${secondaryButton} min-h-11 text-sm`}>
            {T.cancel}
          </button>
          <button type="submit" disabled={busy} className={`${primaryButton} min-h-11 text-sm`}>
            {busy ? T.busy : editing ? T.save : T.create}
          </button>
        </div>
      </form>
    </Dialog>
  );
}
