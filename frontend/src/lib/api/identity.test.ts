import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { validateAddressInput } from "./addressValidation";
import { createAddress, deleteAddress, getSession, listAddresses, setDefaultAddress, signIn, signOut, updateAddress } from "./identity";
import { setup, teardown } from "./testkit";
import { DEMO_PASSWORD, DEMO_USER } from "../mock/users";
import type { AddressInput } from "../models/identity";

const valid: AddressInput = {
  recipient: "Trần Văn B",
  phone: "0912345678",
  provinceCode: "da-nang",
  districtCode: "hai-chau",
  wardCode: "thach-thang",
  street: "25 Bạch Đằng",
  label: "Nhà riêng",
  isDefault: false,
};

afterEach(teardown);

describe("mock session", () => {
  beforeEach(async () => void (await setup({ signedIn: false })));

  it("starts signed out, signs in the seeded demo user and signs out", async () => {
    expect(await getSession()).toBeNull();
    const session = await signIn({ identifier: ` ${DEMO_USER.email.toUpperCase()} `, password: DEMO_PASSWORD });
    expect(session).toMatchObject({ userId: DEMO_USER.id, name: DEMO_USER.name, role: "CUSTOMER" });
    expect((await getSession())?.userId).toBe(DEMO_USER.id);
    await signOut();
    expect(await getSession()).toBeNull();
  });

  it("rejects wrong credentials with a typed error", async () => {
    await expect(signIn({ identifier: DEMO_USER.email, password: "sai" })).rejects.toMatchObject({ code: "INVALID_CREDENTIALS" });
    await expect(signIn({ identifier: "ai-do@example.vn", password: DEMO_PASSWORD })).rejects.toMatchObject({ code: "INVALID_CREDENTIALS" });
    expect(await getSession()).toBeNull();
  });

  it("keeps the address book behind sign-in", async () => {
    expect(await listAddresses()).toEqual([]);
    await expect(createAddress(valid)).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
  });
});

describe("address book", () => {
  beforeEach(async () => void (await setup()));

  it("seeds the demo user with two addresses, the default first", async () => {
    const book = await listAddresses();
    expect(book).toHaveLength(2);
    expect(book[0].isDefault).toBe(true);
    expect(book.filter((a) => a.isDefault)).toHaveLength(1);
  });

  it("adds an address (not default unless asked) with names derived from the dataset", async () => {
    const created = await createAddress(valid);
    expect(created).toMatchObject({ province: "Đà Nẵng", district: "Quận Hải Châu", ward: "Phường Thạch Thang", isDefault: false });
    expect(await listAddresses()).toHaveLength(3);
  });

  it("making a new address the default demotes the previous default", async () => {
    const created = await createAddress({ ...valid, isDefault: true });
    const book = await listAddresses();
    expect(book[0].id).toBe(created.id);
    expect(book.filter((a) => a.isDefault)).toHaveLength(1);
  });

  it("setDefaultAddress moves the default", async () => {
    const [, second] = await listAddresses();
    await setDefaultAddress(second.id);
    const book = await listAddresses();
    expect(book[0].id).toBe(second.id);
    expect(book.filter((a) => a.isDefault)).toHaveLength(1);
  });

  it("edits an address in place and keeps a default default", async () => {
    const [first] = await listAddresses();
    const edited = await updateAddress(first.id, { ...valid, isDefault: false });
    expect(edited.id).toBe(first.id);
    expect(edited.recipient).toBe("Trần Văn B");
    expect(edited.isDefault).toBe(true);
  });

  it("deleting the default promotes another; deleting the last leaves an empty book", async () => {
    const [first, second] = await listAddresses();
    await deleteAddress(first.id);
    expect((await listAddresses())[0]).toMatchObject({ id: second.id, isDefault: true });
    await deleteAddress(second.id);
    expect(await listAddresses()).toEqual([]);
    await expect(deleteAddress(second.id)).rejects.toMatchObject({ code: "INVALID_ADDRESS" });
  });

  it("the first address added to an empty book becomes the default", async () => {
    for (const a of await listAddresses()) await deleteAddress(a.id);
    const created = await createAddress(valid);
    expect(created.isDefault).toBe(true);
  });

  it("returns field errors in a typed VALIDATION_FAILED error", async () => {
    await expect(createAddress({ ...valid, phone: "123", street: "" })).rejects.toMatchObject({
      code: "VALIDATION_FAILED",
      details: { fields: { phone: expect.any(String), street: expect.any(String) } },
    });
    expect(await listAddresses()).toHaveLength(2);
  });
});

describe("validateAddressInput", () => {
  it("accepts a valid address", () => expect(validateAddressInput(valid)).toEqual({}));

  it.each([
    ["0912345678", true],
    ["0123456789", true],
    ["912345678", false],
    ["1912345678", false],
    ["09123456789", false],
    ["091234567", false],
    ["0912 345 678", false],
    ["09123abcde", false],
    ["", false],
  ])("phone %j valid=%s", (phone, ok) => {
    expect("phone" in validateAddressInput({ ...valid, phone })).toBe(!ok);
  });

  it("flags every empty required field", () => {
    const errors = validateAddressInput({ recipient: "", phone: "", provinceCode: "", districtCode: "", wardCode: "", street: "", label: undefined });
    expect(Object.keys(errors).sort()).toEqual(["label", "phone", "provinceCode", "recipient", "street"]);
  });

  it("requires the district and ward to belong to the chosen province and district", () => {
    expect(validateAddressInput({ ...valid, districtCode: "quan-1" })).toHaveProperty("districtCode");
    expect(validateAddressInput({ ...valid, wardCode: "ben-nghe" })).toHaveProperty("wardCode");
  });
});
