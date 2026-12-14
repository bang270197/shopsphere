import type {
  AdminInventoryPage,
  AdminInventoryQuery,
  AdminInventoryRow,
  BelowReservedDetails,
  InventorySort,
  InventorySummary,
  StockAdjustmentInput,
  StockAdjustmentResult,
  StockFieldErrors,
  StockMovement,
  StockMovementQuery,
  StockReservation,
  StockReservationQuery,
} from "../models/admin";
import type { Product } from "../models/catalog";
import type { Order } from "../models/order";
import { foldText } from "../slug";
import { getStockStatus } from "../stock";
import { getCatalogView, readCatalogDoc, writeCatalogDoc, type CatalogView, type ProductPatch } from "./catalogStore";
import { commerceError } from "./commerceErrors";
import { inventorySkus, stockKey } from "./inventory";
import type { MockDb } from "./mockDb";
import { categoryIdsOf } from "./productAdmin";
import { normalizeSku } from "./productRules";
import { requireStaffCan } from "./staff";
import { checkAdjustment } from "./stockRules";
import { load } from "./transaction";

/**
 * Mock back-office adapter for stock (ticket 0020). Every function re-checks the permission through `requireStaffCan`
 * (`inventory.view` to read, `inventory.adjust` to change) and throws a typed error: `FORBIDDEN`, `VALIDATION_FAILED`
 * (details: `StockFieldErrors`) and `BELOW_RESERVED` (details: `BelowReservedDetails`). Everything starts from `load()`,
 * so a lapsed Mock Payment hold has already released its units: reserved, available and the hold list never show a
 * hold that expired by the (injectable, fast-forwardable) clock.
 *
 * Numbers: on-hand = catalog stock minus the units shipped; reserved = units of orders whose reservation is HELD;
 * available = max(0, on-hand - reserved). Only active SKUs (a product without variants, or an active variant) are
 * counted, the same as the dashboard. A staff adjustment moves the on-hand by changing the catalog stock (kept as
 * `on-hand + shipped`) and writes an immutable `StockMovement` to the catalog document; the order engine writes the
 * `SHIPPED` movements to the mock database. History reads both.
 */

const DEFAULT_LIMIT = 20;
const STAFF_FIELDS_MESSAGE = "Vui lòng kiểm tra lại các trường được đánh dấu.";

function readAccess(): { db: MockDb; nowMs: number } {
  const state = load();
  requireStaffCan(state.db, "inventory.view");
  return state;
}

// ---------------------------------------------------------------- reading

interface HeldLine {
  order: Order;
  line: Order["lines"][number];
}

/** Every line of every order whose reservation is HELD: the single source for reserved totals and the hold list. */
function heldLines(db: MockDb): HeldLine[] {
  const held: HeldLine[] = [];
  for (const order of db.orders) {
    if (order.reservation !== "HELD") continue;
    for (const line of order.lines) held.push({ order, line });
  }
  return held;
}

function buildRows(db: MockDb, view: CatalogView): AdminInventoryRow[] {
  const held = heldLines(db);
  const rows: AdminInventoryRow[] = [];
  for (const sku of inventorySkus(db, view.products, { includeInactive: false })) {
    const product = view.productById.get(sku.productId) as Product;
    const variant = sku.variantSku ? product.variants?.find((v) => v.sku === sku.variantSku) : undefined;
    const ids = categoryIdsOf(view, product);
    const category = view.categories.find((c) => c.slug === product.categorySlug);
    const subcategory = category?.children.find((s) => s.slug === product.subcategorySlug);
    const image = product.images[0];
    const key = stockKey(sku.productId, sku.variantSku);
    const mine = held.filter((h) => stockKey(h.line.productId, h.line.variantSku) === key);
    rows.push({
      key,
      productId: sku.productId,
      ...(sku.variantSku ? { variantSku: sku.variantSku } : {}),
      sku: sku.sku,
      productName: product.name,
      brand: product.brand,
      options: variant ? { ...variant.options } : {},
      thumbnail: { alt: image?.alt ?? product.name, ...(image?.url ? { url: image.url } : {}), tone: category?.tone ?? "slate", icon: category?.icon ?? "book" },
      categoryId: ids.categoryId,
      categoryName: category?.name ?? "",
      subcategoryName: subcategory?.name ?? "",
      listed: view.isVisible(product.id),
      onHand: sku.onHand,
      reserved: sku.reserved,
      available: sku.available,
      status: getStockStatus(sku.available),
      holds: { orders: new Set(mine.map((h) => h.order.code)).size, units: mine.reduce((sum, h) => sum + h.line.quantity, 0) },
    });
  }
  return rows;
}

function summarize(rows: readonly AdminInventoryRow[]): InventorySummary {
  const summary: InventorySummary = { skus: rows.length, ok: 0, low: 0, out: 0, onHandUnits: 0, reservedUnits: 0 };
  for (const row of rows) {
    if (row.status === "LOW_STOCK") summary.low += 1;
    else if (row.status === "OUT_OF_STOCK") summary.out += 1;
    else summary.ok += 1;
    summary.onHandUnits += row.onHand;
    summary.reservedUnits += row.reserved;
  }
  return summary;
}

const SORTERS: Record<InventorySort, (a: AdminInventoryRow, b: AdminInventoryRow) => number> = {
  "available-asc": (a, b) => a.available - b.available || a.productName.localeCompare(b.productName, "vi") || a.sku.localeCompare(b.sku),
  "available-desc": (a, b) => b.available - a.available || a.productName.localeCompare(b.productName, "vi") || a.sku.localeCompare(b.sku),
  "on-hand-desc": (a, b) => b.onHand - a.onHand || a.productName.localeCompare(b.productName, "vi") || a.sku.localeCompare(b.sku),
  name: (a, b) => a.productName.localeCompare(b.productName, "vi") || a.sku.localeCompare(b.sku),
  sku: (a, b) => a.sku.localeCompare(b.sku),
};

/**
 * Every active SKU with on-hand, reserved and available units, filtered by text (product, brand, SKU or option), category,
 * subcategory and status, sorted and paged; `summary` always covers every active SKU. Needs `inventory.view`.
 */
export async function listInventory(query: AdminInventoryQuery = {}): Promise<AdminInventoryPage> {
  const { db } = readAccess();
  const view = getCatalogView();
  const all = buildRows(db, view);
  const terms = query.q ? foldText(query.q).split(" ").filter(Boolean) : [];
  const rows = all
    .filter((row) => {
      if (query.categoryId && row.categoryId !== query.categoryId) return false;
      if (query.status && row.status !== query.status) return false;
      if (query.subcategoryId) {
        const product = view.productById.get(row.productId);
        if (!product || categoryIdsOf(view, product).subcategoryId !== query.subcategoryId) return false;
      }
      if (terms.length === 0) return true;
      const text = foldText([row.productName, row.brand, row.sku, ...Object.values(row.options)].join(" "));
      return terms.every((t) => text.includes(t));
    })
    .sort(SORTERS[query.sort ?? "available-asc"]);
  const { offset = 0, limit = DEFAULT_LIMIT } = query;
  return { items: rows.slice(offset, offset + limit), total: rows.length, summary: summarize(all) };
}

const sameSku = (a: string, b: string) => normalizeSku(a) === normalizeSku(b);

/**
 * The active holds, newest first within each kind: Mock Payment holds still awaiting payment come first, soonest to lapse
 * on top, then the holds kept until the order ships or is cancelled. Lapsed holds are already gone (lazy expiry). Optionally
 * only one SKU's. For every SKU the quantities listed add up to its `reserved`. Needs `inventory.view`.
 */
export async function listReservations(query: StockReservationQuery = {}): Promise<StockReservation[]> {
  const { db } = readAccess();
  const items: StockReservation[] = [];
  for (const { order, line } of heldLines(db)) {
    if (query.sku && !sameSku(line.sku, query.sku)) continue;
    const since = order.statusHistory.find((s) => s.status === "PENDING_PAYMENT" || s.status === "CONFIRMED")?.at ?? order.placedAt;
    items.push({
      orderCode: order.code,
      productId: line.productId,
      ...(line.variantSku ? { variantSku: line.variantSku } : {}),
      sku: line.sku,
      productName: line.name,
      options: { ...line.options },
      quantity: line.quantity,
      paymentMethod: order.payment.method,
      ...(order.expiresAt ? { expiresAt: order.expiresAt } : {}),
      paid: order.payment.status === "SUCCEEDED",
      since,
      customerName: order.shippingAddress.recipient,
    });
  }
  return items.sort((a, b) => {
    if (a.expiresAt && b.expiresAt) return Date.parse(a.expiresAt) - Date.parse(b.expiresAt);
    if (a.expiresAt) return -1;
    if (b.expiresAt) return 1;
    return b.since.localeCompare(a.since) || a.orderCode.localeCompare(b.orderCode);
  });
}

const sequence = (m: StockMovement) => Number(m.id.slice(1)) || 0;

/**
 * A SKU's stock history, newest first: staff adjustments and the "Khởi tạo" line from product creation (catalog document),
 * and the system's `SHIPPED` lines (mock database). Read-only: nothing here edits or removes a movement. Needs `inventory.view`.
 */
export async function listStockMovements(query: StockMovementQuery): Promise<StockMovement[]> {
  const { db } = readAccess();
  const view = getCatalogView();
  const all = [...(view.doc.movements ?? []), ...(db.movements ?? [])].filter((m) => sameSku(m.sku, query.sku));
  const sorted = all.sort((a, b) => b.at.localeCompare(a.at) || sequence(b) - sequence(a));
  return structuredClone(query.limit ? sorted.slice(0, query.limit) : sorted);
}

// ---------------------------------------------------------------- writing

function fieldsError(fields: StockFieldErrors["fields"]) {
  return commerceError("VALIDATION_FAILED", STAFF_FIELDS_MESSAGE, { fields } satisfies StockFieldErrors);
}

/**
 * Changes one SKU's on-hand: `SET` makes it exactly N (a stock-take), `DELTA` adds or removes units. A reason is required
 * (`RESTOCK`, `STOCKTAKE`, `DAMAGE`, `OTHER`), the note optional. The result can never be below zero nor below the units held
 * by active reservations (`BELOW_RESERVED`, "Không thể giảm dưới số lượng đang giữ chỗ (N)"); holds that already lapsed do not
 * count. Writes an immutable `StockMovement` attributed to the signed-in staff member. Needs `inventory.adjust`.
 */
export async function adjustStock(input: StockAdjustmentInput): Promise<StockAdjustmentResult> {
  const { db, nowMs } = load();
  const staff = requireStaffCan(db, "inventory.adjust");
  const view = getCatalogView();
  const row = buildRows(db, view).find((r) => sameSku(r.sku, input.sku ?? ""));
  if (!row) throw fieldsError({ sku: "Không tìm thấy mã SKU này. Có thể nó đã bị tắt hoặc thay đổi ở nơi khác." });

  const outcome = checkAdjustment(row.onHand, row.reserved, input);
  if (!outcome.ok) {
    if (outcome.code === "BELOW_RESERVED") {
      throw commerceError("BELOW_RESERVED", outcome.message, { reserved: row.reserved, onHand: row.onHand, requested: outcome.requested } satisfies BelowReservedDetails);
    }
    throw fieldsError(outcome.fields);
  }

  const doc = readCatalogDoc();
  const product = view.productById.get(row.productId) as Product;
  const catalogStock = outcome.after + (db.shipped[row.key] ?? 0);
  const variants = product.variants?.map((v) => (v.sku === row.variantSku ? { ...v, stock: catalogStock } : v));
  const stock = variants ? variants.reduce((sum, v) => sum + v.stock, 0) : catalogStock;
  const addedAt = doc.added.findIndex((p) => p.id === product.id);
  if (addedAt >= 0) {
    doc.added[addedAt] = { ...doc.added[addedAt], stock, ...(variants ? { variants } : {}) };
  } else {
    doc.patches[product.id] = { ...doc.patches[product.id], stock, ...(variants ? { variants } : {}) } as ProductPatch;
  }

  const note = input.note?.trim();
  const movement: StockMovement = {
    id: `m${(doc.movements?.length ?? 0) + 1}`,
    at: new Date(nowMs).toISOString(),
    productId: row.productId,
    sku: row.sku,
    ...(row.variantSku ? { variantSku: row.variantSku } : {}),
    before: outcome.before,
    after: outcome.after,
    delta: outcome.delta,
    reason: input.reason,
    ...(note ? { note } : {}),
    by: staff.name,
  };
  doc.movements = [...(doc.movements ?? []), movement];
  writeCatalogDoc(doc);

  const fresh = buildRows(db, getCatalogView()).find((r) => r.key === row.key) as AdminInventoryRow;
  return { row: fresh, movement: structuredClone(movement) };
}
