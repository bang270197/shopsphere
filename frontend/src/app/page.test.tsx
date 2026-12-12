import { render, screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { SiteHeader } from "@/components/SiteHeader";
import { SiteFooter } from "@/components/SiteFooter";
import HomePage from "./page";

describe("storefront shell", () => {
  it("renders header, hero, empty featured section and footer", () => {
    render(
      <>
        <SiteHeader />
        <HomePage />
        <SiteFooter />
      </>,
    );

    const nav = screen.getByRole("navigation", { name: "Primary" });
    for (const label of ["Products", "Cart", "Account"]) {
      expect(within(nav).getByText(label)).toBeInTheDocument();
    }
    expect(screen.getByRole("heading", { level: 1 })).toHaveTextContent(/check out in minutes/i);
    expect(screen.getByRole("heading", { name: "Featured products" })).toBeInTheDocument();
    expect(screen.getByText("No products to show yet")).toBeInTheDocument();
    expect(screen.getByRole("contentinfo")).toHaveTextContent(/learning project/i);
  });
});
