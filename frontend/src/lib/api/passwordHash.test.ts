import { describe, expect, it } from "vitest";
import { DEMO_PASSWORD, DEMO_STORED_USER } from "../mock/users";
import { digestsMatch, hashPassword, newSalt } from "./passwordHash";

describe("password hashing (mock only)", () => {
  it("is a salted SHA-256: the same password hashes differently under different salts", async () => {
    const a = await hashPassword("matkhau123", "salt-a");
    const b = await hashPassword("matkhau123", "salt-b");
    expect(a).toMatch(/^[0-9a-f]{64}$/);
    expect(a).not.toBe(b);
    expect(await hashPassword("matkhau123", "salt-a")).toBe(a);
  });
  it("creates a fresh random salt each time", () => {
    expect(newSalt()).toMatch(/^[0-9a-f]{32}$/);
    expect(newSalt()).not.toBe(newSalt());
  });
  it("compares digests exactly", () => {
    expect(digestsMatch("abc", "abc")).toBe(true);
    expect(digestsMatch("abc", "abd")).toBe(false);
    expect(digestsMatch("abc", "ab")).toBe(false);
  });
  it("the seeded demo account stores only a digest that matches the documented demo password", async () => {
    expect(JSON.stringify(DEMO_STORED_USER)).not.toContain(DEMO_PASSWORD);
    expect(await hashPassword(DEMO_PASSWORD, DEMO_STORED_USER.passwordSalt)).toBe(DEMO_STORED_USER.passwordHash);
  });
});
