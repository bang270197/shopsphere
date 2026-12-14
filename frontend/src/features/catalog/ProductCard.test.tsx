import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { Product } from "@/lib/models/catalog";
import { ProductCard } from "./ProductCard";

const base: Product = {
  id: "p999",
  slug: "ao-thun-thu",
  name: "Áo thun thử",
  brand: "Test",
  categorySlug: "thoi-trang",
  subcategorySlug: "thoi-trang-nam",
  sku: "BAS-00001",
  images: [{ alt: "a" }, { alt: "b" }, { alt: "c" }],
  specs: [],
  createdAt: "2026-12-01",
  description: "Mô tả",
  price: 200000,
  salePrice: 150000,
  soldCount: 1200,
  stock: 20,
};

describe("ProductCard", () => {
  it("shows VND prices, discount badge and sold count, linking to the product", () => {
    render(<ProductCard product={base} />);
    expect(screen.getByText("150.000₫")).toBeInTheDocument();
    expect(screen.getByText(/200\.000₫/)).toBeInTheDocument();
    expect(screen.getByText(/-25%/)).toBeInTheDocument();
    expect(screen.getByText("Đã bán 1,2k")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Áo thun thử" })).toHaveAttribute("href", "/san-pham/ao-thun-thu");
  });

  it("flags low stock and out of stock", () => {
    const { rerender } = render(<ProductCard product={{ ...base, stock: 3 }} />);
    expect(screen.getByText("Sắp hết hàng")).toBeInTheDocument();
    rerender(<ProductCard product={{ ...base, stock: 0 }} />);
    expect(screen.getByText("Hết hàng")).toBeInTheDocument();
  });
});
