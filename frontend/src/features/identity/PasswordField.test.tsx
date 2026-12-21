import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { PasswordField } from "./FormField";

describe("PasswordField eye toggle", () => {
  it("switches the input type, the label, aria-pressed and the icon", () => {
    render(<PasswordField id="pw" label="Mật khẩu" defaultValue="abc" />);
    const input = screen.getByLabelText("Mật khẩu");
    const show = screen.getByRole("button", { name: "Hiện mật khẩu" });
    expect(input).toHaveAttribute("type", "password");
    expect(show).toHaveAttribute("aria-pressed", "false");
    expect(show).toHaveAttribute("aria-controls", "pw");
    expect(show.querySelector("svg")).not.toBeNull();
    expect(show.querySelectorAll("path")).toHaveLength(1);

    fireEvent.click(show);
    const hide = screen.getByRole("button", { name: "Ẩn mật khẩu" });
    expect(input).toHaveAttribute("type", "text");
    expect(hide).toHaveAttribute("aria-pressed", "true");
    // crossed-out eye has the extra slash path
    expect(hide.querySelectorAll("path")).toHaveLength(2);
    expect(hide.textContent).toBe("");
  });

  it("does not submit the surrounding form", () => {
    const onSubmit = vi.fn((e: React.FormEvent) => e.preventDefault());
    render(
      <form onSubmit={onSubmit}>
        <PasswordField id="pw" label="Mật khẩu" />
      </form>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Hiện mật khẩu" }));
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it("keeps the toggle inside the input box when an error shows under the field", () => {
    render(<PasswordField id="pw" label="Mật khẩu" error="Nhập mật khẩu." />);
    const input = screen.getByLabelText("Mật khẩu");
    expect(input).toHaveAccessibleDescription("Nhập mật khẩu.");
    // the toggle and the input share one relative wrapper that excludes the error message
    const wrapper = input.parentElement!;
    expect(wrapper).toContainElement(screen.getByRole("button", { name: "Hiện mật khẩu" }));
    expect(wrapper).not.toContainElement(screen.getByText("Nhập mật khẩu."));
  });
});
