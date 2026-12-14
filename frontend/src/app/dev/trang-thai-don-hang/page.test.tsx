import { render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import Page from "./page";

vi.mock("next/link", () => ({ default: ({ href, children }: { href: string; children: React.ReactNode }) => <a href={href}>{children}</a> }));
vi.mock("next/image", () => ({ default: () => null }));

afterEach(() => vi.unstubAllEnvs());

describe("/dev/trang-thai-don-hang", () => {
  it("renders the gallery outside production", () => {
    render(<Page />);
    expect(screen.getByRole("heading", { level: 1, name: "Thư viện trạng thái đơn hàng" })).toBeInTheDocument();
  });

  it("is not found in a production build", () => {
    vi.stubEnv("NODE_ENV", "production");
    expect(() => Page()).toThrow(/NEXT_HTTP_ERROR_FALLBACK;404|NEXT_NOT_FOUND/);
  });
});
