"use client";

import Link from "next/link";
import { Fragment } from "react";
import { ChevronIcon } from "@/components/Icons";
import { CategoryIcon } from "@/features/catalog/CategoryIcon";
import { CATEGORY_ADMIN } from "@/lib/labels/admin";
import type { AdminCategory, AdminSubcategory } from "@/lib/models/admin";
import { TONE_CLASSES } from "@/lib/tones";

const T = CATEGORY_ADMIN;

export type MoveDirection = "up" | "down";

export interface TreeActions {
  onEdit: (node: AdminCategory | AdminSubcategory, parent?: AdminCategory) => void;
  onToggleHidden: (node: AdminCategory | AdminSubcategory) => void;
  onDelete: (node: AdminCategory | AdminSubcategory) => void;
  onMove: (parent: AdminCategory | undefined, node: AdminCategory | AdminSubcategory, direction: MoveDirection) => void;
  onAddChild: (parent: AdminCategory) => void;
}

const cell = "px-3 py-2.5 align-middle";
const textButton = "min-h-9 rounded-tile px-2 text-sm font-semibold hover:bg-mist";

function StatusBadge({ node, parentHidden }: { node: AdminCategory | AdminSubcategory; parentHidden: boolean }) {
  if (node.hidden) {
    return (
      <span title={T.hiddenTip} className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-full bg-slate-soft px-2.5 py-1 text-xs font-semibold text-slate-deep">
        <span aria-hidden="true" className="size-2 rounded-full border-2 border-current" />
        {T.hidden}
      </span>
    );
  }
  if (parentHidden) {
    return (
      <span title={T.hiddenByParentTip} className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-full bg-slate-soft px-2.5 py-1 text-xs font-semibold text-slate-deep">
        <span aria-hidden="true" className="size-2 rounded-full border-2 border-current" />
        {T.hiddenByParent}
      </span>
    );
  }
  return (
    <span className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-full bg-green-soft px-2.5 py-1 text-xs font-semibold text-green-deep">
      <span aria-hidden="true" className="size-2 rounded-full bg-current" />
      {T.visible}
    </span>
  );
}

function OrderCell({ name, position, total, onMove }: { name: string; position: number; total: number; onMove: (direction: MoveDirection) => void }) {
  const arrow = "grid size-8 place-items-center rounded-full text-ink-soft hover:bg-mist hover:text-ink disabled:opacity-30 disabled:hover:bg-transparent";
  return (
    <div className="flex items-center justify-between gap-1">
      <button type="button" data-move="up" aria-label={T.moveUp(name)} disabled={position === 1} onClick={() => onMove("up")} className={arrow}>
        <ChevronIcon className="size-4 rotate-180" />
      </button>
      <span className="min-w-4 text-center text-sm font-semibold tabular-nums" aria-label={`Vị trí ${position} trong ${total}`}>
        {position}
      </span>
      <button type="button" data-move="down" aria-label={T.moveDown(name)} disabled={position === total} onClick={() => onMove("down")} className={arrow}>
        <ChevronIcon className="size-4" />
      </button>
    </div>
  );
}

interface RowProps {
  node: AdminCategory | AdminSubcategory;
  parent?: AdminCategory;
  position: number;
  total: number;
  canManage: boolean;
  actions: TreeActions;
  expanded?: boolean;
  onToggleExpanded?: () => void;
}

function Row({ node, parent, position, total, canManage, actions, expanded, onToggleExpanded }: RowProps) {
  const top = parent === undefined;
  const category = top ? (node as AdminCategory) : undefined;
  const toneSource = category ?? parent!;
  const tone = TONE_CLASSES[toneSource.tone];
  const parentHidden = parent?.hidden ?? false;
  const listed = !node.hidden && !parentHidden;
  const storefront = top ? `/danh-muc/${node.slug}` : `/danh-muc/${parent!.slug}?nhom=${node.slug}`;

  return (
    <tr data-category-id={node.id} className={`border-t border-line ${top ? "bg-shell" : "bg-mist/60"} ${listed ? "" : "text-ink-soft"}`}>
      <th scope="row" className={`${cell} relative text-left font-normal ${top ? "pl-5" : "pl-14"}`}>
        <span aria-hidden="true" className={`absolute inset-y-0 left-0 w-1.5 bg-current ${tone.fg}`} />
        <div className="flex items-center gap-2.5">
          {category &&
            (category.children.length > 0 ? (
              <button
                type="button"
                aria-expanded={expanded}
                aria-label={expanded ? T.collapse(node.name) : T.expand(node.name)}
                onClick={onToggleExpanded}
                className="-ml-1 grid size-8 shrink-0 place-items-center rounded-full text-ink-soft hover:bg-mist"
              >
                <ChevronIcon className={`size-4 transition-transform ${expanded ? "" : "-rotate-90"}`} />
              </button>
            ) : (
              <span aria-hidden="true" className="-ml-1 size-8 shrink-0" />
            ))}
          {category && (
            <span aria-hidden="true" className={`grid size-9 shrink-0 place-items-center rounded-full ${tone.bg} ${tone.fg} ${listed ? "" : "opacity-60"}`}>
              <CategoryIcon icon={category.icon} className="size-5" />
            </span>
          )}
          <div className="min-w-0">
            <p title={node.name} className={`truncate ${top ? "font-display text-base font-bold" : "text-sm font-semibold"} ${listed ? "text-ink" : "text-ink-soft"}`}>{node.name}</p>
            {listed ? (
              <Link href={storefront} target="_blank" rel="noopener" className="block truncate text-xs text-lagoon hover:underline">
                {storefront}
                <span className="sr-only"> ({T.viewOnShop}, mở trong tab mới)</span>
              </Link>
            ) : (
              <p className="truncate text-xs">{storefront}</p>
            )}
          </div>
        </div>
      </th>
      <td className={`${cell} text-right text-sm tabular-nums`}>{node.productCount}</td>
      <td className={cell}>
        <StatusBadge node={node} parentHidden={parentHidden} />
      </td>
      <td className={cell}>
        {canManage ? (
          <OrderCell name={node.name} position={position} total={total} onMove={(direction) => actions.onMove(parent, node, direction)} />
        ) : (
          <span className="block text-center text-sm font-semibold tabular-nums">{position}</span>
        )}
      </td>
      {canManage && (
        <td className={`${cell} whitespace-nowrap px-1 text-right`}>
          <button type="button" aria-label={T.editLabel(node.name)} onClick={() => actions.onEdit(node, parent)} className={`${textButton} text-lagoon`}>
            {T.edit}
          </button>
          <button type="button" aria-label={node.hidden ? T.showLabel(node.name) : T.hideLabel(node.name)} onClick={() => actions.onToggleHidden(node)} className={`${textButton} text-lagoon`}>
            {node.hidden ? T.show : T.hide}
          </button>
          <button type="button" aria-label={T.removeLabel(node.name)} onClick={() => actions.onDelete(node)} className={`${textButton} text-sale-deep`}>
            {T.remove}
          </button>
        </td>
      )}
    </tr>
  );
}

/**
 * The two-level category tree as a table: name and storefront path, product count, visibility, order and actions.
 * Write controls exist only for `canManage`; without it the same data is shown read-only.
 */
export function CategoryTree({ tree, canManage, actions, collapsed, onToggleCollapsed }: { tree: AdminCategory[]; canManage: boolean; actions: TreeActions; collapsed: ReadonlySet<string>; onToggleCollapsed: (id: string) => void }) {
  const columns = canManage ? 5 : 4;
  return (
    <div className="relative overflow-x-auto rounded-tile bg-shell ring-1 ring-line">
      <table className="w-full min-w-[46rem] table-fixed border-collapse text-sm">
        <caption className="sr-only">Cây danh mục của cửa hàng</caption>
        <thead>
          <tr className="text-left text-xs font-semibold text-ink-soft">
            <th scope="col" className="px-3 py-2.5 pl-5">
              {T.columns.name}
            </th>
            <th scope="col" className="w-20 px-3 py-2.5 text-right">
              {T.columns.products}
            </th>
            <th scope="col" className="w-40 px-3 py-2.5">
              {T.columns.status}
            </th>
            <th scope="col" className="w-24 px-3 py-2.5 text-center">
              {T.columns.order}
            </th>
            {canManage && (
              <th scope="col" className="w-40 px-3 py-2.5">
                <span className="sr-only">Thao tác</span>
              </th>
            )}
          </tr>
        </thead>
        {tree.map((category, index) => {
          const expanded = !collapsed.has(category.id);
          return (
            <tbody key={category.id}>
              <Row
                node={category}
                position={index + 1}
                total={tree.length}
                canManage={canManage}
                actions={actions}
                expanded={expanded}
                onToggleExpanded={() => onToggleCollapsed(category.id)}
              />
              {expanded && (
                <Fragment>
                  {category.children.map((child, childIndex) => (
                    <Row key={child.id} node={child} parent={category} position={childIndex + 1} total={category.children.length} canManage={canManage} actions={actions} />
                  ))}
                  {category.children.length === 0 && !canManage && (
                    <tr className="border-t border-line bg-mist/60">
                      <td colSpan={columns} className="px-3 py-2 pl-14 text-xs text-ink-soft">
                        {T.noChildren}
                      </td>
                    </tr>
                  )}
                  {canManage && (
                    <tr className="border-t border-line bg-mist/60">
                      <td colSpan={columns} className="px-3 py-1.5 pl-14">
                        <button type="button" onClick={() => actions.onAddChild(category)} aria-label={`${T.addChild} cho ${category.name}`} className={`${textButton} -ml-2 text-lagoon`}>
                          + {T.addChild}
                          {category.children.length === 0 && <span className="ml-2 font-normal text-ink-soft">({T.noChildren.toLowerCase()})</span>}
                        </button>
                      </td>
                    </tr>
                  )}
                </Fragment>
              )}
            </tbody>
          );
        })}
      </table>
    </div>
  );
}
