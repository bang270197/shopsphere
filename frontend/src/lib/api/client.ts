import { ApiError, isApiErrorBody } from "./errors";

export const DEFAULT_API_BASE_URL = "http://localhost:8080/api";

export function getApiBaseUrl(): string {
  return (process.env.NEXT_PUBLIC_API_BASE_URL ?? DEFAULT_API_BASE_URL).replace(/\/+$/, "");
}

export interface RequestOptions extends Omit<RequestInit, "body"> {
  /** Serialized as JSON when provided. */
  body?: unknown;
}

/**
 * Typed fetch wrapper. Callers supply the response type, which must follow the backend's
 * OpenAPI contract in `../docs/api/`. Non-2xx responses throw `ApiError`.
 */
export async function apiFetch<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { body, headers, ...init } = options;
  const response = await fetch(`${getApiBaseUrl()}${path.startsWith("/") ? path : `/${path}`}`, {
    ...init,
    headers: {
      Accept: "application/json",
      ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
      ...headers,
    },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });

  const payload: unknown = await response.json().catch(() => undefined);

  if (!response.ok) {
    throw new ApiError(
      response.status,
      isApiErrorBody(payload)
        ? payload
        : { code: "UNKNOWN_ERROR", message: `Request failed with status ${response.status}` },
    );
  }

  return payload as T;
}
