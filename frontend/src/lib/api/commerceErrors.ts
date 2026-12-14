import type { CommerceErrorCode } from "../models/order";
import { ApiError } from "./errors";

const STATUS: Record<CommerceErrorCode, number> = {
  UNAUTHENTICATED: 401,
  INVALID_CREDENTIALS: 401,
  EMAIL_TAKEN: 409,
  PHONE_TAKEN: 409,
  VALIDATION_FAILED: 422,
  EMPTY_ORDER: 422,
  INVALID_QUANTITY: 422,
  PRODUCT_NOT_FOUND: 404,
  VARIANT_NOT_FOUND: 404,
  OUT_OF_STOCK: 409,
  PRICE_CHANGED: 409,
  INVALID_ADDRESS: 422,
  INVALID_PAYMENT_METHOD: 422,
  ORDER_NOT_FOUND: 404,
  ILLEGAL_TRANSITION: 409,
  INVALID_REFUND: 422,
  SNAPSHOT_TAMPERED: 500,
  FORBIDDEN: 403,
  ACCOUNT_DISABLED: 403,
  SLUG_TAKEN: 409,
  SKU_TAKEN: 409,
  CATEGORY_NOT_EMPTY: 409,
  BELOW_RESERVED: 409,
  LAST_ADMIN: 409,
  CANNOT_MODIFY_SELF: 403,
};

/** The typed error shape of the draft contract: `{ code, message, details }`, thrown as an `ApiError`. */
export function commerceError(code: CommerceErrorCode, message: string, details?: unknown): ApiError {
  return new ApiError(STATUS[code], { code, message, details });
}

export function isCommerceError(error: unknown, code?: CommerceErrorCode): error is ApiError {
  return error instanceof ApiError && (code === undefined || error.code === code);
}
