"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import { Toast, type ToastData } from "@/components/Toast";
import { ProductCard } from "@/features/catalog/ProductCard";
import { FormAlert } from "@/features/identity/FormField";
import { UnsavedChangesDialog } from "@/features/identity/UnsavedChangesDialog";
import { useUnsavedChanges } from "@/features/identity/useUnsavedChanges";
import { createProduct, setProductVisibility, suggestProductSku, updateProduct } from "@/lib/api";
import { ApiError } from "@/lib/api/errors";
import { formatIsoDate } from "@/lib/format";
import { PRODUCT_ADMIN } from "@/lib/labels/admin";
import type { AdminCategory, AdminProduct, ProductFieldErrors } from "@/lib/models/admin";
import { can } from "@/lib/permissions";
import { useCategoryTree } from "../categories/useCategoryTree";
import { useStaff } from "../useStaff";
import { BasicSection } from "./BasicSection";
import { DescriptionSection } from "./DescriptionSection";
import { HideProductDialog } from "./HideProductDialog";
import { ImagesSection, draftProduct } from "./ImagesSection";
import { PriceSection } from "./PriceSection";
import { VisibilityBadge } from "./ProductBadges";
import { emptyForm, formFromProduct, groupProblem, isDirty, parseMoney, slugOf, toInput, type FormState } from "./productForm";
import { PRODUCT_LIST_PATH } from "./productListUrl";
import type { SectionProps } from "./sectionProps";
import { SpecsSection } from "./SpecsSection";
import { useAdminProduct } from "./useProductAdmin";
import { VariantsSection } from "./VariantsSection";

const T = PRODUCT_ADMIN;
const F = PRODUCT_ADMIN.form;

export type ProductFormMode = { kind: "create" } | { kind: "edit"; id: string };

const primary = "min-h-11 rounded-tile bg-lagoon px-6 text-sm font-semibold text-shell hover:bg-lagoon-deep disabled:cursor-wait disabled:opacity-70";
const quiet = "inline-flex min-h-11 items-center rounded-tile border-2 border-line px-5 text-sm font-semibold hover:bg-mist";

function Skeleton() {
  return (
    <div role="status" aria-label={T.loading} className="space-y-3">
      <div className="h-8 w-64 animate-pulse rounded bg-line" />
      {[0, 1, 2].map((i) => (
        <div key={i} className="h-40 animate-pulse rounded-slot bg-line" />
      ))}
    </div>
  );
}

function BackLink() {
  return (
    <Link href={PRODUCT_LIST_PATH} className="inline-flex min-h-9 items-center text-sm font-semibold text-lagoon hover:underline">
      ← {F.back}
    </Link>
  );
}

function Notice({ title, message }: { title: string; message: string }) {
  return (
    <div className="space-y-4">
      <BackLink />
      <div className="flex flex-col items-center rounded-slot border-2 border-dashed border-line bg-shell px-6 py-12 text-center">
        <span aria-hidden="true" className="mb-4 size-10 rounded-full border-4 border-marigold" />
        <p className="font-display text-lg font-semibold">{title}</p>
        <p className="mt-1.5 max-w-[48ch] text-sm text-ink-soft">{message}</p>
      </div>
    </div>
  );
}

/** Drops the errors under the given keys (a key clears itself and everything under it: `specs` clears `specs.0.label`). */
function without(errors: Record<string, string>, keys: readonly string[]): Record<string, string> {
  const next: Record<string, string> = {};
  let changed = false;
  for (const [key, message] of Object.entries(errors)) {
    if (keys.some((k) => key === k || key.startsWith(`${k}.`))) changed = true;
    else next[key] = message;
  }
  return changed ? next : errors;
}

/** A blank image description becomes a sensible default instead of an error: "Tên sản phẩm, ảnh 2". */
function withDefaultAlts(state: FormState): FormState {
  return { ...state, images: state.images.map((image, i) => (image.alt.trim() ? image : { ...image, alt: F.imageAltDefault(state.name.trim(), i + 1) })) };
}

interface FormProps {
  mode: "create" | "edit";
  initial: FormState;
  /** The stored product being edited, kept current while the form is open. */
  product?: AdminProduct;
  tree: AdminCategory[];
  canManage: boolean;
}

function Form({ mode, initial, product, tree, canManage }: FormProps) {
  const router = useRouter();
  const params = useSearchParams();
  const [state, setState] = useState<FormState>(initial);
  const [saved, setSaved] = useState<FormState>(initial);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [hiding, setHiding] = useState(false);
  const [toast, setToast] = useState<ToastData | null>(null);
  const root = useRef<HTMLFormElement>(null);
  const alert = useRef<HTMLDivElement>(null);
  const toastId = useRef(0);

  const say = useCallback((title: string, action?: ToastData["action"]) => {
    toastId.current += 1;
    setToast({ id: toastId.current, title, action });
  }, []);
  const closeToast = useCallback(() => setToast(null), []);

  // A product was just created: the new page says so once and drops the marker from the address.
  const created = params.get("moi") === "1";
  useEffect(() => {
    if (!created || !product) return;
    say(T.toast.created(product.name), { label: T.form.openOnShop, href: `/san-pham/${product.slug}` });
    router.replace(`${PRODUCT_LIST_PATH}/${product.id}`, { scroll: false });
    // Once per arrival.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [created]);

  const dirty = isDirty(state, saved);
  const unsaved = useUnsavedChanges(dirty, useCallback((href: string) => router.push(href), [router]));

  const change = useCallback((patch: Partial<FormState>, clear: readonly string[] = []) => {
    setState((s) => ({ ...s, ...patch }));
    if (clear.length > 0) setErrors((e) => without(e, clear));
  }, []);
  const edit = useCallback((fn: (s: FormState) => FormState, clear: readonly string[] = []) => {
    setState(fn);
    if (clear.length > 0) setErrors((e) => without(e, clear));
  }, []);

  const props: SectionProps = { state, change, edit, errors, canManage, mode };
  const categorySlug = tree.find((c) => c.id === state.categoryId)?.slug ?? "";
  const productId = product?.id ?? "p000";

  const previewProduct = useMemo(() => {
    const price = parseMoney(state.price);
    const sale = state.salePrice.trim() === "" ? Number.NaN : parseMoney(state.salePrice);
    return {
      ...draftProduct(state, categorySlug, productId),
      slug: slugOf(state),
      name: state.name.trim() || F.titleCreate,
      price: Number.isFinite(price) ? price : 0,
      ...(Number.isFinite(sale) && Number.isFinite(price) && sale < price ? { salePrice: sale } : {}),
    };
  }, [state, categorySlug, productId]);

  function showErrors(fields: Record<string, string>, message?: string) {
    setErrors(fields);
    const count = Object.keys(fields).length;
    setFailure(message ?? (count > 0 ? F.errorsFound(count) : F.unknownError));
    requestAnimationFrame(() => {
      const first = root.current?.querySelector<HTMLElement>('[aria-invalid="true"], [data-section-error]');
      if (first) {
        first.scrollIntoView?.({ block: "center" });
        first.focus();
      } else alert.current?.focus();
    });
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (busy || !canManage) return;
    setFailure(null);
    const problem = groupProblem(state.groups);
    if (problem) {
      showErrors({ variants: problem === "empty" ? F.groupEmpty : F.groupDuplicate });
      return;
    }
    setBusy(true);
    setErrors({});
    const prepared = withDefaultAlts(state);
    try {
      const input = toInput(prepared, mode);
      if (mode === "create") {
        const result = await createProduct(input);
        setSaved(prepared);
        router.push(`${PRODUCT_LIST_PATH}/${result.id}?moi=1`);
        return;
      }
      const result = await updateProduct(product!.id, input);
      const next = formFromProduct(result);
      setState(next);
      setSaved(next);
      setBusy(false);
      say(T.toast.saved(result.name), { label: F.openOnShop, href: `/san-pham/${result.slug}` });
    } catch (error) {
      setBusy(false);
      const fields = error instanceof ApiError && ["VALIDATION_FAILED", "SKU_TAKEN", "SLUG_TAKEN"].includes(error.code) ? (error.details as ProductFieldErrors | undefined)?.fields : undefined;
      if (fields && Object.keys(fields).length > 0) showErrors(fields);
      else showErrors({}, error instanceof ApiError ? (error.code === "VALIDATION_FAILED" ? F.gone : error.message) : F.unknownError);
    }
  }

  async function show() {
    if (!product) return;
    try {
      await setProductVisibility(product.id, false);
      say(T.toast.shown(product.name));
    } catch (error) {
      say(error instanceof ApiError ? error.message : T.toast.failed);
    }
  }

  const heading = mode === "create" ? F.titleCreate : product?.name || F.titleEdit;

  return (
    <div className="space-y-4">
      <BackLink />
      <header className="flex flex-wrap items-start justify-between gap-x-6 gap-y-3">
        <div className="min-w-0">
          <h1 className="font-display text-2xl font-bold tracking-tight">{heading}</h1>
          {mode === "edit" && product && <p className="mt-1 text-sm text-ink-soft">{F.createdAt(formatIsoDate(product.createdAt))}</p>}
        </div>
        {mode === "edit" && product && (
          <div className="flex flex-wrap items-center gap-2" data-testid="product-status">
            <VisibilityBadge row={product} />
            {product.listed && (
              <Link href={`/san-pham/${product.slug}`} target="_blank" rel="noopener" className="inline-flex min-h-10 items-center rounded-tile px-3 text-sm font-semibold text-lagoon hover:bg-lagoon-soft">
                {F.openOnShop}
                <span className="sr-only"> (mở trong tab mới)</span>
              </Link>
            )}
            {canManage &&
              (product.hidden ? (
                <button type="button" onClick={() => void show()} className="min-h-10 rounded-tile border border-line bg-shell px-4 text-sm font-semibold hover:bg-mist">
                  {F.showAction}
                </button>
              ) : (
                <button type="button" onClick={() => setHiding(true)} className="min-h-10 rounded-tile border border-line bg-shell px-4 text-sm font-semibold hover:bg-mist">
                  {F.hideAction}
                </button>
              ))}
          </div>
        )}
      </header>

      {mode === "edit" && product && (product.usage.orders > 0 || product.reservations.orders > 0) && (
        <p className="text-sm text-ink-soft">
          {F.ordersContain(product.usage.orders)}
          {product.reservations.orders > 0 && <span>. {F.holdsNow(product.reservations.orders, product.reservations.units)}</span>}
        </p>
      )}

      {!canManage && (
        <p className="rounded-tile bg-slate-soft px-4 py-2.5 text-sm font-medium text-slate-deep" data-testid="read-only-note">
          {T.readOnly}
        </p>
      )}

      <form ref={root} onSubmit={(e) => void submit(e)} noValidate aria-label={heading}>
        {failure && (
          <div className="mb-4">
            <FormAlert alertRef={alert}>{failure}</FormAlert>
          </div>
        )}
        <div className="grid items-start gap-5 xl:grid-cols-[minmax(0,1fr)_16rem]">
          <fieldset disabled={!canManage || busy} className="min-w-0 space-y-4 border-0 p-0 [&_input:disabled]:bg-mist [&_select:disabled]:bg-mist [&_textarea:disabled]:bg-mist">
            <legend className="sr-only">{heading}</legend>
            <BasicSection {...props} tree={tree} savedSlug={mode === "edit" ? product?.slug : undefined} />
            <DescriptionSection {...props} />
            <ImagesSection {...props} preview={previewProduct} />
            <PriceSection {...props} />
            <VariantsSection {...props} />
            <SpecsSection {...props} />
          </fieldset>

          <aside aria-label={F.preview} className="hidden xl:sticky xl:top-4 xl:block">
            <div className="rounded-slot bg-shell p-4 ring-1 ring-line">
              <h2 className="font-display text-base font-bold">{F.preview}</h2>
              <p className="mt-0.5 text-xs text-ink-soft">{F.previewNote}</p>
              <div className="mt-3" inert aria-hidden="true">
                <ProductCard product={previewProduct} />
              </div>
            </div>
          </aside>
        </div>

        {canManage && (
          <div className="sticky bottom-0 z-20 -mx-3 mt-5 flex flex-wrap items-center gap-3 border-t border-line bg-shell px-3 py-3 shadow-[0_-4px_12px_rgb(20_33_61/0.08)] md:-mx-6 md:px-6">
            <button type="submit" disabled={busy} className={primary}>
              {busy ? F.busy : mode === "create" ? F.create : F.save}
            </button>
            <Link href={PRODUCT_LIST_PATH} className={quiet}>
              {F.cancel}
            </Link>
            <p role="status" className={`text-sm ${dirty ? "font-semibold text-amber-deep" : "text-ink-soft"}`}>
              {dirty ? F.dirty : F.clean}
            </p>
          </div>
        )}
      </form>

      <UnsavedChangesDialog open={unsaved.pending !== null} onStay={unsaved.stay} onLeave={unsaved.leave} />
      {hiding && product && <HideProductDialog product={product} onClose={() => setHiding(false)} onHidden={(p) => say(T.toast.hidden(p.name))} />}
      <Toast toast={toast} onClose={closeToast} />
    </div>
  );
}

function CreateForm({ tree, canManage }: { tree: AdminCategory[]; canManage: boolean }) {
  const [initial, setInitial] = useState<FormState | null>(null);
  useEffect(() => {
    let cancelled = false;
    suggestProductSku().then(
      (sku) => !cancelled && setInitial(emptyForm(sku)),
      () => !cancelled && setInitial(emptyForm("")),
    );
    return () => {
      cancelled = true;
    };
  }, []);
  if (!initial) return <Skeleton />;
  return <Form mode="create" initial={initial} tree={tree} canManage={canManage} />;
}

function EditForm({ id, tree, canManage }: { id: string; tree: AdminCategory[]; canManage: boolean }) {
  const load = useAdminProduct(id);
  // The form keeps what staff typed; the stored product behind it keeps updating (status, usage, holds).
  const [initial, setInitial] = useState<FormState | null>(null);
  const ready = load.status === "ready" ? load.data : null;
  if (ready && initial === null) setInitial(formFromProduct(ready));

  if (load.status === "missing") return <Notice title={F.notFound.title} message={F.notFound.message} />;
  if (load.status === "error" || load.status === "forbidden") {
    return (
      <div role="alert" className="flex flex-wrap items-center gap-3 rounded-tile bg-sale-soft px-4 py-3 text-sm font-medium text-sale-deep">
        <span>{T.loadError}</span>
        <button type="button" onClick={load.reload} className="rounded-tile border border-sale px-3 py-1 font-semibold hover:bg-shell">
          {T.retry}
        </button>
      </div>
    );
  }
  if (!ready || !initial) return <Skeleton />;
  return <Form key={ready.id} mode="edit" initial={initial} product={ready} tree={tree} canManage={canManage} />;
}

/** `/admin/san-pham/moi` and `/admin/san-pham/[id]`: the same form, sections and sticky save bar. */
export function ProductFormPage({ mode }: { mode: ProductFormMode }) {
  const { access } = useStaff();
  const canManage = can(access.staff, "products.manage");
  const categories = useCategoryTree();
  if (mode.kind === "create" && !canManage) return <Notice title={F.readOnlyTitle} message={T.readOnly} />;
  if (categories.status === "loading") return <Skeleton />;
  const tree = categories.status === "ready" ? categories.tree : [];
  return mode.kind === "create" ? <CreateForm tree={tree} canManage={canManage} /> : <EditForm id={mode.id} tree={tree} canManage={canManage} />;
}
