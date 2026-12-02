/** Telemetry events record karna (play, skip, search...) - neeche detail. */
import AsyncStorage from "@react-native-async-storage/async-storage";
import { AppState, AppStateStatus } from "react-native";
import { api } from "./baseApi";
import type { ListenDetail } from "./player/listenTracker";
import { createTelemetryQueue, FLUSH_INTERVAL_MS, TelemetryEvent, TelemetryType } from "./telemetryQueue";

const LEGACY_QUEUE_KEY = "audiomelody_telemetry_outbox";

/** Ek hi telemetry queue poore app ke liye. */
const telemetry = createTelemetryQueue({
  post: (url, body) => api.post(url, body),
  storage: AsyncStorage,
});

/** Queue me pade events abhi bhejo. */
export const flushTelemetryQueue = (): Promise<void> => telemetry.flush();

// Batching se pehle ke app versions ke events doosri key me the; unme id nahi tha,
// isliye unhe phenk do - warna ek listen do baar gin sakta tha.
AsyncStorage.removeItem(LEGACY_QUEUE_KEY).catch(() => {});

if (typeof setInterval !== "undefined") {
  setInterval(() => {
    flushTelemetryQueue().catch(() => {});
  }, FLUSH_INTERVAL_MS);
}

// App wapas aaye ya OS use rok (suspend) sakta ho, tab queue bhej do.
if (typeof AppState !== "undefined" && AppState.addEventListener) {
  AppState.addEventListener("change", (status: AppStateStatus) => {
    if (status === "active" || status === "background" || status === "inactive") {
      flushTelemetryQueue().catch(() => {});
    }
  });
}

/** Event ke wo fields jo caller deta hai (type / id / time hum khud bharte hain). */
type EventFields = Omit<TelemetryEvent, "type" | "eventId" | "occurredAt">;

/** Event queue me daalo; flushNow ho to turant bhejo bhi. */
async function record(type: TelemetryType, fields: EventFields, flushNow = false): Promise<void> {
  await telemetry.enqueue({ type, ...fields });
  if (flushNow) flushTelemetryQueue().catch(() => {});
}

/**
 * User ke kaam (play, skip, search click...) ke telemetry events.
 *
 * Har call ek event banta hai jiska apna id aur device ka time hota hai. Server maan na le tab tak
 * AsyncStorage me rehta hai aur batch me bheja jaata hai (dekho telemetryQueue.ts) - isliye offline
 * ya server down hone par bhi listens na khote hain na do baar gine jaate hain.
 */
export const interactionService = {
  /**
   * Ek play record karo, kitna % suna uske saath. Turant bheja jaata hai (gaana badalne par).
   * @param songId — chalaya gaya song
   * @param percentage — gaane ka kitna hissa suna, 0.0 se 1.0
   * @param durationSec — gaane ki lambai, pata ho to (server "30 second rule" laga sake)
   * @param detail — kya chala, seeks, quality aur stalls (song analytics ke liye)
   */
  async recordPlay(songId: string, percentage: number, durationSec?: number, detail?: ListenDetail | null): Promise<void> {
    if (!songId) return;
    const safePercentage = Math.min(1.0, Math.max(0.0, isNaN(percentage) ? 0.05 : percentage));
    const durationMs = durationSec && durationSec > 0 ? Math.round(durationSec * 1000) : undefined;
    await record("play", { songId, percentage: safePercentage, durationMs, ...(detail ?? {}) }, true);
  },

  /** Skip record karo (user ne next dabaya), kis second pe - pata ho to. */
  async recordSkip(songId: string, positionSec?: number): Promise<void> {
    if (!songId) return;
    const positionMs =
      positionSec !== undefined && Number.isFinite(positionSec) && positionSec >= 0
        ? Math.round(positionSec * 1000)
        : undefined;
    await record("skip", { songId, positionMs });
  },

  /** Search result se shuru hua play. */
  async recordSearchPlay(songId: string): Promise<void> {
    if (!songId) return;
    await record("search-play", { songId });
  },

  /** Search result pe click. */
  async recordSearchClick(type: "SONG" | "ARTIST" | "PLAYLIST", id: string): Promise<void> {
    if (!id) return;
    await record("search-click", { entityType: type, entityId: id });
  },

  /** Gaana queue me joda. */
  async recordQueueAdd(songId: string): Promise<void> {
    if (!songId) return;
    await record("queue-add", { songId });
  },

  /** Gaana queue se hataya. */
  async recordQueueRemove(songId: string): Promise<void> {
    if (!songId) return;
    await record("queue-remove", { songId });
  },

  /** Gaana dislike kiya. */
  async recordDislike(songId: string): Promise<void> {
    if (!songId) return;
    await record("dislike", { songId });
  },

  /** Gaana share kiya. */
  async recordShare(songId: string): Promise<void> {
    if (!songId) return;
    await record("share", { songId });
  },
};
