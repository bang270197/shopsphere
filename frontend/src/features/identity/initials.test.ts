import { describe, expect, it } from "vitest";
import { initials } from "./initials";

describe("initials", () => {
  it.each([
    ["Nguyễn Minh Anh", "NA"],
    ["Trần Văn B", "TB"],
    ["  lê   thị hồng ", "LH"],
    ["Hà", "H"],
    ["Đặng Thùy", "ĐT"],
    ["", "?"],
  ])("%j -> %s", (name, expected) => expect(initials(name)).toBe(expected));
});
