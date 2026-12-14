import { describe, expect, it } from "vitest";
import { safeNextPath, signInHref, signInLink, signUpHref } from "./safeNext";

describe("safeNextPath", () => {
  it.each([
    ["/thanh-toan", "/thanh-toan"],
    ["/don-hang/SS202612120001", "/don-hang/SS202612120001"],
    ["/tim-kiem?q=ao", "/tim-kiem?q=ao"],
    [undefined, "/"],
    ["", "/"],
    ["https://evil.example", "/"],
    ["//evil.example", "/"],
    ["/\\evil.example", "/"],
    ["javascript:alert(1)", "/"],
    ["thanh-toan", "/"],
    ["/\tevil", "/"],
    ["/dang-nhap?next=/", "/"],
    ["/dang-ky", "/"],
    ["/dang-nhap-lai", "/dang-nhap-lai"],
    ["/tai-khoan/dia-chi", "/tai-khoan/dia-chi"],
  ])("%j -> %s", (input, expected) => expect(safeNextPath(input)).toBe(expected));

  it("uses the given fallback for unsafe values", () => {
    expect(safeNextPath("//evil.example", "/tai-khoan")).toBe("/tai-khoan");
    expect(safeNextPath(undefined, "/tai-khoan")).toBe("/tai-khoan");
    expect(safeNextPath("/thanh-toan", "/tai-khoan")).toBe("/thanh-toan");
  });

  it("keeps only a safe destination in the cross links", () => {
    expect(signUpHref("/thanh-toan")).toBe("/dang-ky?next=%2Fthanh-toan");
    expect(signUpHref("//evil.example")).toBe("/dang-ky");
    expect(signInLink("/thanh-toan")).toBe("/dang-nhap?next=%2Fthanh-toan");
    expect(signInLink(undefined)).toBe("/dang-nhap");
  });

  it("builds the sign-in link with an encoded next", () => expect(signInHref("/thanh-toan")).toBe("/dang-nhap?next=%2Fthanh-toan"));
});
