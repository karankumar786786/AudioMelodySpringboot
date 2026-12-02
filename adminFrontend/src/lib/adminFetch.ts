"use client";

/**
 * Admin API ko call karne wala fetch wrapper.
 * Login HttpOnly `admin_session` / `refresh_session` cookies se hota hai jo
 * backend login pe lagata hai (credentials: "include"); session IDs JavaScript me na save hoti hain
 * na padhi ja sakti hain. 401 / 403 pe session apne aap refresh.
 */

const apiBase = process.env.NEXT_PUBLIC_API_URL || "http://localhost:8000";

/** Backend ko batao ki ye cookie wala web client hai (JSON me session IDs mat bhejo). */
export const ADMIN_WEB_HEADERS = { "X-Admin-Client": "web" } as const;

/** Purane versions localStorage me session IDs in keys me rakhte the. */
const LEGACY_SESSION_KEYS = [
  "admin_session_id",
  "admin_refresh_session_id",
  "admin_token",
  "admin_refresh_token",
] as const;

/** ADMIN_USER_KEY component (kaam upar file header me). */
export const ADMIN_USER_KEY = "admin_user";

/** Purane versions ki localStorage session IDs hatao. Session cookies me hai. */
export function clearLegacyAdminTokens(): void {
  if (typeof window === "undefined") return;
  for (const key of LEGACY_SESSION_KEYS) localStorage.removeItem(key);
}

/** Request headers me X-Admin-Client: web jodo. */
export function withAdminHeaders(init?: HeadersInit): Headers {
  const headers = new Headers(init);
  for (const [key, value] of Object.entries(ADMIN_WEB_HEADERS))
    headers.set(key, value);
  return headers;
}

let refreshPromise: Promise<boolean> | null = null;

/** Local state saaf, backend se session band + cookies saaf karwao, aur login pe bhejo. */
export function clearAdminSession(): void {
  if (typeof window === "undefined") return;
  clearLegacyAdminTokens();
  localStorage.removeItem(ADMIN_USER_KEY);

  fetch(`${apiBase}/auth/logout`, {
    method: "POST",
    headers: withAdminHeaders(),
    credentials: "include",
  }).catch(() => {});

  // auth-context ko event bhejo - React state saaf kare
  window.dispatchEvent(new Event("admin:session-expired"));

  // Protected page pe ho to login pe bhejo
  if (window.location.pathname !== "/") {
    window.location.href = "/";
  }
}

/** HttpOnly refresh cookie se naya session. Safal = true. */
export function refreshAdminSession(): Promise<boolean> {
  if (!refreshPromise) {
    refreshPromise = (async () => {
      try {
        const res = await fetch(`${apiBase}/auth/refresh-token`, {
          method: "POST",
          headers: withAdminHeaders({ "Content-Type": "application/json" }),
          body: JSON.stringify({}),
          credentials: "include",
        });
        return res.ok;
      } catch {
        return false;
      }
    })().finally(() => {
      refreshPromise = null;
    });
  }
  return refreshPromise;
}

/** Admin API fetch: cookies ke saath, 401 / 403 pe refresh + dobara. */
export async function adminFetch(
  input: RequestInfo | URL,
  init?: RequestInit,
): Promise<Response> {
  let url = input.toString();

  // Relative path ke aage API base URL lagao
  if (!url.startsWith("http://") && !url.startsWith("https://")) {
    url = `${apiBase}${url.startsWith("/") ? "" : "/"}${url}`;
  }

  /** Asli fetch call. */
  const doFetch = () =>
    fetch(url, {
      credentials: "include",
      ...init,
      headers: withAdminHeaders(init?.headers),
    });

  const response = await doFetch();

  // 401 / 403 aaya aur auth endpoint nahi - session refresh karke dobara
  if (
    (response.status === 401 || response.status === 403) &&
    !url.includes("/auth/")
  ) {
    const refreshed = await refreshAdminSession();

    if (refreshed) {
      const retryResponse = await doFetch();

      // Dobara bhi 401 / 403 - login pe bhejo
      if (retryResponse.status === 401 || retryResponse.status === 403) {
        clearAdminSession();
      }
      return retryResponse;
    }

    // Refresh fail - session saaf aur login pe
    clearAdminSession();
    return response;
  }

  return response;
}
