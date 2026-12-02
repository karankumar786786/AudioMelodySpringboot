/** Web player ka listen tracker (ek hi audio element). */
import {
  type ListenDetail,
  ListenTracker,
  type ServerQuality,
} from "./listenTracker";

/**
 * Web player ka listen tracker (ek audio element, ek gaana ek baar). useAudioSync
 * har gaane pe begin karta hai, element ke events deta hai aur play report ke saath
 * finish() bhejta hai; skip ho to gaana badalne se pehle 'skipped' mark.
 */
export const webListen = new ListenTracker();
let skipPending = false;

/** Player ki quality ("auto" ya hls.js level ka bitrate) server ke naam me. */
export function qualityLabel(selected: unknown): ServerQuality {
  if (typeof selected !== "number" || !Number.isFinite(selected)) return "auto";
  if (selected < 180_000) return "128kbps";
  if (selected < 280_000) return "240kbps";
  return "320kbps";
}

/** Naye gaane ka tracking shuru. */
export function beginWebListen(selectedQuality: unknown): void {
  skipPending = false;
  webListen.begin({ quality: qualityLabel(selectedQuality), platform: "web" });
}

/** Is listen ko "skipped" mark karo. */
export function markWebSkip(): void {
  skipPending = true;
}

/** Audio element ka ek event do; buffering = chalne ke liye data kaafi nahi. */
export function tickWebListen(el: HTMLMediaElement): void {
  if (!Number.isFinite(el.currentTime)) return;
  webListen.tick(
    el.currentTime * 1000,
    !el.paused && !el.ended,
    !el.paused && el.readyState < 3,
  );
}

/** Tracking khatam - detail lautao (na ho to null). */
export function finishWebListen(exitSec: number): ListenDetail | null {
  const detail = webListen.finish(exitSec * 1000, skipPending);
  skipPending = false;
  return detail;
}
