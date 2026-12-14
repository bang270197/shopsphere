import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { ActiveFilters, activeChips } from "./ActiveFilters";
import { FilterPanel } from "./FilterPanel";
import { LoadMore } from "./LoadMore";
import { ListingEmpty } from "./ListingEmpty";
import { SortBar } from "./SortBar";
import { parseListingParams } from "../listing-url";
import { CATEGORIES } from "@/lib/mock/catalog-data";

vi.mock("next/navigation", () => ({ useSearchParams: () => new URLSearchParams() }));

const laptop = CATEGORIES.find((c) => c.slug === "laptop")!;
const searchCtx = (raw: Record<string, string>) => ({ basePath: "/tim-kiem", state: parseListingParams(raw), categoryInPath: false });

describe("listing components", () => {
  it("renders removable chips for active filters and a clear-all link", () => {
    const ctx = searchCtx({ q: "may", danh_muc: "laptop", gia_min: "1000000", tinh_trang: "con-hang" });
    const chips = activeChips(ctx.state, laptop, false);
    render(<ActiveFilters ctx={ctx} chips={chips} />);
    expect(screen.getByRole("link", { name: "Bỏ lọc Laptop" })).toHaveAttribute("href", "/tim-kiem?q=may&gia_min=1000000&tinh_trang=con-hang");
    expect(screen.getByRole("link", { name: "Bỏ lọc Từ 1.000.000₫" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Bỏ lọc Còn hàng" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Xóa bộ lọc" })).toHaveAttribute("href", "/tim-kiem?q=may");
  });

  it("renders nothing when no filter is active", () => {
    const ctx = searchCtx({ q: "may" });
    const { container } = render(<ActiveFilters ctx={ctx} chips={activeChips(ctx.state, undefined, false)} />);
    expect(container).toBeEmptyDOMElement();
  });

  it("marks the selected sort and links the others with the sort in the URL", () => {
    render(<SortBar ctx={searchCtx({ q: "a", sap_xep: "moi-nhat" })} />);
    expect(screen.getByRole("link", { name: "Mới nhất" })).toHaveAttribute("aria-current", "true");
    expect(screen.getByRole("link", { name: "Giá thấp đến cao" })).toHaveAttribute("href", "/tim-kiem?q=a&sap_xep=gia-tang");
    expect(screen.getByRole("link", { name: "Phổ biến" })).toHaveAttribute("href", "/tim-kiem?q=a");
  });

  it("shows progress and a load-more link that writes the next page", () => {
    render(<LoadMore ctx={searchCtx({ q: "a" })} shown={12} total={40} />);
    expect(screen.getByText("Đang hiển thị 12 / 40 sản phẩm")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Xem thêm" })).toHaveAttribute("href", "/tim-kiem?q=a&trang=2");
  });

  it("hides load-more once everything is shown", () => {
    render(<LoadMore ctx={searchCtx({})} shown={5} total={5} />);
    expect(screen.queryByRole("link", { name: "Xem thêm" })).not.toBeInTheDocument();
  });

  it("empty state explains, offers to clear filters and links categories", () => {
    render(<ListingEmpty clearHref="/tim-kiem?q=x" query="x" categories={CATEGORIES} />);
    expect(screen.getByRole("heading", { name: "Không tìm thấy sản phẩm cho “x”" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Xóa bộ lọc" })).toHaveAttribute("href", "/tim-kiem?q=x");
    expect(screen.getAllByRole("link").filter((a) => a.getAttribute("href")?.startsWith("/danh-muc/"))).toHaveLength(8);
  });

  it("filter panel on a category page lists subcategories with counts and keeps hidden params in the price form", () => {
    const ctx = { basePath: "/danh-muc/laptop", state: parseListingParams({ tinh_trang: "con-hang", gia_min: "5" }), categoryInPath: true };
    const { container } = render(
      <FilterPanel ctx={ctx} categories={CATEGORIES} category={laptop} facets={{ categories: { laptop: 5 }, subcategories: { "laptop-gaming": 1 } }} idPrefix="t" />,
    );
    expect(screen.getByRole("link", { name: /Laptop gaming/ })).toHaveAttribute("href", "/danh-muc/laptop?nhom=laptop-gaming&gia_min=5&tinh_trang=con-hang");
    expect(container.querySelector('input[name="tinh_trang"]')).toHaveValue("con-hang");
    expect(container.querySelector('input[name="gia_min"][type="number"]')).toHaveValue(5);
    expect(screen.getByRole("link", { name: "Còn hàng" })).toHaveAttribute("aria-current", "true");
  });
});
