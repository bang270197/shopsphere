import { describe, expect, it } from "vitest";
import { slugify } from "./slug";

describe("slugify", () => {
  it("strips Vietnamese diacritics and maps đ", () => {
    expect(slugify("Điện thoại & máy tính bảng")).toBe("dien-thoai-may-tinh-bang");
    expect(slugify("Sách Đắc nhân tâm (bìa mềm)")).toBe("sach-dac-nhan-tam-bia-mem");
  });
});
