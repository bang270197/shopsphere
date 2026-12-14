import { describe, expect, it } from "vitest";
import { STAFF_PATH, buildStaffHref, hasActiveStaffFilters, parseStaffSearch, staffAccountHref, staffListHrefFromParam, toStaffQuery } from "./staffUrl";

const parse = (query: string) => parseStaffSearch(new URLSearchParams(query));

describe("staff list URL state", () => {
  it("defaults to everything", () => {
    expect(parse("")).toEqual({ q: "" });
    expect(hasActiveStaffFilters(parse(""))).toBe(false);
    expect(toStaffQuery(parse(""))).toEqual({});
  });

  it("reads search, role and status", () => {
    expect(parse("q=thu%20h%C3%A0&vai-tro=quan-tri&trang-thai=vo-hieu")).toEqual({ q: "thu hà", role: "ADMIN", active: false });
    expect(parse("vai-tro=nhan-vien&trang-thai=hoat-dong")).toEqual({ q: "", role: "STAFF", active: true });
    expect(toStaffQuery(parse("q=a&vai-tro=nhan-vien&trang-thai=vo-hieu"))).toEqual({ q: "a", role: "STAFF", active: false });
  });

  it("ignores unknown values", () => {
    expect(parse("vai-tro=root&trang-thai=x")).toEqual({ q: "" });
  });

  it("builds a shareable address and leaves defaults out", () => {
    expect(buildStaffHref({ q: "" })).toBe(STAFF_PATH);
    expect(buildStaffHref({ q: " a " }, { role: "ADMIN", active: true })).toBe("/admin/nhan-vien?q=a&vai-tro=quan-tri&trang-thai=hoat-dong");
    const state = parse("q=a&vai-tro=quan-tri");
    expect(parse(buildStaffHref(state).split("?")[1])).toEqual(state);
  });

  it("links to an account and back, rebuilding only known filters", () => {
    expect(staffAccountHref("s002")).toBe("/admin/nhan-vien/s002");
    expect(staffAccountHref("s002", "?vai-tro=nhan-vien")).toBe("/admin/nhan-vien/s002?from=vai-tro%3Dnhan-vien");
    expect(staffListHrefFromParam("vai-tro=nhan-vien&evil=//x.com")).toBe("/admin/nhan-vien?vai-tro=nhan-vien");
    expect(staffListHrefFromParam(null)).toBe(STAFF_PATH);
  });
});
