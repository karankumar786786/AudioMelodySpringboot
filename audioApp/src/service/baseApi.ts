/**
 * Core API ka axios client ("api") - app ki saari API calls isi se jaati hain.
 *
 * - Request se pehle: access token (Redux ya SecureStore se) Authorization header me.
 * - GET network error / 5xx pe: thoda ruk ke 2 baar tak dobara.
 * - 401 / 403 pe: refresh token se naya access token lo aur request dobara bhejo; server token mana kare to logout.
 */
import axios, { InternalAxiosRequestConfig } from "axios";
import { store } from "@/store/hook";
import { saveAuthToken, clearAuthToken } from "@/store/authSlice";
import { AuthStore } from "@/storage";
import { Device } from "@/storage/Device";
import { isOnline, reportRequestFailure, reportRequestSuccess } from "./network";

/** Axios config me hamare do extra flags: _retry (refresh ho chuka) aur _networkRetryCount. */
interface CustomRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
  _networkRetryCount?: number;
}

// --- Sirf padhne wali (GET) requests ka retry, har baar thoda zyada ruk ke (backoff) ---
const MAX_NETWORK_RETRIES = 2;
const BASE_RETRY_DELAY_MS = 400;

// Auth ya OTP wali cheez (refresh, login, verify / resend OTP...) kabhi apne aap retry nahi.
const NO_RETRY_PATTERN = /\/auth\/|otp/i;

/** Error retry layak hai? "network" (server tak nahi pahunche), "server" (5xx), ya null (cancel / 4xx). */
function isRetryableFailure(error: any): "network" | "server" | null {
  if (axios.isCancel(error) || error?.code === "ERR_CANCELED") return null;
  const status: number | undefined = error?.response?.status;
  if (!error?.response) return "network"; // timeout, DNS, connection toota - server tak pahunche hi nahi
  if (typeof status === "number" && status >= 500) return "server";
  return null;
}

/** Ye request retry kar sakte hain? Sirf GET, aur auth / OTP wali nahi. */
function canRetry(config: CustomRequestConfig | undefined): config is CustomRequestConfig {
  if (!config) return false;
  if ((config.method ?? "get").toLowerCase() !== "get") return false;
  if (config.url && NO_RETRY_PATTERN.test(config.url)) return false;
  return true;
}

/** Kitna rukna: 400ms * 2^attempt + thoda random (sab phones ek saath retry na karein). */
function backoffDelay(attempt: number): number {
  const exp = BASE_RETRY_DELAY_MS * 2 ** attempt;
  return exp + Math.floor(Math.random() * BASE_RETRY_DELAY_MS);
}

/**
 * GET requests ko network error / 5xx pe dobara try karo (har baar double intezaar: 400ms, 800ms + thoda random).
 * Output: dobara try ka response, ya null jab retry nahi karna (tab error aage jaata hai aur UI ko fail ki khabar).
 */
async function retryIdempotentRequest(error: any) {
  const config = error?.config as CustomRequestConfig | undefined;
  const kind = isRetryableFailure(error);
  if (!kind) return null;
  if (!canRetry(config)) {
    reportRequestFailure(kind);
    return null;
  }

  const attempt = config._networkRetryCount ?? 0;
  // Device offline ho to baar baar try karne ka faayda nahi; net wapas aane par
  // React Query khud dobara fetch kar leta hai.
  if (attempt >= MAX_NETWORK_RETRIES || !isOnline()) {
    reportRequestFailure(kind);
    return null;
  }

  config._networkRetryCount = attempt + 1;
  await new Promise((resolve) => setTimeout(resolve, backoffDelay(attempt)));
  return api(config);
}

/** Fail request ka chhota, user ke samajhne layak message (offline / server tak nahi pahunche / server error / server ka message). */
export function getRequestErrorMessage(error: unknown): string {
  const e = error as any;
  if (!isOnline()) return "You're offline. Connect to the internet and try again.";
  if (!e?.response) return "Can't reach One Melody. Check your connection and try again.";
  const status: number = e.response.status;
  if (status >= 500) return "Something went wrong on our side. Please try again in a moment.";
  const serverMessage = e.response.data?.message;
  if (typeof serverMessage === "string" && serverMessage.trim()) return serverMessage;
  return "That didn't work. Please try again.";
}

/** Core API client: base URL env se, 10 second timeout. */
export const api = axios.create({
  baseURL: process.env.EXPO_PUBLIC_API_URL || "http://192.168.0.105:9090/api",
  headers: {
    "Content-Type": "application/json",
  },
  timeout: 10000,
});

/** Har request se pehle: access token header me lagao (Redux me na ho to SecureStore se). */
api.interceptors.request.use(
  async (config) => {
    let accessToken: string | undefined;
    try {
      accessToken = store?.getState?.()?.auth?.accessToken;
    } catch {}

    if (!accessToken) {
      try {
        const tokenObj = await AuthStore.getAuthTokenFromSecureStorage();
        accessToken = tokenObj?.accessToken;
      } catch {}
    }

    if (accessToken) {
      config.headers.Authorization = `Bearer ${accessToken}`;
    }
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);

// Ek saath kai requests 401 paayein to sab ek hi refresh ka intezaar karein (warna 5 refresh calls jaati)
let refreshTokenPromise: Promise<string | null> | null = null;

/**
 * Refresh token se naya access token lo (POST /auth/refresh-token).
 * - Network jhatka ho (jaise phone jaagne pe WiFi reconnect) to ek baar 500ms ruk ke dobara.
 * - Server 401 / 403 bole (token galat / revoke) = user ko logout (tokens hatao).
 * - Baaki error (timeout, 500) = tokens rakho, sirf null lautao - user galti se logout na ho.
 * Output: naya access token, ya null. Kabhi error nahi phenkta.
 */
async function refreshAccessToken(refreshToken: string): Promise<string | null> {
  try {
    const authBaseUrl = (api.defaults.baseURL || "http://localhost:8080").replace(/\/api\/?$/, "");

    let deviceId = store.getState().device.deviceId;
    if (!deviceId) {
      try {
        deviceId = await Device.getId();
      } catch {}
    }

    if (!deviceId) {
      console.warn("[baseApi] No device ID available for refresh token");
      return null;
    }

    // Network ke chhote jhatke (jaise phone jaagne pe WiFi reconnect) ke liye 2 baar tak try
    let res: any = null;
    for (let attempt = 1; attempt <= 2; attempt++) {
      try {
        res = await axios.post<{
          accessToken: string;
          refreshToken?: string;
        }>(
          `${authBaseUrl}/auth/refresh-token`,
          { refreshToken, deviceId },
          { timeout: 15000 }
        );
        break;
      } catch (postErr: any) {
        const status = postErr.response?.status;
        // Saaf 401 / 403 ho to retry band - token sach me galat hai
        if (status === 401 || status === 403) {
          throw postErr;
        }
        if (attempt === 1) {
          await new Promise((resolve) => setTimeout(resolve, 500));
        } else {
          throw postErr;
        }
      }
    }

    if (res?.data?.accessToken) {
      const newAccessToken = res.data.accessToken;
      const newRefreshToken = res.data.refreshToken || refreshToken;

      await store.dispatch(
        saveAuthToken({
          accessToken: newAccessToken,
          refreshToken: newRefreshToken,
        })
      );

      return newAccessToken;
    } else {
      return null;
    }
  } catch (refreshError: any) {
    const status = refreshError.response?.status;
    // User ko SIRF tab logout karo jab server saaf bole ki token galat / revoke hai (401 ya 403)
    // Network jhatke, timeout ya 500 pe tokens MAT hatao!
    if (status === 401 || status === 403) {
      console.warn("[baseApi] Refresh token rejected by server (401/403). Clearing auth session.");
      await store.dispatch(clearAuthToken());
    } else {
      console.warn("[baseApi] Transient network/server error during refresh. Retaining tokens.", refreshError?.message);
    }
    return null;
  } finally {
    refreshTokenPromise = null;
  }
}


/** Har response ke baad: safal = success report; error = retry, token refresh, ya error aage. */
api.interceptors.response.use(
  (response) => {
    reportRequestSuccess();
    return response;
  },
  async (error) => {
    const retried = await retryIdempotentRequest(error);
    if (retried) return retried;

    const originalRequest = error.config as CustomRequestConfig | undefined;

    if (
      (error.response?.status === 403 || error.response?.status === 401) &&
      originalRequest &&
      !originalRequest._retry
    ) {
      // Agar refresh ya login request khud fail hui hai to dobara refresh mat karo (warna loop)
      if (
        originalRequest.url?.includes("/auth/refresh") ||
        originalRequest.url?.includes("/auth/login")
      ) {
        return Promise.reject(error);
      }

      originalRequest._retry = true;

      // 1. Refresh token lo - Redux me na ho to SecureStore se
      let refreshToken = store.getState().auth.refreshToken;
      if (!refreshToken) {
        try {
          const stored = await AuthStore.getAuthTokenFromSecureStorage();
          refreshToken = stored?.refreshToken;
        } catch {}
      }

      if (!refreshToken) {
        await store.dispatch(clearAuthToken());
        return Promise.reject(error);
      }

      // 2. Ek saath aayi saari 401 requests ek hi refresh promise share karein
      if (!refreshTokenPromise) {
        refreshTokenPromise = refreshAccessToken(refreshToken);
      }

      try {
        const newAccessToken = await refreshTokenPromise;
        if (newAccessToken) {
          originalRequest.headers.Authorization = `Bearer ${newAccessToken}`;
          return api(originalRequest);
        }
      } catch (err) {
        return Promise.reject(err);
      }
    }

    return Promise.reject(error);
  }
);