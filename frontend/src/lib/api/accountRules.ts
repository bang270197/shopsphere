import type { Gender, SignUpInput, UpdateProfileInput } from "../models/identity";
import { PHONE_PATTERN } from "./addressValidation";

/** Pure account rules shared by the forms (before they submit) and the adapter (which has the final word). */

/** A session lasts seven days. */
export const SESSION_TTL_MS = 7 * 24 * 60 * 60 * 1000;
export const GENDERS: readonly Gender[] = ["MALE", "FEMALE", "OTHER"];
export const PASSWORD_MIN = 8;
export const PASSWORD_MAX = 64;

export type AccountField = "name" | "email" | "phone" | "password" | "confirmPassword" | "terms" | "gender" | "birthDate" | "identifier";
export type FieldErrors<K extends string = AccountField> = Partial<Record<K, string>>;

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const NAME_PATTERN = /^\p{L}[\p{L}\p{M}\s'.-]*$/u;

export function normalizeEmail(email: string): string {
  return email.trim().toLowerCase();
}

export function normalizeName(name: string): string {
  return name.trim().replace(/\s+/g, " ");
}

/** Phone as typed: spaces, dots and dashes dropped, `+84`/`84` country code turned into the leading 0. */
export function normalizePhone(phone: string): string {
  const compact = phone.replace(/[\s.-]/g, "");
  if (/^\+84\d{9}$/.test(compact)) return `0${compact.slice(3)}`;
  if (/^84\d{9}$/.test(compact)) return `0${compact.slice(2)}`;
  return compact;
}

/** What the customer typed into the single sign-in box: an email when it has an `@`, otherwise a phone number. */
export function parseIdentifier(identifier: string): { kind: "email" | "phone"; value: string } {
  return identifier.includes("@") ? { kind: "email", value: normalizeEmail(identifier) } : { kind: "phone", value: normalizePhone(identifier) };
}

export function validateName(name: string): string | undefined {
  const value = normalizeName(name);
  if (value === "") return "Nhập họ và tên.";
  if (value.length < 2) return "Họ và tên cần ít nhất 2 ký tự.";
  if (value.length > 60) return "Họ và tên tối đa 60 ký tự.";
  if (!NAME_PATTERN.test(value)) return "Họ và tên chỉ gồm chữ cái, khoảng trắng, dấu chấm, dấu nháy đơn và dấu gạch ngang.";
  return undefined;
}

export function validateEmail(email: string): string | undefined {
  const value = normalizeEmail(email);
  if (value === "") return "Nhập địa chỉ email.";
  if (value.length > 254 || !EMAIL_PATTERN.test(value)) return "Email chưa đúng định dạng, ví dụ ten@example.vn.";
  return undefined;
}

export function validatePhone(phone: string): string | undefined {
  const value = normalizePhone(phone);
  if (value === "") return "Nhập số điện thoại.";
  if (!PHONE_PATTERN.test(value)) return "Số điện thoại gồm 10 chữ số và bắt đầu bằng 0.";
  return undefined;
}

/** At least 8 characters with a letter and a digit. Passwords are never trimmed. */
export function validatePassword(password: string): string | undefined {
  if (password === "") return "Nhập mật khẩu.";
  if (password.length < PASSWORD_MIN) return `Mật khẩu cần ít nhất ${PASSWORD_MIN} ký tự.`;
  if (password.length > PASSWORD_MAX) return `Mật khẩu tối đa ${PASSWORD_MAX} ký tự.`;
  if (!/\p{L}/u.test(password) || !/\d/.test(password)) return "Mật khẩu cần có ít nhất một chữ cái và một chữ số.";
  return undefined;
}

export type PasswordStrength = "empty" | "weak" | "medium" | "strong";

/** A simple hint, not a guarantee: length and variety of character classes. */
export function passwordStrength(password: string): PasswordStrength {
  if (password === "") return "empty";
  if (validatePassword(password)) return "weak";
  const classes = [/\p{Ll}/u, /\p{Lu}/u, /\d/, /[^\p{L}\d]/u].filter((r) => r.test(password)).length;
  if (password.length >= 12 && classes >= 3) return "strong";
  if (password.length >= 10 || classes >= 3) return "medium";
  return "weak";
}

export function validateGender(gender: string | undefined): string | undefined {
  if (gender === undefined || gender === "") return undefined;
  return GENDERS.includes(gender as Gender) ? undefined : "Chọn giới tính hợp lệ.";
}

/** Optional. A real, past calendar date as `yyyy-mm-dd`, not before 1900. `todayIso` is the adapter's "today". */
export function validateBirthDate(birthDate: string | undefined, todayIso: string): string | undefined {
  if (birthDate === undefined || birthDate === "") return undefined;
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(birthDate);
  if (!match) return "Ngày sinh chưa hợp lệ.";
  const [year, month, day] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const date = new Date(Date.UTC(year, month - 1, day));
  if (date.getUTCFullYear() !== year || date.getUTCMonth() !== month - 1 || date.getUTCDate() !== day) return "Ngày sinh chưa hợp lệ.";
  if (year < 1900) return "Ngày sinh không được trước năm 1900.";
  if (birthDate > todayIso) return "Ngày sinh không được nằm trong tương lai.";
  return undefined;
}

function compact<K extends string>(errors: Record<K, string | undefined>): FieldErrors<K> {
  return Object.fromEntries(Object.entries(errors).filter(([, v]) => v !== undefined)) as FieldErrors<K>;
}

export function validateSignUpInput(input: SignUpInput): FieldErrors<"name" | "email" | "phone" | "password"> {
  return compact({ name: validateName(input.name), email: validateEmail(input.email), phone: validatePhone(input.phone), password: validatePassword(input.password) });
}

/** Everything the sign-up form checks on top of the adapter's rules. */
export function validateSignUpForm(form: SignUpInput & { confirmPassword: string; terms: boolean }): FieldErrors {
  const errors: FieldErrors = validateSignUpInput(form);
  if (!errors.password && form.confirmPassword !== form.password) errors.confirmPassword = "Mật khẩu nhập lại chưa khớp.";
  else if (errors.password && form.confirmPassword === "") errors.confirmPassword = "Nhập lại mật khẩu.";
  if (!form.terms) errors.terms = "Bạn cần đồng ý với Điều khoản và Chính sách bảo mật để đăng ký.";
  return errors;
}

export function validateProfileInput(input: UpdateProfileInput, todayIso: string): FieldErrors<"name" | "phone" | "gender" | "birthDate"> {
  return compact({ name: validateName(input.name), phone: validatePhone(input.phone), gender: validateGender(input.gender), birthDate: validateBirthDate(input.birthDate, todayIso) });
}

/** A session is valid strictly before its expiry. */
export function sessionActive(session: { expiresAt?: number } | null | undefined, nowMs: number): boolean {
  return typeof session?.expiresAt === "number" && nowMs < session.expiresAt;
}

/** `yyyy-mm-dd` of an instant in Vietnam time (UTC+7), the shop's calendar. */
export function vietnamDate(ms: number): string {
  return new Date(ms + 7 * 60 * 60 * 1000).toISOString().slice(0, 10);
}
