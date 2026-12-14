import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { SESSION_TTL_MS } from "./accountRules";
import { createAddress, getProfile, getSession, listAddresses, signIn, signOut, signUp, updateProfile } from "./identity";
import { DB_STORAGE_KEY, readDb } from "./mockDb";
import { T0, setup, teardown, type Fixture } from "./testkit";
import { DEMO_PASSWORD, DEMO_USER } from "../mock/users";

const input = { name: "Trần Văn  B", email: "Van.B@Example.vn", phone: "0912345678", password: "matkhau-moi1" };
let fx: Fixture;

beforeEach(async () => void (fx = await setup({ signedIn: false })));
afterEach(teardown);

describe("signUp", () => {
  it("creates the account, normalises it and signs it in", async () => {
    const session = await signUp(input);
    expect(session).toMatchObject({ name: "Trần Văn B", role: "CUSTOMER" });
    const profile = await getProfile();
    expect(profile).toMatchObject({ id: session.userId, email: "van.b@example.vn", phone: "0912345678", role: "CUSTOMER" });
    expect(profile).not.toHaveProperty("passwordHash");
    expect(await listAddresses()).toEqual([]);
  });

  it("issues a seven-day session", async () => {
    const session = await signUp(input);
    expect(session.expiresAt).toBe(T0 + SESSION_TTL_MS);
    expect((await getSession())?.expiresAt).toBe(T0 + SESSION_TTL_MS);
  });

  it("never stores the plaintext password: only a salt and a salted digest", async () => {
    await signUp(input);
    const raw = fx.storage.getItem(DB_STORAGE_KEY)!;
    expect(raw).not.toContain(input.password);
    expect(raw).not.toContain(DEMO_PASSWORD);
    const stored = readDb().users.find((u) => u.email === "van.b@example.vn")!;
    expect(stored.passwordSalt).toMatch(/^[0-9a-f]{32}$/);
    expect(stored.passwordHash).toMatch(/^[0-9a-f]{64}$/);
    expect(JSON.stringify(readDb().session)).not.toContain(input.password);
  });

  it("uses a different salt, hence a different digest, for the same password", async () => {
    await signUp(input);
    await signOut();
    await signUp({ ...input, email: "khac@example.vn", phone: "0912345679" });
    const [a, b] = readDb().users.slice(-2);
    expect(a.passwordSalt).not.toBe(b.passwordSalt);
    expect(a.passwordHash).not.toBe(b.passwordHash);
  });

  it("reports every invalid field", async () => {
    await expect(signUp({ name: "", email: "x", phone: "1", password: "abc" })).rejects.toMatchObject({
      code: "VALIDATION_FAILED",
      details: { fields: { name: expect.any(String), email: expect.any(String), phone: expect.any(String), password: expect.any(String) } },
    });
    expect(await getSession()).toBeNull();
  });

  it("rejects a duplicate email (any case) with EMAIL_TAKEN on the email field", async () => {
    await expect(signUp({ ...input, email: ` ${DEMO_USER.email.toUpperCase()}` })).rejects.toMatchObject({ code: "EMAIL_TAKEN", details: { fields: { email: expect.any(String) } } });
    expect(await getSession()).toBeNull();
    expect(readDb().users).toHaveLength(1);
  });

  it("rejects a duplicate phone with PHONE_TAKEN, also when written with +84", async () => {
    await expect(signUp({ ...input, phone: DEMO_USER.phone })).rejects.toMatchObject({ code: "PHONE_TAKEN", details: { fields: { phone: expect.any(String) } } });
    await expect(signUp({ ...input, phone: "+84901234567" })).rejects.toMatchObject({ code: "PHONE_TAKEN" });
  });

  it("gives every new account a distinct id", async () => {
    const a = await signUp(input);
    await signOut();
    const b = await signUp({ ...input, email: "b@example.vn", phone: "0912345670" });
    expect(a.userId).not.toBe(b.userId);
  });
});

describe("signIn", () => {
  beforeEach(async () => {
    await signUp(input);
    await signOut();
  });

  it("signs in by email (any case) and by phone", async () => {
    expect((await signIn({ identifier: "VAN.B@example.vn", password: input.password })).name).toBe("Trần Văn B");
    await signOut();
    expect((await signIn({ identifier: "0912 345 678", password: input.password })).name).toBe("Trần Văn B");
    await signOut();
    expect((await signIn({ identifier: "+84912345678", password: input.password })).name).toBe("Trần Văn B");
  });

  it("answers the same generic error for a wrong password, an unknown email and an unknown phone", async () => {
    const errors = await Promise.all(
      [
        { identifier: "van.b@example.vn", password: "sai-mat-khau1" },
        { identifier: "ai-do@example.vn", password: input.password },
        { identifier: "0999999999", password: input.password },
        { identifier: "", password: "" },
      ].map((credentials) => signIn(credentials).catch((e) => e)),
    );
    for (const e of errors) expect(e).toMatchObject({ code: "INVALID_CREDENTIALS", message: "Email/số điện thoại hoặc mật khẩu không đúng." });
    expect(new Set(errors.map((e) => e.message)).size).toBe(1);
    expect(await getSession()).toBeNull();
  });

  it("signing out clears the session", async () => {
    await signIn({ identifier: "0912345678", password: input.password });
    await signOut();
    expect(await getSession()).toBeNull();
    await expect(getProfile()).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
  });
});

describe("session expiry", () => {
  it("is valid just before seven days and gone at seven days", async () => {
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    fx.at(SESSION_TTL_MS - 1);
    expect(await getSession()).not.toBeNull();
    fx.at(SESSION_TTL_MS);
    expect(await getSession()).toBeNull();
    await expect(getProfile()).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
    await expect(listAddresses()).resolves.toEqual([]);
    await expect(createAddress({ recipient: "A B", phone: "0912345678", provinceCode: "ha-noi", districtCode: "cau-giay", wardCode: "dich-vong", street: "12 Trần Thái Tông", label: "Nhà riêng", isDefault: false })).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
  });

  it("treats a session stored without an expiry (older data) as signed out", async () => {
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    const raw = JSON.parse(fx.storage.getItem(DB_STORAGE_KEY)!);
    raw.session = { userId: DEMO_USER.id };
    fx.storage.setItem(DB_STORAGE_KEY, JSON.stringify(raw));
    expect(await getSession()).toBeNull();
  });

  it("seeds the demo account into an older stored database that has no users", async () => {
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    const raw = JSON.parse(fx.storage.getItem(DB_STORAGE_KEY)!);
    delete raw.users;
    fx.storage.setItem(DB_STORAGE_KEY, JSON.stringify(raw));
    expect(readDb().users.map((u) => u.id)).toEqual([DEMO_USER.id]);
  });
});

describe("profile", () => {
  it("requires a session", async () => {
    await expect(getProfile()).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
    await expect(updateProfile({ name: "Ai Đó", phone: "0912345678" })).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
  });

  it("updates name, phone, gender and birth date but never the email", async () => {
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    const updated = await updateProfile({ name: "  Nguyễn  Anh ", phone: "0911 222 333", gender: "FEMALE", birthDate: "1995-03-20", ...({ email: "hack@example.vn" } as object) } as never);
    expect(updated).toMatchObject({ name: "Nguyễn Anh", phone: "0911222333", gender: "FEMALE", birthDate: "1995-03-20", email: DEMO_USER.email });
    expect(await getProfile()).toEqual(updated);
    expect((await getSession())?.name).toBe("Nguyễn Anh");
  });

  it("clears gender and birth date when they are left empty", async () => {
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    await updateProfile({ name: "Nguyễn Anh", phone: DEMO_USER.phone, gender: "MALE", birthDate: "1990-01-01" });
    const cleared = await updateProfile({ name: "Nguyễn Anh", phone: DEMO_USER.phone, birthDate: "" });
    expect(cleared.gender).toBeUndefined();
    expect(cleared.birthDate).toBeUndefined();
  });

  it("keeps the same phone for its owner but rejects someone else's", async () => {
    await signUp(input);
    await expect(updateProfile({ name: "Văn B", phone: input.phone })).resolves.toMatchObject({ phone: input.phone });
    await expect(updateProfile({ name: "Văn B", phone: DEMO_USER.phone })).rejects.toMatchObject({ code: "PHONE_TAKEN", details: { fields: { phone: expect.any(String) } } });
  });

  it("rejects invalid values per field and a birth date in the future", async () => {
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    await expect(updateProfile({ name: "", phone: "12", birthDate: "2999-01-01" })).rejects.toMatchObject({
      code: "VALIDATION_FAILED",
      details: { fields: { name: expect.any(String), phone: expect.any(String), birthDate: expect.any(String) } },
    });
  });

  it("never exposes credentials in the profile or session", async () => {
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    expect(JSON.stringify(await getProfile())).not.toMatch(/passwordHash|passwordSalt/);
    expect(JSON.stringify(await getSession())).not.toMatch(/passwordHash|passwordSalt/);
  });
});

describe("address books of new accounts", () => {
  it("a new account has its own empty book and cannot see the demo user's", async () => {
    await signUp(input);
    expect(await listAddresses()).toEqual([]);
    await signOut();
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    expect(await listAddresses()).toHaveLength(2);
  });
});
