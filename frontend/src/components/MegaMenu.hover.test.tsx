import { act, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HOVER_CLOSE_DELAY_MS, MegaMenu } from "./MegaMenu";

vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

beforeEach(() => vi.useFakeTimers());
afterEach(() => vi.useRealTimers());

const setup = () => {
  const { container } = render(<MegaMenu />);
  return { wrapper: container.firstElementChild as HTMLElement, panel: container.querySelector("#mega-menu-panel") as HTMLElement };
};
const advance = (ms: number) => act(() => void vi.advanceTimersByTime(ms));

describe("MegaMenu hover (bug 0002)", () => {
  it("stays open while the pointer crosses the gap and re-enters the panel", () => {
    const { wrapper, panel } = setup();
    fireEvent.mouseEnter(wrapper);
    expect(panel).toBeVisible();
    fireEvent.mouseLeave(wrapper); // pointer is in the gap between button and panel
    advance(HOVER_CLOSE_DELAY_MS - 50);
    expect(panel).toBeVisible();
    fireEvent.mouseEnter(wrapper); // reaches the panel
    advance(HOVER_CLOSE_DELAY_MS * 2);
    expect(panel).toBeVisible();
  });

  it("closes once the pointer has really left", () => {
    const { wrapper, panel } = setup();
    fireEvent.mouseEnter(wrapper);
    fireEvent.mouseLeave(wrapper);
    advance(HOVER_CLOSE_DELAY_MS + 1);
    expect(panel).not.toBeVisible();
  });

  it("Escape and link click still close immediately", () => {
    const { wrapper, panel } = setup();
    fireEvent.mouseEnter(wrapper);
    fireEvent.keyDown(document, { key: "Escape" });
    expect(panel).not.toBeVisible();
    fireEvent.click(screen.getByRole("button", { name: /Danh mục/ }));
    expect(panel).toBeVisible();
    fireEvent.click(screen.getAllByRole("link")[0]);
    expect(panel).not.toBeVisible();
  });
});
