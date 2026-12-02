/**
 * Gaane badalne (gapless aur crossfade) ka pure hisaab-kitaab aur faisle.
 * Yahan players, store ya timers kuch nahi chhoote, isliye seedha unit test ho sakta hai.
 */
import type { RepeatMode } from "@/types";
import { isEndOfTrackSleep } from "./sleepTimer";

export const MIN_CROSSFADE_SECONDS = 0;
export const MAX_CROSSFADE_SECONDS = 12;
export const DEFAULT_CROSSFADE_SECONDS = 0;

/**
 * Gapless: abhi wala gaana khatam hone se itne second pehle agla (pehle se load) gaana shuru karo.
 * Jaane wala player apne asli aakhir tak bajta hai, isliye kuch katta nahi; ye pehle shuru
 * karna sirf JS → native start ki der ko dhakne ke liye hai.
 */
export const GAPLESS_LEAD_SECONDS = 0.15;

/** Abhi wala gaana khatam hone se kam se kam itna pehle agla gaana buffer ho chuka ho. */
export const PRELOAD_DEADLINE_SECONDS = 30;

/** Handover / fade se itna pehle tez wala ticker shuru karo. */
export const TRANSITION_WATCH_WINDOW_SECONDS = 2;

/** Isse chhota fade bekaar hai; gapless handover karo. */
const MIN_EFFECTIVE_FADE_SECONDS = 1;

/** Itne se kam bacha ho to fade shuru mat karo (jaise aakhir pe seek karne ke baad). */
const MIN_REMAINING_TO_START_FADE = 0.5;

/** Saved / daali setting ko 0..12 ke poore second me rakho. Galat value → 0. */
export function clampCrossfadeSeconds(value: unknown): number {
  const n = typeof value === "number" ? value : Number(value);
  if (!Number.isFinite(n)) return DEFAULT_CROSSFADE_SECONDS;
  return Math.min(MAX_CROSSFADE_SECONDS, Math.max(MIN_CROSSFADE_SECONDS, Math.round(n)));
}

/** Dono players ki volume (0-1). */
export interface CrossfadeVolumes {
  outgoing: number;
  incoming: number;
}

/**
 * Equal-power crossfade curve. `elapsed` = fade shuru hue kitne second.
 * 0 pe → {1, 0}; beech me dono ~0.707 (sunne me awaaz barabar lagti hai, beech me dhimi nahi);
 * `duration` pe → {0, 1}. Duration 0 / negative = turant badlo.
 */
export function crossfadeVolumes(elapsed: number, duration: number): CrossfadeVolumes {
  if (!(duration > 0)) {
    return elapsed >= 0 ? { outgoing: 0, incoming: 1 } : { outgoing: 1, incoming: 0 };
  }
  const t = Math.min(1, Math.max(0, elapsed / duration));
  return {
    outgoing: Math.cos((t * Math.PI) / 2),
    incoming: Math.sin((t * Math.PI) / 2),
  };
}

/**
 * Asal me kitna lamba fade: user ki setting, par har gaane ke aadhe se zyada nahi -
 * taaki fade aadha gaana na kha jaaye. 1 second se kam bache to 0 (gapless).
 */
export function effectiveCrossfadeDuration(
  settingSeconds: number,
  currentTrackDuration: number,
  nextTrackDuration?: number | null
): number {
  const setting = clampCrossfadeSeconds(settingSeconds);
  if (setting <= 0 || !(currentTrackDuration > 0)) return 0;
  let limit = currentTrackDuration / 2;
  if (typeof nextTrackDuration === "number" && nextTrackDuration > 0) {
    limit = Math.min(limit, nextTrackDuration / 2);
  }
  const d = Math.min(setting, limit);
  return d >= MIN_EFFECTIVE_FADE_SECONDS ? d : 0;
}

/**
 * Fade me kitne second ho gaye - jaane wale gaane ki position se nikaalte hain (isliye pause
 * karne se fade bhi ruk jaata hai). Negative = fade abhi shuru nahi hua.
 */
export function fadeElapsed(position: number, trackDuration: number, fadeDuration: number): number {
  return fadeDuration - (trackDuration - position);
}

/** Fade aadha paar ho jaaye tab lock screen / queue naye gaane pe jaate hain. */
export function hasPassedFadeMidpoint(elapsed: number, fadeDuration: number): boolean {
  return fadeDuration > 0 && elapsed >= fadeDuration / 2;
}

/** Fade khatam: jaane wala chup, aane wala poori awaaz. */
export function isFadeComplete(elapsed: number, fadeDuration: number): boolean {
  return elapsed >= fadeDuration;
}

/** Transition ho sakta hai ya nahi, ye tay karne ka data. */
export interface TransitionEligibility {
  repeatMode: RepeatMode;
  sleepTimer: number | null;
  /** Pool ke standby 1 me queue ka agla gaana hai aur wo load ho chuka hai. */
  nextReady: boolean;
  isSeeking: boolean;
  isPlaying: boolean;
}

/**
 * Kya abhi wala gaana jaldi agle (pehle se load) gaane ko saunp sakta hai?
 * Repeat-one me nahi (wahi gaana dobara chalta hai), na jab sleep timer
 * 'is gaane ke aakhir pe ruko' pe ho, aur na jab agla gaana taiyar na ho (queue ka aakhri).
 */
export function canTransition(e: TransitionEligibility): boolean {
  return (
    e.isPlaying &&
    !e.isSeeking &&
    e.nextReady &&
    e.repeatMode !== "one" &&
    !isEndOfTrackSleep(e.sleepTimer)
  );
}

/** Abhi kya shuru karna: kuch nahi, gapless, ya crossfade (kitna lamba). */
export type TransitionStart =
  | { kind: "none" }
  | { kind: "gapless" }
  | { kind: "crossfade"; fadeDuration: number };

/**
 * Play position dekh ke abhi kya shuru karna. Bacha time fade ki lambai ke andar aaye to
 * crossfade; GAPLESS_LEAD_SECONDS ke andar aaye to gapless handover.
 */
export function decideTransitionStart(params: {
  position: number;
  trackDuration: number;
  fadeDuration: number;
}): TransitionStart {
  const { position, trackDuration, fadeDuration } = params;
  if (!(trackDuration > 0)) return { kind: "none" };
  const remaining = trackDuration - position;
  if (fadeDuration > 0) {
    if (remaining <= fadeDuration && remaining > MIN_REMAINING_TO_START_FADE) {
      return { kind: "crossfade", fadeDuration };
    }
    if (remaining > MIN_REMAINING_TO_START_FADE) return { kind: "none" };
    // Fade ke liye aakhir ke bahut paas (jaise wahan seek kiya): gapless pe chalo.
  }
  return remaining <= GAPLESS_LEAD_SECONDS ? { kind: "gapless" } : { kind: "none" };
}

/** Kya play position transition ke itne paas hai ki tez ticker chahiye? */
export function isInTransitionWindow(
  position: number,
  trackDuration: number,
  fadeDuration: number
): boolean {
  if (!(trackDuration > 0)) return false;
  return trackDuration - position <= fadeDuration + TRANSITION_WATCH_WINDOW_SECONDS;
}

/** Kya agla gaana abhi (dobara) preload karna chahiye taaki aakhir se pehle taiyar ho? */
export function shouldEnsurePreload(params: {
  position: number;
  trackDuration: number;
  fadeDuration: number;
  hasNextInQueue: boolean;
  nextReady: boolean;
}): boolean {
  const { position, trackDuration, fadeDuration, hasNextInQueue, nextReady } = params;
  if (!hasNextInQueue || nextReady || !(trackDuration > 0)) return false;
  return trackDuration - position <= fadeDuration + PRELOAD_DEADLINE_SECONDS;
}
