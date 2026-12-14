import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError, apiFetch, getApiBaseUrl } from ".";

afterEach(() => vi.unstubAllGlobals());

function stubFetch(status: number, body: unknown) {
  const fn = vi.fn().mockResolvedValue(new Response(JSON.stringify(body), { status }));
  vi.stubGlobal("fetch", fn);
  return fn;
}

describe("api client", () => {
  it("defaults the base URL", () => {
    expect(getApiBaseUrl()).toBe("http://localhost:8081/api");
  });

  it("returns parsed JSON on success", async () => {
    const fn = stubFetch(200, { ok: true });
    await expect(apiFetch<{ ok: boolean }>("/ping")).resolves.toEqual({ ok: true });
    expect(fn.mock.calls[0][0]).toBe("http://localhost:8081/api/ping");
  });

  it("throws ApiError carrying {code,message,details}", async () => {
    stubFetch(404, { code: "NOT_FOUND", message: "Missing", details: { id: 1 } });
    await expect(apiFetch("/x")).rejects.toMatchObject({
      name: "ApiError",
      status: 404,
      code: "NOT_FOUND",
      message: "Missing",
      details: { id: 1 },
    });
    stubFetch(500, "oops");
    await expect(apiFetch("/x")).rejects.toBeInstanceOf(ApiError);
  });
});
