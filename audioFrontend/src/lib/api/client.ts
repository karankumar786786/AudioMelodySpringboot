/** Web app ka API client (axios): HttpOnly cookies se login, offline check, 401 pe token refresh. */
import axios, { type AxiosError, type AxiosRequestConfig } from "axios";

/** Core API ka address (env se). */
export const API_BASE_URL =
  process.env.NEXT_PUBLIC_API_URL || "http://localhost:9090";

/** localStorage se value (server pe chal raha ho to null). */
export function getStoredItem(key: string): string | null {
  if (typeof window === "undefined") return null;
  return localStorage.getItem(key);
}

function readCookieValue(name: string): string | null {
  if (typeof document === "undefined") return null;
  const escaped = name.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  const match = document.cookie.match(new RegExp(`(?:^|;\\s*)${escaped}=([^;]+)`));
  return match ? decodeURIComponent(match[1]) : null;
}

/** Browser ka device id - .one-org.me cookie ko prefer karo (www vs apex sync), warna localStorage / UUID. */
export function getDeviceId(): string {
  if (typeof window === "undefined") {
    return "server-device";
  }
  const cookieDeviceId = readCookieValue("melody_device_id");
  if (cookieDeviceId && cookieDeviceId.trim()) {
    const clean = cookieDeviceId.trim();
    if (localStorage.getItem("melody_device_id") !== clean) {
      localStorage.setItem("melody_device_id", clean);
    }
    return clean;
  }
  let deviceId = localStorage.getItem("melody_device_id");
  if (!deviceId) {
    if (
      typeof crypto !== "undefined" &&
      typeof crypto.randomUUID === "function"
    ) {
      deviceId = crypto.randomUUID();
    } else {
      deviceId = `dev_${Math.random().toString(36).substring(2, 12)}_${Date.now()}`;
    }
    localStorage.setItem("melody_device_id", deviceId);
  }
  return deviceId;
}

/**
 * Login tokens API ki set ki HttpOnly cookies me rehte hain (melody_access / melody_refresh);
 * JavaScript unhe kabhi nahi dekhta. Ye header API ko batata hai ki cookie auth use karo, aur
 * custom header hone se CORS preflight hota hai (CSRF se bachaav).
 */
export const WEB_CLIENT_HEADERS = { "X-Melody-Client": "web" } as const;

const USER_KEY = "system_user";

export const sessionStorageKeys = { USER_KEY };

export const tokenStorage = {
  /**
   * Ye browser khud ko logged-in maanta hai ya nahi. Cache wala (secret nahi) profile hi
   * nishaan hai, kyunki cookies padh nahi sakte; asli faisla API ka.
   */
  hasSession: (): boolean => {
    if (typeof window === "undefined") return false;
    return Boolean(localStorage.getItem(USER_KEY));
  },
  clearTokens: (): void => {
    if (typeof window === "undefined") return;
    localStorage.removeItem(USER_KEY);
    notifySessionCleared();
  },
};

/** Poore app ko "session khatam" event bhejo. */
export function notifySessionCleared(): void {
  if (typeof window !== "undefined") {
    window.dispatchEvent(new Event("session:cleared"));
  }
}

/** Saved session ki jaankari hatao. */
export function clearSessionStorage(): void {
  tokenStorage.clearTokens();
}

/**
 * Ek hi Axios client poore app ke liye.
 * API ki HttpOnly cookies se login (withCredentials), aur
 * base URL + request / response interceptors.
 */
export const apiClient = axios.create({
  baseURL: API_BASE_URL,
  timeout: 15000,
  withCredentials: true,
  headers: {
    "Content-Type": "application/json",
    ...WEB_CLIENT_HEADERS,
  },
});

// Request interceptor: offline check
apiClient.interceptors.request.use(async (config) => {
  if (typeof navigator !== "undefined" && !navigator.onLine) {
    const offlineErr = new Error("Device is offline");
    (offlineErr as any).isOffline = true;
    (offlineErr as any).status = 0;
    return Promise.reject(offlineErr);
  }

  return config;
});

// 401 pe apne aap token refresh (baaki requests line me)
let isRefreshing = false;
let failedQueue: Array<{
  resolve: (value?: any) => void;
  reject: (reason?: any) => void;
}> = [];

/** Refresh ka intezaar kar rahi requests: safal ho to aage, warna error. */
const processQueue = (error: any, success = false) => {
  failedQueue.forEach((prom) => {
    if (success) {
      prom.resolve();
    } else {
      prom.reject(error);
    }
  });
  failedQueue = [];
};

/** Login / signup page pe bhejo (pehle se wahan na ho to). */
function redirectToLogin(): void {
  if (typeof window !== "undefined") {
    const path = window.location.pathname;
    if (path !== "/signup" && path !== "/login" && path !== "/") {
      window.location.replace("/signup?session_expired=1");
    }
  }
}

/** Refresh ka result: safal, auth error, ya network error. */
export interface RefreshResult {
  success: boolean;
  isAuthError: boolean;
  isNetworkError: boolean;
  error?: any;
}

apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const originalRequest = error.config as AxiosRequestConfig & {
      _retry?: boolean;
    };
    const status = error.response?.status;
    // Sirf 401 pe refresh (403 pe kabhi nahi - wo permission error hai)
    const isAuthFailure = status === 401;
    const isAuthEndpoint =
      originalRequest?.url?.includes("/auth/") ||
      originalRequest?.url?.includes("/api/user/sessions/logout");

    if (
      isAuthFailure &&
      !isAuthEndpoint &&
      originalRequest &&
      !originalRequest._retry
    ) {
      if (isRefreshing) {
        return new Promise((resolve, reject) => {
          failedQueue.push({ resolve, reject });
        })
          .then(() => apiClient(originalRequest))
          .catch((err) => Promise.reject(err));
      }

      originalRequest._retry = true;
      isRefreshing = true;

      try {
        const refreshResult = await refreshAccessToken();
        if (refreshResult.success) {
          processQueue(null, true);
          return apiClient(originalRequest);
        }

        // Tokens SIRF tab hatao aur login pe bhejo jab auth server saaf mana kare
        if (refreshResult.isAuthError) {
          processQueue(error, false);
          tokenStorage.clearTokens();
          redirectToLogin();
          return Promise.reject(error);
        }

        // Network ke jhatke, connection tootna ya timeout pe:
        // User ko logout MAT karo! Session rakho aur network error lautao.
        processQueue(refreshResult.error || error, false);
        return Promise.reject(refreshResult.error || error);
      } catch (refreshErr) {
        processQueue(refreshErr, false);
        return Promise.reject(refreshErr);
      } finally {
        isRefreshing = false;
      }
    }

    return Promise.reject(error);
  },
);

const LAST_REFRESH_KEY = "melody_last_refresh_at";
const CROSS_TAB_FRESH_MS = 5000;
let inFlightRefresh: Promise<RefreshResult> | null = null;

function recentlyRefreshedByAnotherTab(): boolean {
  if (typeof window === "undefined") return false;
  const raw = localStorage.getItem(LAST_REFRESH_KEY);
  const ts = raw ? Number(raw) : 0;
  return Number.isFinite(ts) && ts > 0 && Date.now() - ts < CROSS_TAB_FRESH_MS;
}

function markRefreshedNow(): void {
  if (typeof window === "undefined") return;
  localStorage.setItem(LAST_REFRESH_KEY, String(Date.now()));
}

/**
 * Backend se session refresh (single-flight per tab + Web Locks across tabs).
 * Refresh token HttpOnly cookie me jaata hai aur API jawab me dono cookies badal deta hai.
 * Network jhatkon me session nahi mitata; session clearing caller centrally karta hai.
 */
export async function refreshAccessToken(): Promise<RefreshResult> {
  if (inFlightRefresh) {
    return inFlightRefresh;
  }

  const executeLocked = async (): Promise<RefreshResult> => {
    const run = async (): Promise<RefreshResult> => {
      // If another tab just finished refreshing while we waited for the lock, reuse the fresh cookie
      if (recentlyRefreshedByAnotherTab()) {
        return { success: true, isAuthError: false, isNetworkError: false };
      }
      return performRefreshRequest();
    };

    if (
      typeof navigator !== "undefined" &&
      navigator.locks &&
      typeof navigator.locks.request === "function"
    ) {
      return navigator.locks.request("melody-auth-refresh", run);
    }
    return run();
  };

  inFlightRefresh = executeLocked().finally(() => {
    inFlightRefresh = null;
  });
  return inFlightRefresh;
}

async function performRefreshRequest(): Promise<RefreshResult> {
  try {
    const deviceId = getDeviceId();

    // Jaldi check: device bilkul offline ho to na try na mitao
    if (typeof navigator !== "undefined" && !navigator.onLine) {
      return { success: false, isAuthError: false, isNetworkError: true };
    }

    // Chhoti gadbad (jaise WiFi connect hone ki der) pe ek baar dobara
    for (let attempt = 1; attempt <= 2; attempt++) {
      try {
        await axios.post(
          `${API_BASE_URL}/auth/refresh-token`,
          { deviceId },
          {
            timeout: 15000,
            withCredentials: true,
            headers: { "Content-Type": "application/json", ...WEB_CLIENT_HEADERS },
          },
        );
        markRefreshedNow();
        return { success: true, isAuthError: false, isNetworkError: false };
      } catch (err: any) {
        const status = err.response?.status;
        const isExplicitAuthFailure =
          status === 401 ||
          (status === 400 &&
            err.response?.data?.message?.toLowerCase().includes("token"));

        if (isExplicitAuthFailure) {
          // Do not clear tokens directly inside helper; let centralized caller handle logout
          return {
            success: false,
            isAuthError: true,
            isNetworkError: false,
            error: err,
          };
        }

        // Connection reset, timeout ya DNS / network dikkat
        const isNetwork =
          !err.response ||
          err.code === "ECONNABORTED" ||
          err.code === "ERR_NETWORK" ||
          err.message?.includes("Network Error") ||
          err.message?.includes("timeout");

        if (attempt === 1 && isNetwork) {
          await new Promise((resolve) => setTimeout(resolve, 800));
          continue;
        }

        // Session mitaye bina network error lautao!
        return {
          success: false,
          isAuthError: false,
          isNetworkError: true,
          error: err,
        };
      }
    }

    return { success: false, isAuthError: false, isNetworkError: true };
  } catch (err: any) {
    return {
      success: false,
      isAuthError: false,
      isNetworkError: true,
      error: err,
    };
  }
}

/**
 * Axios client pe bana ek common request function.
 * Options ek jaise karke response ka data (body) seedha lautata hai.
 */
export async function request<T = any>(
  endpoint: string,
  options: any = {},
): Promise<T> {
  const method = (options.method || "GET").toUpperCase();
  let data = options.data;
  if (!data && options.body) {
    if (typeof options.body === "string") {
      try {
        data = JSON.parse(options.body);
      } catch {
        data = options.body;
      }
    } else {
      data = options.body;
    }
  }

  const response = await apiClient.request<T>({
    url: endpoint,
    method,
    data,
    headers: options.headers,
    params: options.params,
  });

  return (response.data !== undefined ? response.data : {}) as T;
}

/** Server ka page wala jawab -> app ka { data, pagination } shape (page 1 se shuru). */
export function formatPaginated<T>(res: any) {
  const content = res.content || (Array.isArray(res) ? res : res.data || []);
  const page = res.page !== undefined ? res.page : 0;
  const size = res.size !== undefined ? res.size : content.length;
  const total =
    res.paginationMetaData?.activeCount ||
    res.paginationMetaData?.totalCount ||
    content.length;

  return {
    data: {
      data: content as T[],
      pagination: {
        page: page + 1,
        limit: size,
        total,
        hasNext: content.length >= size && (page + 1) * size < total,
      },
    },
  };
}
