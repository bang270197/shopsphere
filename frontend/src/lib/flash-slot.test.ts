import { describe, expect, it } from "vitest";
import { clockParts, secondsLeftInSlot } from "./flash-slot";

describe("flash slot", () => {
  it("counts down to the next even hour", () => {
    expect(secondsLeftInSlot(new Date(2026, 11, 12, 13, 30, 0))).toBe(30 * 60);
    expect(secondsLeftInSlot(new Date(2026, 11, 12, 14, 0, 0))).toBe(2 * 3600);
  });
  it("formats clock parts", () => {
    expect(clockParts(3725)).toEqual({ h: "01", m: "02", s: "05" });
  });
});
