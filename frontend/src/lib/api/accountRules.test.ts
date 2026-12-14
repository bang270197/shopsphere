import { describe, expect, it } from "vitest";
import {
  SESSION_TTL_MS,
  normalizePhone,
  parseIdentifier,
  passwordStrength,
  sessionActive,
  validateBirthDate,
  validateEmail,
  validateName,
  validatePassword,
  validatePhone,
  validateProfileInput,
  validateSignUpForm,
  validateSignUpInput,
  vietnamDate,
} from "./accountRules";

describe("phone", () => {
  it.each(["0901234567", "0987654321", "0312345678"])("accepts %s", (p) => expect(validatePhone(p)).toBeUndefined());
  it.each(["", "901234567", "090123456", "09012345678", "1901234567", "09012a4567", "0901 2345"])("rejects %j", (p) => expect(validatePhone(p)).toBeTruthy());
  it("accepts separators and the +84 country code, normalised to a leading 0", () => {
    expect(normalizePhone("0901 234 567")).toBe("0901234567");
    expect(normalizePhone("0901.234.567")).toBe("0901234567");
    expect(normalizePhone("+84901234567")).toBe("0901234567");
    expect(normalizePhone("84901234567")).toBe("0901234567");
    expect(validatePhone("+84 901 234 567")).toBeUndefined();
  });
});

describe("email", () => {
  it.each(["a@b.vn", "minh.anh+shop@example.co.vn", " USER@Example.com "])("accepts %j", (e) => expect(validateEmail(e)).toBeUndefined());
  it.each(["", "abc", "a@b", "a@b.", "a b@c.vn", "@c.vn", "a@@c.vn"])("rejects %j", (e) => expect(validateEmail(e)).toBeTruthy());
});

describe("name", () => {
  it.each(["Nguyễn Minh Anh", "Lê Thị  Hồng", "O'Brien", "Trần Văn-B"])("accepts %j", (n) => expect(validateName(n)).toBeUndefined());
  it.each(["", " ", "A", "1234", "<script>", "a".repeat(61)])("rejects %j", (n) => expect(validateName(n)).toBeTruthy());
});

describe("password", () => {
  it.each(["matkhau123", "abcdefg1", "Mật-khẩu-9"])("accepts %j", (p) => expect(validatePassword(p)).toBeUndefined());
  it("requires at least 8 characters, a letter and a digit", () => {
    expect(validatePassword("")).toMatch(/Nhập mật khẩu/);
    expect(validatePassword("abc123")).toMatch(/ít nhất 8/);
    expect(validatePassword("abcdefghij")).toMatch(/chữ cái và một chữ số/);
    expect(validatePassword("1234567890")).toMatch(/chữ cái và một chữ số/);
    expect(validatePassword("a1".repeat(40))).toMatch(/tối đa/);
  });
  it("does not trim the password", () => expect(validatePassword("       1")).toMatch(/chữ cái/));
  it("rates strength by length and variety", () => {
    expect(passwordStrength("")).toBe("empty");
    expect(passwordStrength("abc")).toBe("weak");
    expect(passwordStrength("abcdefg1")).toBe("weak");
    expect(passwordStrength("abcdefgh12")).toBe("medium");
    expect(passwordStrength("Abcdefg1")).toBe("medium");
    expect(passwordStrength("Abcdefgh1234!")).toBe("strong");
  });
});

describe("birth date", () => {
  const today = "2026-12-13";
  it("is optional", () => {
    expect(validateBirthDate(undefined, today)).toBeUndefined();
    expect(validateBirthDate("", today)).toBeUndefined();
  });
  it("accepts a real past date, including today", () => {
    expect(validateBirthDate("1995-03-20", today)).toBeUndefined();
    expect(validateBirthDate("2000-02-29", today)).toBeUndefined();
    expect(validateBirthDate(today, today)).toBeUndefined();
  });
  it.each(["2026-12-14", "1899-12-31", "2001-02-29", "2000-13-01", "20-03-1995", "abc"])("rejects %j", (d) => expect(validateBirthDate(d, today)).toBeTruthy());
});

describe("forms", () => {
  const valid = { name: "Trần Văn B", email: "b@example.vn", phone: "0912345678", password: "matkhau123" };
  it("sign-up input is valid or lists each invalid field", () => {
    expect(validateSignUpInput(valid)).toEqual({});
    expect(Object.keys(validateSignUpInput({ name: "", email: "x", phone: "1", password: "a" })).sort()).toEqual(["email", "name", "password", "phone"]);
  });
  it("the sign-up form also checks the confirmation and the terms", () => {
    expect(validateSignUpForm({ ...valid, confirmPassword: "matkhau123", terms: true })).toEqual({});
    expect(validateSignUpForm({ ...valid, confirmPassword: "khac12345", terms: true }).confirmPassword).toMatch(/chưa khớp/);
    expect(validateSignUpForm({ ...valid, confirmPassword: "matkhau123", terms: false }).terms).toMatch(/Điều khoản/);
  });
  it("profile input validates name, phone, gender and birth date", () => {
    expect(validateProfileInput({ name: "Trần Văn B", phone: "0912345678" }, "2026-12-13")).toEqual({});
    const bad = validateProfileInput({ name: "", phone: "12", gender: "X" as never, birthDate: "2030-01-01" }, "2026-12-13");
    expect(Object.keys(bad).sort()).toEqual(["birthDate", "gender", "name", "phone"]);
  });
});

describe("identifier and session", () => {
  it("treats an @ as an email and anything else as a phone number", () => {
    expect(parseIdentifier(" A@B.vn ")).toEqual({ kind: "email", value: "a@b.vn" });
    expect(parseIdentifier("0901 234 567")).toEqual({ kind: "phone", value: "0901234567" });
  });
  it("a session is valid strictly before its expiry", () => {
    expect(sessionActive({ expiresAt: 1000 }, 999)).toBe(true);
    expect(sessionActive({ expiresAt: 1000 }, 1000)).toBe(false);
    expect(sessionActive({}, 0)).toBe(false);
    expect(sessionActive(null, 0)).toBe(false);
    expect(SESSION_TTL_MS).toBe(7 * 24 * 3600 * 1000);
  });
  it("reads the Vietnam calendar day", () => {
    expect(vietnamDate(Date.UTC(2026, 11, 12, 17, 30))).toBe("2026-12-13");
    expect(vietnamDate(Date.UTC(2026, 11, 12, 16, 30))).toBe("2026-12-12");
  });
});
