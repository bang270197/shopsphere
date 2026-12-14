import { findDistrict, findProvince, findWard } from "../mock/geo";
import { ADDRESS_LABELS, type AddressInput } from "../models/identity";

/** Vietnamese mobile number as the Owner defined it: 10 digits, starting with 0. */
export const PHONE_PATTERN = /^0\d{9}$/;

export type AddressField = "recipient" | "phone" | "provinceCode" | "districtCode" | "wardCode" | "street" | "label";

/**
 * Field-level validation shared by the dialog (before it submits) and the adapter (which has the final word).
 * Returns a message per invalid field; an empty object means valid.
 */
export function validateAddressInput(input: Partial<AddressInput>): Partial<Record<AddressField, string>> {
  const errors: Partial<Record<AddressField, string>> = {};
  const recipient = (input.recipient ?? "").trim();
  if (recipient.length < 2) errors.recipient = "Nhập họ tên người nhận (ít nhất 2 ký tự).";
  else if (recipient.length > 60) errors.recipient = "Họ tên tối đa 60 ký tự.";

  const phone = (input.phone ?? "").trim();
  if (phone === "") errors.phone = "Nhập số điện thoại người nhận.";
  else if (!PHONE_PATTERN.test(phone)) errors.phone = "Số điện thoại gồm 10 chữ số và bắt đầu bằng 0.";

  const { provinceCode = "", districtCode = "", wardCode = "" } = input;
  if (!findProvince(provinceCode)) errors.provinceCode = "Chọn tỉnh/thành phố.";
  if (!errors.provinceCode && !findDistrict(provinceCode, districtCode)) errors.districtCode = "Chọn quận/huyện.";
  if (!errors.provinceCode && !errors.districtCode && !findWard(provinceCode, districtCode, wardCode)) errors.wardCode = "Chọn phường/xã.";

  const street = (input.street ?? "").trim();
  if (street.length < 5) errors.street = "Nhập địa chỉ cụ thể (số nhà, tên đường), ít nhất 5 ký tự.";
  else if (street.length > 120) errors.street = "Địa chỉ cụ thể tối đa 120 ký tự.";

  if (!ADDRESS_LABELS.includes(input.label as (typeof ADDRESS_LABELS)[number])) errors.label = "Chọn nhãn địa chỉ.";
  return errors;
}
