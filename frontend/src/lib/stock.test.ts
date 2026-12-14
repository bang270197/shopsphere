import { describe, expect, it } from "vitest";
import { STOCK_STATUS_LABEL } from "./labels/vi";
import { LOW_STOCK_THRESHOLD, getStockStatus } from "./stock";

describe("getStockStatus boundaries", () => {
  it.each([
    [-1, "OUT_OF_STOCK"],
    [0, "OUT_OF_STOCK"],
    [1, "LOW_STOCK"],
    [4, "LOW_STOCK"],
    [5, "IN_STOCK"],
    [6, "IN_STOCK"],
  ] as const)("%i available is %s", (available, status) => {
    expect(getStockStatus(available)).toBe(status);
  });

  it("uses a threshold of 5", () => expect(LOW_STOCK_THRESHOLD).toBe(5));

  it("has a Vietnamese label for every status", () => {
    expect(STOCK_STATUS_LABEL).toEqual({ IN_STOCK: "Còn hàng", LOW_STOCK: "Sắp hết hàng", OUT_OF_STOCK: "Hết hàng" });
  });
});
