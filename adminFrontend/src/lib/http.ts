import { adminFetch } from "./adminFetch";

/** Admin API ka HTTP error - status aur server ka message ke saath. */
export class ApiError extends Error {
  readonly status: number;
  readonly body: unknown;

  constructor(status: number, message: string, body?: unknown) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.body = body;
  }
}

/** Jawab se error message (na ho to fallback). */
function messageFrom(body: unknown, fallback: string): string {
  if (body && typeof body === "object") {
    const b = body as Record<string, unknown>;
    for (const key of ["message", "error", "detail"]) {
      if (typeof b[key] === "string" && b[key]) return b[key] as string;
    }
  }
  return fallback;
}

/** Body JSON ya text. */
async function parseBody(res: Response): Promise<unknown> {
  if (res.status === 204) return null;
  const text = await res.text();
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
}

/** RequestOptions ka shape. */
export interface RequestOptions {
  method?: "GET" | "POST" | "PUT" | "PATCH" | "DELETE";
  body?: unknown;
  signal?: AbortSignal;
  /** Server message na de to ye message. */
  errorMessage?: string;
}

/**
 * `adminFetch` se admin API call karo (cookie session, 401 / 403 pe refresh)
 * aur JSON body lautao, warna `ApiError` phenko.
 */
export async function apiRequest<T = unknown>(
  path: string,
  options: RequestOptions = {},
): Promise<T> {
  const { method = "GET", body, signal, errorMessage } = options;
  const init: RequestInit = { method, signal };
  if (body !== undefined) {
    init.headers = { "Content-Type": "application/json" };
    init.body = JSON.stringify(body);
  }
  const res = await adminFetch(path, init);
  const data = await parseBody(res);
  if (!res.ok) {
    throw new ApiError(
      res.status,
      messageFrom(data, errorMessage ?? `Request failed (${res.status})`),
      data,
    );
  }
  return data as T;
}

export const apiGet = <T>(path: string, signal?: AbortSignal) =>
  apiRequest<T>(path, { signal });

/** `path?a=1&b=2` banao, khaali values chhod ke. Har list view "ALL" ko 'koi filter nahi' maanta hai. */
export function withQuery(
  path: string,
  params: Record<string, string | number | boolean | null | undefined>,
): string {
  const qs = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === null || value === "") continue;
    qs.set(key, String(value));
  }
  const s = qs.toString();
  return s ? `${path}?${s}` : path;
}

/** List endpoint ka ek page (backend ke `format_paginated_response` se ek jaisa shape). */
export interface Page<T> {
  rows: T[];
  total: number;
  page: number;
  size: number;
  meta: {
    totalCount?: number;
    activeCount?: number;
    blockedCount?: number;
    deletedCount?: number;
  };
}

/** Kisi bhi page shape ko Page<T> me badlo. */
export function toPage<T>(data: unknown, page: number, size: number): Page<T> {
  /** Body ka shape. */
  type Body = {
    content?: T[];
    data?: T[] | { content?: T[]; paginationMetaData?: Page<T>["meta"] };
    paginationMetaData?: Page<T>["meta"];
    metadata?: Page<T>["meta"];
    totalElements?: number;
    totalCount?: number;
  };
  const d = (data ?? {}) as Body;
  const nested = d.data && !Array.isArray(d.data) ? d.data : undefined;
  const rows: T[] = Array.isArray(data)
    ? (data as T[])
    : (d.content ?? nested?.content ?? (Array.isArray(d.data) ? d.data : []));
  const meta: Page<T>["meta"] =
    d.paginationMetaData ?? nested?.paginationMetaData ?? d.metadata ?? {};
  const metaTotal = Number(meta.totalCount ?? d.totalElements ?? d.totalCount);
  let total: number;
  if (
    Number.isFinite(metaTotal) &&
    metaTotal >= 0 &&
    !(metaTotal === 0 && rows.length > 0)
  ) {
    total = metaTotal;
  } else if (rows.length < size) {
    total = page * size + rows.length;
  } else {
    // Total pata nahi aur page bhara hai - ek aur page ho sakta hai.
    total = (page + 2) * size;
  }
  return { rows, total, page, size, meta };
}

/** List endpoint ka ek page lao. */
export async function fetchPage<T>(
  path: string,
  params: Record<string, string | number | boolean | null | undefined>,
  signal?: AbortSignal,
): Promise<Page<T>> {
  const page = Number(params.page ?? 0);
  const size = Number(params.size ?? 20);
  const data = await apiGet<unknown>(withQuery(path, params), signal);
  return toPage<T>(data, page, size);
}
