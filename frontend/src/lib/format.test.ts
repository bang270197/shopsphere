import { describe, expect, it } from "vitest";
import { discountPercent, formatSold, formatVnd } from "./format";

describe("formatVnd", () => {
  it("uses dot grouping and a trailing ₫", () => {
    expect(formatVnd(1250000)).toBe("1.250.000₫");
    expect(formatVnd(0)).toBe("0₫");
    expect(formatVnd(59000)).toBe("59.000₫");
  });
  it("rounds to whole dong", () => {
    expect(formatVnd(1999.6)).toBe("2.000₫");
  });
});

describe("discountPercent", () => {
  it("rounds to a whole percent", () => {
    expect(discountPercent(8990000, 7490000)).toBe(17);
    expect(discountPercent(100000, 50000)).toBe(50);
  });
  it("is 0 when there is no real discount", () => {
    expect(discountPercent(100000, 100000)).toBe(0);
    expect(discountPercent(100000, 120000)).toBe(0);
  });
});

describe("formatSold", () => {
  it("keeps small counts and compacts thousands with a decimal comma", () => {
    expect(formatSold(980)).toBe("980");
    expect(formatSold(1200)).toBe("1,2k");
    expect(formatSold(15000)).toBe("15k");
  });
});

describe("formatIsoDate and formatCountdown (0011)", () => {
  it("writes an ISO calendar date day-first without any time zone shift", async () => {
    const { formatIsoDate } = await import("./format");
    expect(formatIsoDate("2026-12-15")).toBe("15/12/2026");
    expect(formatIsoDate("garbage")).toBe("garbage");
  });

  it("counts down as mm:ss, rounding a partial second up and never going negative", async () => {
    const { formatCountdown } = await import("./format");
    expect(formatCountdown(15 * 60_000)).toBe("15:00");
    expect(formatCountdown(14 * 60_000 + 59_001)).toBe("15:00");
    expect(formatCountdown(61_000)).toBe("01:01");
    expect(formatCountdown(1)).toBe("00:01");
    expect(formatCountdown(0)).toBe("00:00");
    expect(formatCountdown(-5000)).toBe("00:00");
  });
});
