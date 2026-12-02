/** Player status se kaam ki baatein nikalne wale pure helpers (test karna aasaan). */
import { AudioStatus } from "expo-audio";

/** Lock screen ke commands. */
export type RemoteCommand = "nextTrack" | "previousTrack" | "skipForward" | "skipBackward";

/** Pure: status update me lock screen ka command (next / previous / +-10s), ho to. */
export function getRemoteCommand(status: AudioStatus): RemoteCommand | null {
  const cmd = (status as any)?.remoteCommand;
  return cmd === "nextTrack" ||
    cmd === "previousTrack" ||
    cmd === "skipForward" ||
    cmd === "skipBackward"
    ? cmd
    : null;
}

/** Pure: sahi number (NaN / Infinity nahi), warna null. */
export function finiteOrNull(value: unknown): number | null {
  return typeof value === "number" && !isNaN(value) ? value : null;
}

/** Pure: status me duration pata ho (> 0) to wahi, warna fallback (jaise catalog wali duration). */
export function resolveDuration(status: AudioStatus, fallback: number): number {
  return typeof status.duration === "number" && status.duration > 0
    ? status.duration
    : fallback;
}

/**
 * Pure: true jab gaana sach me aakhir pe (ya aakhri 2 second me) khatam hua,
 * na ki seek ya gaana badalne ke baad aaya galat didJustFinish.
 */
export function isNaturalTrackEnd(status: AudioStatus): boolean {
  return (
    Boolean(status.didJustFinish) &&
    (typeof status.duration === "number" && status.duration > 0
      ? (status.currentTime ?? 0) >= Math.max(0, status.duration - 2)
      : true)
  );
}

/**
 * Pure: UI pe loading spinner dikhana hai ya nahi.
 * Pause gaana kabhi "loading" nahi. Bajte waqt sirf shuru ke load pe (!isLoaded)
 * ya sach me buffer khatam hone par (buffer play position se 0.8s ke andar).
 */
export function shouldShowLoading(params: {
  isLoaded: boolean;
  isPlaying: boolean;
  isBuffering: boolean;
  isExplicitlyPaused: boolean;
  bufferedSeconds: number;
  currentTime: number;
}): boolean {
  const isBufferingStarvation =
    params.isPlaying &&
    !params.isExplicitlyPaused &&
    params.isBuffering &&
    params.bufferedSeconds <= params.currentTime + 0.8;
  return !params.isLoaded || isBufferingStarvation;
}

/**
 * Pure: kitna buffer hua, uska agla andaza. Platform native buffered position de to
 * wahi; warna play position se aage badhta andaza.
 * Batane ko kuch na ho (native value nahi, duration pata nahi) to null.
 */
export function estimateBufferedSeconds(params: {
  nativeBuffered: unknown;
  previousEstimate: number;
  currentTime: number;
  duration: number;
  isPlaying: boolean;
  isBuffering: boolean;
}): number | null {
  const { nativeBuffered, previousEstimate, currentTime, duration, isPlaying, isBuffering } =
    params;
  if (typeof nativeBuffered === "number" && nativeBuffered > 0) {
    return nativeBuffered;
  }
  if (duration > 0) {
    const lead = isBuffering ? 12 : 25;
    const step = isPlaying ? 1.5 : 0.2;
    return Math.min(duration, Math.max(currentTime + lead, previousEstimate + step));
  }
  return null;
}
