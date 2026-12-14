"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Toast, type ToastData } from "@/components/Toast";
import { reorderCategories, setCategoryVisibility } from "@/lib/api";
import { isMockAdapter } from "@/lib/api/adapterMode";
import { ApiError } from "@/lib/api/errors";
import { CATEGORY_ADMIN } from "@/lib/labels/admin";
import type { AdminCategory, AdminSubcategory } from "@/lib/models/admin";
import { can } from "@/lib/permissions";
import { useStaff } from "../useStaff";
import { DeleteCategoryDialog, ResetCatalogDialog } from "./CategoryDialogs";
import { CategoryFormDialog, type CategoryFormMode } from "./CategoryFormDialog";
import { CategoryTree, type MoveDirection, type TreeActions } from "./CategoryTree";
import { useCategoryTree } from "./useCategoryTree";

const T = CATEGORY_ADMIN;

type DialogState = { type: "form"; mode: CategoryFormMode } | { type: "delete"; node: AdminCategory | AdminSubcategory } | { type: "reset" } | null;

const primary = "min-h-10 rounded-tile bg-lagoon px-4 text-sm font-semibold text-shell hover:bg-lagoon-deep";
const outline = "min-h-10 rounded-tile border border-line bg-shell px-4 text-sm font-semibold hover:bg-mist";

export function CategoryManagerPage() {
  const { access } = useStaff();
  const canManage = can(access.staff, "categories.manage");
  const load = useCategoryTree();
  const [dialog, setDialog] = useState<DialogState>(null);
  const [toast, setToast] = useState<ToastData | null>(null);
  const [collapsed, setCollapsed] = useState<ReadonlySet<string>>(new Set());
  const [announcement, setAnnouncement] = useState("");
  const toastId = useRef(0);
  const pendingFocus = useRef<{ id: string; direction: MoveDirection } | null>(null);

  const say = useCallback((title: string, action?: ToastData["action"]) => {
    toastId.current += 1;
    setToast({ id: toastId.current, title, action });
  }, []);
  const closeToast = useCallback(() => setToast(null), []);
  const fail = useCallback((error: unknown) => say(error instanceof ApiError ? error.message : T.toast.failed), [say]);

  const tree = load.status === "ready" ? load.tree : null;

  // After a move the row has a new place: keep keyboard focus on the same arrow (or its twin when it hit an end).
  useEffect(() => {
    const target = pendingFocus.current;
    if (!target || !tree) return;
    pendingFocus.current = null;
    const row = document.querySelector(`tr[data-category-id="${target.id}"]`);
    const other = target.direction === "up" ? "down" : "up";
    const button = row?.querySelector<HTMLButtonElement>(`button[data-move="${target.direction}"]:not(:disabled)`) ?? row?.querySelector<HTMLButtonElement>(`button[data-move="${other}"]:not(:disabled)`);
    button?.focus();
  }, [tree]);

  const toggleHidden = useCallback(
    async (node: AdminCategory | AdminSubcategory) => {
      const hide = !node.hidden;
      try {
        await setCategoryVisibility(node.id, hide);
        say(hide ? T.toast.hidden(node.name) : T.toast.shown(node.name), {
          label: T.toast.undo,
          onClick: () => void setCategoryVisibility(node.id, !hide).then(() => setToast(null), fail),
        });
      } catch (error) {
        fail(error);
      }
    },
    [say, fail],
  );

  const move = useCallback(
    async (parent: AdminCategory | undefined, node: AdminCategory | AdminSubcategory, direction: MoveDirection) => {
      if (!tree) return;
      const siblings = parent ? parent.children : tree;
      const ids = siblings.map((s) => s.id);
      const from = ids.indexOf(node.id);
      const to = direction === "up" ? from - 1 : from + 1;
      if (from < 0 || to < 0 || to >= ids.length) return;
      [ids[from], ids[to]] = [ids[to], ids[from]];
      pendingFocus.current = { id: node.id, direction };
      try {
        await reorderCategories(parent?.id ?? null, ids);
        setAnnouncement(T.moved(node.name, to + 1, ids.length));
      } catch (error) {
        pendingFocus.current = null;
        fail(error);
      }
    },
    [tree, fail],
  );

  const actions: TreeActions = {
    onEdit: (node, parent) => setDialog({ type: "form", mode: { kind: "edit", target: node, parent } }),
    onToggleHidden: (node) => void toggleHidden(node),
    onDelete: (node) => setDialog({ type: "delete", node }),
    onMove: (parent, node, direction) => void move(parent, node, direction),
    onAddChild: (parent) => setDialog({ type: "form", mode: { kind: "create-child", parent } }),
  };

  const toggleCollapsed = (id: string) =>
    setCollapsed((prev) => {
      const next = new Set(prev);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  const expandable = tree?.filter((c) => c.children.length > 0) ?? [];
  const allCollapsed = expandable.length > 0 && expandable.every((c) => collapsed.has(c.id));
  const subCount = tree?.reduce((sum, c) => sum + c.children.length, 0) ?? 0;
  const hiddenCount = tree?.reduce((sum, c) => sum + (c.hidden ? 1 : 0) + c.children.filter((s) => s.hidden).length, 0) ?? 0;

  return (
    <div className="space-y-4">
      <header className="flex flex-wrap items-start justify-between gap-x-6 gap-y-3">
        <div className="min-w-0">
          <h1 className="font-display text-2xl font-bold tracking-tight">{T.title}</h1>
          <p className="mt-1 max-w-[62ch] text-sm text-ink-soft">{T.intro}</p>
        </div>
        {canManage && (
          <button type="button" onClick={() => setDialog({ type: "form", mode: { kind: "create" } })} className={primary}>
            + {T.add}
          </button>
        )}
      </header>

      {!canManage && (
        <p className="rounded-tile bg-slate-soft px-4 py-2.5 text-sm font-medium text-slate-deep" data-testid="read-only-note">
          {T.readOnly}
        </p>
      )}

      {load.status === "loading" && (
        <div role="status" aria-label={T.loading} className="space-y-2">
          {[0, 1, 2, 3, 4].map((i) => (
            <div key={i} className="h-14 animate-pulse rounded-tile bg-line" />
          ))}
        </div>
      )}

      {(load.status === "error" || load.status === "forbidden") && (
        <div role="alert" className="flex flex-wrap items-center gap-3 rounded-tile bg-sale-soft px-4 py-3 text-sm font-medium text-sale-deep">
          <span>{T.loadError}</span>
          <button type="button" onClick={load.reload} className="rounded-tile border border-sale px-3 py-1 font-semibold hover:bg-shell">
            {T.retry}
          </button>
        </div>
      )}

      {tree && tree.length === 0 && (
        <div className="flex flex-col items-center rounded-slot border-2 border-dashed border-line bg-shell px-6 py-12 text-center">
          <span aria-hidden="true" className="mb-4 size-10 rounded-full border-4 border-marigold" />
          <p className="font-display text-lg font-semibold">{T.empty.title}</p>
          <p className="mt-1.5 max-w-[48ch] text-sm text-ink-soft">{T.empty.message}</p>
          {canManage && (
            <button type="button" onClick={() => setDialog({ type: "form", mode: { kind: "create" } })} className={`${primary} mt-5`}>
              + {T.add}
            </button>
          )}
        </div>
      )}

      {tree && tree.length > 0 && (
        <>
          <div className="flex flex-wrap items-center justify-between gap-3">
            <p className="text-sm text-ink-soft">{T.summary(tree.length, subCount, hiddenCount)}</p>
            {expandable.length > 0 && (
              <button type="button" onClick={() => setCollapsed(allCollapsed ? new Set() : new Set(expandable.map((c) => c.id)))} className={outline}>
                {allCollapsed ? T.expandAll : T.collapseAll}
              </button>
            )}
          </div>
          <CategoryTree tree={tree} canManage={canManage} actions={actions} collapsed={collapsed} onToggleCollapsed={toggleCollapsed} />
        </>
      )}

      {canManage && isMockAdapter() && (
        <section aria-labelledby="catalog-reset-heading" className="rounded-slot border-2 border-dashed border-marigold bg-marigold-soft/40 p-4">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <h2 id="catalog-reset-heading" className="font-display text-base font-bold">
              {T.reset.title}
            </h2>
            <span className="rounded-full bg-marigold-soft px-2.5 py-0.5 text-xs font-semibold text-amber-deep">{T.reset.badge}</span>
          </div>
          <p className="mt-1.5 max-w-[70ch] text-sm leading-6 text-ink-soft">{T.reset.body}</p>
          <button type="button" onClick={() => setDialog({ type: "reset" })} className={`${outline} mt-3`}>
            {T.reset.button}
          </button>
        </section>
      )}

      <p role="status" aria-live="polite" className="sr-only">
        {announcement}
      </p>

      {dialog?.type === "form" && <CategoryFormDialog mode={dialog.mode} onClose={() => setDialog(null)} onSaved={(message) => say(message)} />}
      {dialog?.type === "delete" && (
        <DeleteCategoryDialog target={dialog.node} onClose={() => setDialog(null)} onDeleted={(name) => say(T.toast.removed(name))} onHide={(node) => void toggleHidden(node)} />
      )}
      {dialog?.type === "reset" && <ResetCatalogDialog onClose={() => setDialog(null)} onDone={() => say(T.toast.reset)} />}

      <Toast toast={toast} onClose={closeToast} />
    </div>
  );
}
