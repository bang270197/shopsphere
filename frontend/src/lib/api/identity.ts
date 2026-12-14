import type { Address, AddressInput, Session, SignInInput, SignUpInput, UpdateProfileInput, User } from "../models/identity";
import type { StoredUser } from "../mock/users";
import { findDistrict, findProvince, findWard } from "../mock/geo";
import {
  SESSION_TTL_MS,
  normalizeEmail,
  normalizeName,
  normalizePhone,
  parseIdentifier,
  validateProfileInput,
  validateSignUpInput,
  vietnamDate,
  type FieldErrors,
} from "./accountRules";
import { validateAddressInput } from "./addressValidation";
import { commerceError } from "./commerceErrors";
import { readDb, type MockDb } from "./mockDb";
import { digestsMatch, hashPassword, newSalt } from "./passwordHash";
import { now } from "./runtime";
import { activeUserId, requireUserId, transact } from "./transaction";

/**
 * Mock accounts, session and address book. A real backend replaces this file; screens only call these functions.
 * Passwords are kept as a salted SHA-256 digest only (see `passwordHash.ts`): mock-only, never plaintext.
 */

/** Used to spend the same hashing time when the account does not exist, so the answer reveals nothing. */
const UNKNOWN_ACCOUNT_SALT = "00000000000000000000000000000000";

const INVALID_CREDENTIALS_MESSAGE = "Email/số điện thoại hoặc mật khẩu không đúng.";

function publicUser(user: StoredUser): User {
  const { passwordHash: _hash, passwordSalt: _salt, ...profile } = user;
  void _hash;
  void _salt;
  return profile;
}

function sessionOf(user: User, expiresAt: number): Session {
  return { userId: user.id, name: user.name, role: user.role, expiresAt };
}

function issueSession(db: MockDb, user: User): Session {
  const expiresAt = now() + SESSION_TTL_MS;
  db.session = { userId: user.id, expiresAt };
  return sessionOf(user, expiresAt);
}

export async function getSession(): Promise<Session | null> {
  return peekSession();
}

/** Synchronous read of the session for hooks that already subscribe to the mock database. Expired sessions read as signed out. */
export function peekSession(): Session | null {
  const db = readDb();
  const userId = activeUserId(db);
  const user = db.users.find((u) => u.id === userId);
  return user && db.session?.expiresAt !== undefined ? sessionOf(user, db.session.expiresAt) : null;
}

/** The signed-in user's profile without credentials, or `null`. */
export function peekUser(): User | null {
  const db = readDb();
  const user = db.users.find((u) => u.id === activeUserId(db));
  return user ? publicUser(user) : null;
}

export async function getProfile(): Promise<User> {
  const user = peekUser();
  if (!user) throw commerceError("UNAUTHENTICATED", "Vui lòng đăng nhập để tiếp tục.");
  return user;
}

function takenFields(users: StoredUser[], email: string, phone: string, exceptId?: string): FieldErrors<"email" | "phone"> {
  const others = users.filter((u) => u.id !== exceptId);
  const fields: FieldErrors<"email" | "phone"> = {};
  if (email && others.some((u) => u.email === email)) fields.email = "Email này đã được đăng ký. Hãy đăng nhập hoặc dùng email khác.";
  if (phone && others.some((u) => u.phone === phone)) fields.phone = "Số điện thoại này đã được đăng ký. Hãy đăng nhập hoặc dùng số khác.";
  return fields;
}

/** Creates the account and signs it in. Details of `EMAIL_TAKEN`/`PHONE_TAKEN` carry the per-field messages. */
export async function signUp(input: SignUpInput): Promise<Session> {
  const invalid = validateSignUpInput(input);
  if (Object.keys(invalid).length > 0) throw commerceError("VALIDATION_FAILED", "Thông tin đăng ký chưa hợp lệ.", { fields: invalid });
  const email = normalizeEmail(input.email);
  const phone = normalizePhone(input.phone);
  const passwordSalt = newSalt();
  const passwordHash = await hashPassword(input.password, passwordSalt);
  return transact((db, nowMs) => {
    const taken = takenFields(db.users, email, phone);
    if (taken.email) throw commerceError("EMAIL_TAKEN", "Email này đã được đăng ký.", { fields: taken });
    if (taken.phone) throw commerceError("PHONE_TAKEN", "Số điện thoại này đã được đăng ký.", { fields: taken });
    const next = db.users.reduce((max, u) => Math.max(max, Number(u.id.slice(1)) || 0), 0) + 1;
    const user: StoredUser = {
      id: `u${String(next).padStart(3, "0")}`,
      name: normalizeName(input.name),
      email,
      phone,
      role: "CUSTOMER",
      createdAt: new Date(nowMs).toISOString(),
      passwordSalt,
      passwordHash,
    };
    db.users.push(user);
    db.addresses[user.id] = [];
    return issueSession(db, user);
  });
}

/** Sign in with an email or a phone number. The failure never says which part was wrong. */
export async function signIn(input: SignInInput): Promise<Session> {
  const { kind, value } = parseIdentifier(input.identifier);
  const user = readDb().users.find((u) => (kind === "email" ? u.email === value : u.phone === value));
  const digest = await hashPassword(input.password, user?.passwordSalt ?? UNKNOWN_ACCOUNT_SALT);
  if (!user || !digestsMatch(digest, user.passwordHash)) throw commerceError("INVALID_CREDENTIALS", INVALID_CREDENTIALS_MESSAGE);
  return transact((db) => issueSession(db, publicUser(user)));
}

export async function signOut(): Promise<void> {
  transact((db) => {
    db.session = null;
  });
}

/** Email is read-only: changing it needs verification, a later feature. Empty gender/birth date clears them. */
export async function updateProfile(input: UpdateProfileInput): Promise<User> {
  return transact((db, nowMs) => {
    const userId = requireUserId(db);
    const fields: FieldErrors = validateProfileInput(input, vietnamDate(nowMs));
    if (Object.keys(fields).length > 0) throw commerceError("VALIDATION_FAILED", "Thông tin hồ sơ chưa hợp lệ.", { fields });
    const phone = normalizePhone(input.phone);
    const taken = takenFields(db.users, "", phone, userId);
    if (taken.phone) throw commerceError("PHONE_TAKEN", "Số điện thoại này đã được đăng ký.", { fields: taken });
    const user = db.users.find((u) => u.id === userId)!;
    user.name = normalizeName(input.name);
    user.phone = phone;
    if (input.gender) user.gender = input.gender;
    else delete user.gender;
    if (input.birthDate) user.birthDate = input.birthDate;
    else delete user.birthDate;
    return publicUser(user);
  });
}

function sorted(addresses: Address[]): Address[] {
  return [...addresses].sort((a, b) => Number(b.isDefault) - Number(a.isDefault) || a.createdAt.localeCompare(b.createdAt));
}

/** The signed-in user's addresses, default first. */
export async function listAddresses(): Promise<Address[]> {
  return peekAddresses();
}

export function peekAddresses(): Address[] {
  const db = readDb();
  const userId = activeUserId(db);
  return userId ? structuredClone(sorted(db.addresses[userId] ?? [])) : [];
}

function toAddress(id: string, input: AddressInput, createdAt: string): Address {
  const province = findProvince(input.provinceCode)!;
  const district = findDistrict(input.provinceCode, input.districtCode)!;
  const ward = findWard(input.provinceCode, input.districtCode, input.wardCode)!;
  return {
    id,
    label: input.label,
    recipient: input.recipient.trim(),
    phone: input.phone.trim(),
    provinceCode: province.code,
    districtCode: district.code,
    wardCode: ward.code,
    province: province.name,
    district: district.name,
    ward: ward.name,
    street: input.street.trim(),
    isDefault: input.isDefault,
    createdAt,
  };
}

function validated(input: AddressInput): void {
  const fields = validateAddressInput(input);
  if (Object.keys(fields).length > 0) throw commerceError("VALIDATION_FAILED", "Thông tin địa chỉ chưa hợp lệ.", { fields });
}

/** Keeps the book consistent: exactly one default whenever there is at least one address. */
function normalizeDefault(book: Address[], preferId?: string): void {
  if (book.length === 0) return;
  const chosen = (preferId && book.find((a) => a.id === preferId && a.isDefault)) || book.find((a) => a.isDefault) || sorted(book)[0];
  for (const a of book) a.isDefault = a.id === chosen.id;
}

/** The first address becomes the default automatically. Marking one as default demotes the previous default. */
export async function createAddress(input: AddressInput): Promise<Address> {
  validated(input);
  return transact((db, nowMs) => {
    const userId = requireUserId(db);
    const book = (db.addresses[userId] ??= []);
    db.addressSeq += 1;
    const address = toAddress(`addr-${db.addressSeq}`, { ...input, isDefault: input.isDefault || book.length === 0 }, new Date(nowMs).toISOString());
    book.push(address);
    normalizeDefault(book, address.isDefault ? address.id : undefined);
    return structuredClone(book.find((a) => a.id === address.id)!);
  });
}

/** A default address cannot be un-defaulted directly; make another one the default instead. */
export async function updateAddress(id: string, input: AddressInput): Promise<Address> {
  validated(input);
  return transact((db) => {
    const userId = requireUserId(db);
    const book = db.addresses[userId] ?? [];
    const index = book.findIndex((a) => a.id === id);
    if (index < 0) throw commerceError("INVALID_ADDRESS", "Không tìm thấy địa chỉ.", { addressId: id });
    const wasDefault = book[index].isDefault;
    book[index] = toAddress(id, { ...input, isDefault: input.isDefault || wasDefault }, book[index].createdAt);
    normalizeDefault(book, book[index].isDefault ? id : undefined);
    return structuredClone(book.find((a) => a.id === id)!);
  });
}

/** Deleting the default promotes the oldest remaining address. */
export async function deleteAddress(id: string): Promise<void> {
  transact((db) => {
    const userId = requireUserId(db);
    const book = db.addresses[userId] ?? [];
    const index = book.findIndex((a) => a.id === id);
    if (index < 0) throw commerceError("INVALID_ADDRESS", "Không tìm thấy địa chỉ.", { addressId: id });
    book.splice(index, 1);
    normalizeDefault(book);
  });
}

export async function setDefaultAddress(id: string): Promise<Address[]> {
  return transact((db) => {
    const userId = requireUserId(db);
    const book = db.addresses[userId] ?? [];
    if (!book.some((a) => a.id === id)) throw commerceError("INVALID_ADDRESS", "Không tìm thấy địa chỉ.", { addressId: id });
    for (const a of book) a.isDefault = a.id === id;
    return structuredClone(sorted(book));
  });
}
