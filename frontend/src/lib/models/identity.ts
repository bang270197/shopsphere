/** Draft API contract for the signed-in customer and their address book (ticket 0010). */

export type Role = "CUSTOMER" | "ADMIN";

export type Gender = "MALE" | "FEMALE" | "OTHER";

/** The signed-in customer's profile. Never carries credentials. */
export interface User {
  id: string;
  name: string;
  email: string;
  /** 10 digits, starting with 0. */
  phone: string;
  gender?: Gender;
  /** ISO date, yyyy-mm-dd. */
  birthDate?: string;
  role: Role;
  /** ISO timestamp the account was created. */
  createdAt: string;
}

/**
 * Draft session contract (ticket 0012). The real backend issues a stateless JWT carrying the same facts:
 * the subject, the display name, the role (`CUSTOMER` / `ADMIN`) and the expiry.
 */
export interface Session {
  userId: string;
  name: string;
  role: Role;
  /** Epoch milliseconds; the session is invalid from this instant. */
  expiresAt: number;
}

export interface SignUpInput {
  name: string;
  email: string;
  phone: string;
  password: string;
}

export interface UpdateProfileInput {
  name: string;
  phone: string;
  gender?: Gender;
  birthDate?: string;
}

export const ADDRESS_LABELS = ["Nhà riêng", "Văn phòng"] as const;
export type AddressLabel = (typeof ADDRESS_LABELS)[number];

export interface Address {
  id: string;
  label: AddressLabel;
  recipient: string;
  /** 10 digits, starting with 0. */
  phone: string;
  provinceCode: string;
  districtCode: string;
  wardCode: string;
  /** Names are denormalized so the book renders without the geo dataset. */
  province: string;
  district: string;
  ward: string;
  /** House number and street. */
  street: string;
  isDefault: boolean;
  createdAt: string;
}

/** Everything the customer types; ids, names and flags beyond `isDefault` are derived by the adapter. */
export interface AddressInput {
  recipient: string;
  phone: string;
  provinceCode: string;
  districtCode: string;
  wardCode: string;
  street: string;
  label: AddressLabel;
  isDefault: boolean;
}

export interface SignInInput {
  /** An email address or a Vietnamese phone number. */
  identifier: string;
  password: string;
}

export interface GeoWard {
  code: string;
  name: string;
}
export interface GeoDistrict {
  code: string;
  name: string;
  wards: GeoWard[];
}
export interface GeoProvince {
  code: string;
  name: string;
  districts: GeoDistrict[];
}
