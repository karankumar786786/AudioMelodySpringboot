/**
 * Ek gaane ke ek play ki listening detail - play report ke saath jaati hai, taaki admin
 * dashboard dikha sake ki gaane ke kaunse hisse sabse zyada sune gaye, log kahan chhodte ya
 * seek karte hain, aur har quality kitni tez aur bina ruke chalti hai.
 *
 * Pure hai aur ghadi (clock) bahar se milti hai (tests seedha chala sakte hain). Yahi file
 * audioApp/src/service/player/listenTracker.ts aur audioFrontend/src/lib/listenTracker.ts dono me hai.
 *
 * Player ke status ticks tick(positionMs, playing, buffering) se do. Seeks apne aap pakde jaate hain:
 * play position aur asli ghadi alag rate se badhein to seek hua - isliye caller ko
 * batana zaroori nahi (seek() tab ke liye hai jab caller ko pata ho).
 */

/** Server ke quality naam aur platform. */
export type ServerQuality = "128kbps" | "240kbps" | "320kbps" | "auto";
export type ListenPlatform = "ios" | "android" | "web";

/** Server ko jaane wali listening detail. */
export interface ListenDetail {
  ranges: [number, number][];
  exitMs: number;
  skipped: boolean;
  seeks: [number, number][];
  quality?: ServerQuality;
  platform?: ListenPlatform;
  startupMs?: number;
  rebufferCount: number;
  rebufferMs: number;
}

export const MAX_RANGES = 200;
export const MAX_SEEKS = 100;
/** Do ticks ke beech play position aur ghadi itna tak alag ho sakte hain - isse zyada = seek. */
const SEEK_TOLERANCE_MS = 2500;
/** Isse chhota seek shor hai (tick ka hilna, ya kahin na pahuncha scrub). */
const MIN_SEEK_MS = 1500;
/** Isse lamba startup = atka hua load, asli naap nahi. */
const MAX_STARTUP_MS = 60_000;

/** Overlap hone wali [start, end] ranges ko jod do (sorted). */
export function mergeRanges(ranges: [number, number][]): [number, number][] {
  const sorted = ranges
    .filter(([s, e]) => Number.isFinite(s) && Number.isFinite(e) && e > s)
    .map(
      ([s, e]) =>
        [Math.max(0, Math.round(s)), Math.round(e)] as [number, number],
    )
    .sort((a, b) => a[0] - b[0]);
  const out: [number, number][] = [];
  for (const r of sorted) {
    const last = out[out.length - 1];
    if (last && r[0] <= last[1] + 1000) last[1] = Math.max(last[1], r[1]);
    else out.push([r[0], r[1]]);
  }
  return out;
}

/** Ek play ki detail jama karne wali class (upar file header). */
export class ListenTracker {
  private ranges: [number, number][] = [];
  private seeks: [number, number][] = [];
  private open: [number, number] | null = null;
  private lastPos: number | null = null;
  private lastAt = 0;
  private startedAt = 0;
  private startupMs: number | undefined;
  private stallStartedAt: number | null = null;
  private rebufferCount = 0;
  private rebufferMs = 0;
  private quality: ServerQuality | undefined;
  private platform: ListenPlatform | undefined;
  private active = false;

  constructor(private readonly now: () => number = Date.now) {}

  /** Naya gaana maanga gaya (load abhi shuru). */
  begin(
    opts: { quality?: ServerQuality; platform?: ListenPlatform } = {},
  ): void {
    this.ranges = [];
    this.seeks = [];
    this.open = null;
    this.lastPos = null;
    this.lastAt = 0;
    this.startedAt = this.now();
    this.startupMs = undefined;
    this.stallStartedAt = null;
    this.rebufferCount = 0;
    this.rebufferMs = 0;
    this.quality = opts.quality;
    this.platform = opts.platform;
    this.active = true;
  }

  /** Abhi kisi gaane ko track kar rahe hain? */
  get isActive(): boolean {
    return this.active;
  }

  /** Quality badli (beech me) - note karo. */
  setQuality(quality: ServerQuality | undefined): void {
    this.quality = quality;
  }

  /** Player ka ek status update. */
  tick(positionMs: number, playing: boolean, buffering: boolean): void {
    if (!this.active || !Number.isFinite(positionMs) || positionMs < 0) return;
    const t = this.now();

    // Startup: begin() se pehle tick tak jahan awaaz bina buffering ke baje.
    // Minute se zyada = user ka intezaar tha, naap nahi (-1: nahi bhejte).
    if (this.startupMs === undefined && playing && !buffering) {
      const ms = t - this.startedAt;
      this.startupMs = ms <= MAX_STARTUP_MS ? ms : -1;
    }

    // Shuru hone ke baad ruk-ruk (stalls): user chalana chahta hai par buffering ho rahi hai.
    const started = this.startupMs !== undefined;
    if (started && playing && buffering) {
      if (this.stallStartedAt === null) {
        this.stallStartedAt = t;
        this.rebufferCount += 1;
      }
    } else if (this.stallStartedAt !== null) {
      this.rebufferMs += t - this.stallStartedAt;
      this.stallStartedAt = null;
    }

    if (playing && !buffering) {
      if (this.open && this.lastPos !== null) {
        const moved = positionMs - this.lastPos;
        const expected = t - this.lastAt;
        if (
          Math.abs(moved - expected) > SEEK_TOLERANCE_MS &&
          Math.abs(moved) >= MIN_SEEK_MS
        ) {
          this.recordSeek(this.lastPos, positionMs);
        } else if (positionMs >= this.open[1]) {
          this.open[1] = positionMs;
        }
      } else {
        this.open = [positionMs, positionMs];
      }
    } else {
      this.close();
    }
    this.lastPos = positionMs;
    this.lastAt = t;
  }

  /** User ne seek kiya (caller ko pata ho to; tick() bhi khud pakad leta hai). */
  seek(fromMs: number, toMs: number): void {
    if (!this.active) return;
    if (Math.abs(toMs - fromMs) < MIN_SEEK_MS) return;
    if (this.open && fromMs > this.open[1]) this.open[1] = fromMs;
    this.recordSeek(fromMs, toMs);
    this.lastPos = toMs;
    this.lastAt = this.now();
  }

  /** Listen khatam; detail lautao aur agle begin() tak tracking band. */
  finish(exitMs: number, skipped: boolean): ListenDetail | null {
    if (!this.active) return null;
    if (
      this.open &&
      Number.isFinite(exitMs) &&
      exitMs > this.open[1] &&
      exitMs - this.open[1] < SEEK_TOLERANCE_MS
    ) {
      this.open[1] = exitMs;
    }
    this.close();
    if (this.stallStartedAt !== null) {
      this.rebufferMs += this.now() - this.stallStartedAt;
      this.stallStartedAt = null;
    }
    this.active = false;
    const ranges = mergeRanges(this.ranges).slice(0, MAX_RANGES);
    const lastEnd = ranges.length ? ranges[ranges.length - 1][1] : 0;
    return {
      ranges,
      exitMs: Math.max(
        0,
        Math.round(
          Number.isFinite(exitMs) ? exitMs : (this.lastPos ?? lastEnd),
        ),
      ),
      skipped,
      seeks: this.seeks
        .slice(0, MAX_SEEKS)
        .map(([a, b]) => [Math.round(a), Math.round(b)] as [number, number]),
      quality: this.quality,
      platform: this.platform,
      startupMs:
        this.startupMs !== undefined && this.startupMs >= 0
          ? this.startupMs
          : undefined,
      rebufferCount: this.rebufferCount,
      rebufferMs: Math.round(this.rebufferMs),
    };
  }

  /** Seek note karo (limit tak) aur nayi range wahan se shuru. */
  private recordSeek(fromMs: number, toMs: number): void {
    this.close();
    if (this.seeks.length < MAX_SEEKS)
      this.seeks.push([Math.max(0, fromMs), Math.max(0, toMs)]);
    this.open = [Math.max(0, toMs), Math.max(0, toMs)];
  }

  /** Chal rahi suni-hui range band karke list me daalo (khaali ho to nahi). */
  private close(): void {
    if (this.open) {
      if (this.open[1] > this.open[0] && this.ranges.length < MAX_RANGES * 2)
        this.ranges.push(this.open);
      this.open = null;
    }
  }
}
