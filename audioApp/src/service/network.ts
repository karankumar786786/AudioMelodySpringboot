/** Network awareness (online / offline / foreground) - neeche detail. */
import { AppState, AppStateStatus, Platform } from "react-native";
import NetInfo, { NetInfoState } from "@react-native-community/netinfo";
import { focusManager, onlineManager } from "@tanstack/react-query";

/**
 * Poore app ko internet ki haalat batana.
 *
 * - React Query ka onlineManager NetInfo ko follow karta hai: offline me queries / mutations ruk jaati hain,
 *   net wapas aane par apne aap dobara chalti hain (refetch / resumePausedMutations).
 * - focusManager AppState ko follow karta hai: app wapas samne aaye to purani (stale) queries refresh.
 * - Ek chhota event channel: API layer batata hai ki retries ke baad bhi request fail hui, taaki UI
 *   chup na rahe aur user ko message dikhe.
 */

/** NetInfo ki state se online hai ya nahi. */
function isOnlineFromState(state: NetInfoState): boolean {
  // isInternetReachable pata na ho to null hota hai; sirf saaf false ko hi offline maano.
  return Boolean(state.isConnected) && state.isInternetReachable !== false;
}

let wired = false;

/** App start pe ek baar: React Query ko NetInfo aur AppState se jodo. */
export function setupNetworkAwareness(): void {
  if (wired) return;
  wired = true;

  onlineManager.setEventListener((setOnline) => {
    return NetInfo.addEventListener((state) => {
      setOnline(isOnlineFromState(state));
    });
  });

  if (Platform.OS !== "web") {
    focusManager.setEventListener((handleFocus) => {
      const sub = AppState.addEventListener("change", (status: AppStateStatus) => {
        handleFocus(status === "active");
      });
      return () => sub.remove();
    });
  }
}

/** Abhi online hai? (aakhri pata state) */
export function isOnline(): boolean {
  return onlineManager.isOnline();
}

/** Fail ki wajah: "network" (net nahi) ya "server" (5xx). */
export type RequestFailureKind = "network" | "server";

type FailureListener = (kind: RequestFailureKind) => void;
const failureListeners = new Set<FailureListener>();

/** API layer tab call karta hai jab request aisi wajah se fail hui jo user ko pata honi chahiye. */
export function reportRequestFailure(kind: RequestFailureKind): void {
  failureListeners.forEach((listener) => {
    try {
      listener(kind);
    } catch {}
  });
}

type SuccessListener = () => void;
const successListeners = new Set<SuccessListener>();

/** Har safal response pe API layer call karta hai, taaki fail wala message hat sake. */
export function reportRequestSuccess(): void {
  if (successListeners.size === 0) return;
  successListeners.forEach((listener) => {
    try {
      listener();
    } catch {}
  });
}

/** Safal request ki khabar suno. Output: unsubscribe function. */
export function subscribeToRequestSuccess(listener: SuccessListener): () => void {
  successListeners.add(listener);
  return () => {
    successListeners.delete(listener);
  };
}

/** Fail request ki khabar suno. Output: unsubscribe function. */
export function subscribeToRequestFailures(listener: FailureListener): () => void {
  failureListeners.add(listener);
  return () => {
    failureListeners.delete(listener);
  };
}
