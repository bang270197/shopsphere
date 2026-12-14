import type { StockAdjustMode, StockAdjustReason, StockAdjustmentInput } from "../models/admin";

/**
 * Pure rules of a stock adjustment (ticket 0020), shared by the dialog (live feedback) and the adapter (the authority).
 * On-hand is a whole number of units, never below zero and never below the units held by active reservations.
 */

export const ADJUST_REASONS: readonly StockAdjustReason[] = ["RESTOCK", "STOCKTAKE", "DAMAGE", "OTHER"];
export const ADJUST_MODES: readonly StockAdjustMode[] = ["SET", "DELTA"];
/** Largest on-hand figure the mock accepts; keeps typos (an extra zero, a pasted barcode) from becoming stock. */
export const MAX_ON_HAND = 1_000_000;
export const NOTE_MAX = 200;

export const BELOW_RESERVED_MESSAGE = (reserved: number) => `Không thể giảm dưới số lượng đang giữ chỗ (${reserved})`;

type FieldName = "quantity" | "reason" | "note";
type Fields = Partial<Record<FieldName, string>>;

export type AdjustmentOutcome =
  | { ok: true; before: number; after: number; delta: number }
  | { ok: false; code: "VALIDATION_FAILED"; fields: Fields }
  | { ok: false; code: "BELOW_RESERVED"; fields: Fields; message: string; requested: number };

/** The on-hand an adjustment would produce, before any rule is applied. */
export function targetOnHand(onHand: number, mode: StockAdjustMode, quantity: number): number {
  return mode === "SET" ? quantity : onHand + quantity;
}

const tooBig = `Số lượng tối đa là ${MAX_ON_HAND.toLocaleString("vi-VN")}.`;

/** The verdict on the quantity alone: a message, or `BELOW_RESERVED` with the figures. `null` when it is acceptable. */
function quantityVerdict(onHand: number, reserved: number, mode: StockAdjustMode, quantity: number): { message: string; below?: number } | null {
  if (!ADJUST_MODES.includes(mode)) return { message: "Chọn cách cập nhật số lượng." };
  if (typeof quantity !== "number" || !Number.isInteger(quantity)) return { message: "Nhập số nguyên, không có phần thập phân." };
  if (mode === "SET") {
    if (quantity < 0) return { message: "Số lượng thực tế không được âm." };
    if (quantity > MAX_ON_HAND) return { message: tooBig };
  } else {
    if (quantity === 0) return { message: "Nhập số lượng khác 0." };
    if (Math.abs(quantity) > MAX_ON_HAND) return { message: tooBig };
  }
  const after = targetOnHand(onHand, mode, quantity);
  if (after > MAX_ON_HAND) return { message: `Tồn thực tế tối đa là ${MAX_ON_HAND.toLocaleString("vi-VN")}.` };
  if (after < reserved && reserved > 0) return { message: BELOW_RESERVED_MESSAGE(reserved), below: after };
  if (after < 0) return { message: `Không thể xuất quá số đang có trong kho (${onHand}).` };
  if (after === onHand) return { message: mode === "SET" ? "Số lượng thực tế không thay đổi." : "Số lượng không thay đổi." };
  return null;
}

/**
 * Checks one adjustment against the SKU's current figures and returns the movement it would write, or every field that
 * is wrong. The quantity that would push the on-hand under the active reservations is `BELOW_RESERVED`.
 */
export function checkAdjustment(onHand: number, reserved: number, input: Pick<StockAdjustmentInput, "mode" | "quantity" | "reason" | "note">): AdjustmentOutcome {
  const fields: Fields = {};
  const verdict = quantityVerdict(onHand, reserved, input.mode, input.quantity);
  if (verdict) fields.quantity = verdict.message;
  if (!ADJUST_REASONS.includes(input.reason)) fields.reason = "Chọn lý do điều chỉnh.";
  if ((input.note ?? "").trim().length > NOTE_MAX) fields.note = `Ghi chú tối đa ${NOTE_MAX} ký tự.`;

  if (verdict?.below !== undefined && !fields.reason && !fields.note) return { ok: false, code: "BELOW_RESERVED", fields, message: verdict.message, requested: verdict.below };
  if (Object.keys(fields).length > 0) return { ok: false, code: "VALIDATION_FAILED", fields };
  const after = targetOnHand(onHand, input.mode, input.quantity);
  return { ok: true, before: onHand, after, delta: after - onHand };
}
