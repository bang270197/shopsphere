import { afterEach, describe, expect, it, vi } from "vitest";
import { devToolsEnabled, isMockAdapter, simulationToolsEnabled } from "./adapterMode";

afterEach(() => vi.unstubAllEnvs());

describe("adapter mode", () => {
  it("is the mock unless NEXT_PUBLIC_API_ADAPTER=real", () => {
    expect(isMockAdapter()).toBe(true);
    vi.stubEnv("NEXT_PUBLIC_API_ADAPTER", "mock");
    expect(isMockAdapter()).toBe(true);
    vi.stubEnv("NEXT_PUBLIC_API_ADAPTER", "real");
    expect(isMockAdapter()).toBe(false);
  });

  it("simulation tools need the mock adapter and a non-production build", () => {
    expect(simulationToolsEnabled()).toBe(true);
    vi.stubEnv("NEXT_PUBLIC_API_ADAPTER", "real");
    expect(simulationToolsEnabled()).toBe(false);
    vi.stubEnv("NEXT_PUBLIC_API_ADAPTER", "mock");
    vi.stubEnv("NODE_ENV", "production");
    expect(simulationToolsEnabled()).toBe(false);
  });

  it("dev tools (the gallery) are off in production", () => {
    expect(devToolsEnabled()).toBe(true);
    vi.stubEnv("NODE_ENV", "production");
    expect(devToolsEnabled()).toBe(false);
  });
});
