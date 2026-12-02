/** Progress reporter: listen reports aur resume position save karna. */
import { AudioPlayer } from "expo-audio";
import { PlayerSong } from "@/types";
import { PlayerStore } from "@/storage/PlayerStore";
import { interactionService } from "../interactionService";
import { userProgressService } from "../userProgressService";
import { ListenPlatform, ListenTracker, ServerQuality } from "./listenTracker";

/** Phone pe har 5 second. */
const LOCAL_SAVE_INTERVAL_MS = 5000;
// Har save core API pe ek Redis write hai (Upstash har command ka paisa leta hai), isliye
// minute me ek baar; pause pe turant save, aur naya gaana ~5 second baad.
const SERVER_SYNC_INTERVAL_MS = 60_000;
/** 5% se kam suna to listen nahi ginte. */
const MIN_PARTIAL_LISTEN_RATIO = 0.05;

/**
 * Pure: gaane ka kitna hissa suna (0-1), ya null jab gin nahi sakte
 * (duration pata nahi, kuch nahi bajaya, ya 5% se kam).
 */
export function partialListenRatio(currentTime: number, duration: number): number | null {
  if (duration <= 0 || currentTime <= 0) return null;
  const percentage = Math.min(1.0, currentTime / duration);
  return percentage >= MIN_PARTIAL_LISTEN_RATIO ? percentage : null;
}

/** App ki quality setting ko server ke naam me badlo (standard = 128kbps, wagairah). */
export function serverQuality(pref: string | undefined | null): ServerQuality {
  switch (pref) {
    case "standard":
      return "128kbps";
    case "high":
      return "240kbps";
    case "lossless":
      return "320kbps";
    default:
      return "auto";
  }
}

/**
 * Listening telemetry aur "jahan chhoda tha" (resume position) save karna:
 * - position phone pe har 5 second aur server pe har 60 second save,
 * - har gaane ka ek listen report (khatam hua to poora, skip kiya to jitna suna).
 */
export class ProgressReporter {
  private lastPositionSaveTimestamp = 0;
  private lastServerProgressTimestamp = 0;
  private hasReportedListen = false;
  /** Abhi ke gaane me kya bajaya, seeks, startup aur stalls (song analytics ke liye). */
  readonly listen = new ListenTracker();

  constructor(
    private getCurrentSong: () => PlayerSong | null,
    private getQuality: () => string | undefined = () => undefined,
    private platform: ListenPlatform | undefined = undefined,
  ) {}

  /** Is gaane ka listen report ho chuka? */
  public get hasReported(): boolean {
    return this.hasReportedListen;
  }

  /** Report ho chuka - mark karo. */
  public markReported(): void {
    this.hasReportedListen = true;
  }

  /** Naye gaane ke liye sab reset. */
  public resetForNewTrack(): void {
    this.hasReportedListen = false;
    this.listen.begin({ quality: serverQuality(this.getQuality()), platform: this.platform });
    // Naya gaana ~5 second baad save, taaki doosre device pe resume isi gaane pe aaye
    // poore minute ka intezaar kiye bina.
    this.lastServerProgressTimestamp = Date.now() - SERVER_SYNC_INTERVAL_MS + 5000;
  }

  /** Active player ka har status update (listen tracker ko data deta hai). */
  public onStatus(currentTimeSec: number | null, playing: boolean, buffering: boolean): void {
    if (currentTimeSec === null) return;
    this.listen.tick(currentTimeSec * 1000, playing, buffering);
  }

  /** Bajte waqt position save - phone pe aur server pe, apne apne interval pe. */
  public onPlayingStatus(currentTime: number, duration?: number): void {
    const now = Date.now();
    if (now - this.lastPositionSaveTimestamp > LOCAL_SAVE_INTERVAL_MS) {
      this.lastPositionSaveTimestamp = now;
      PlayerStore.savePlaybackPosition(currentTime);
    }
    if (now - this.lastServerProgressTimestamp > SERVER_SYNC_INTERVAL_MS) {
      this.lastServerProgressTimestamp = now;
      this.syncServerProgress(currentTime, duration);
    }
  }

  /** Gaana aakhir tak pahuncha - poora listen record karo (ek gaane pe ek hi baar). */
  public reportFullListen(): void {
    const song = this.getCurrentSong();
    const songId = song?.id;
    if (songId && !this.hasReportedListen) {
      const durationSec = song?.duration || undefined;
      const detail = this.listen.finish(durationSec ? durationSec * 1000 : NaN, false);
      interactionService.recordPlay(songId, 1.0, durationSec, detail);
      this.hasReportedListen = true;
    }
  }

  /**
   * Gaana badalne se pehle aadha listen (>= 5%) record karo.
   * skipped: user aage badh gaya (next, jump); false jab playback bas ruk gaya.
   */
  public reportPartialListen(player: AudioPlayer | null, skipped = true): void {
    const song = this.getCurrentSong();
    if (!song?.id || !player || this.hasReportedListen) return;

    const currentTime = player.currentTime || 0;
    const duration = player.duration || song.duration || 0;
    const ratio = partialListenRatio(currentTime, duration);
    if (ratio !== null) {
      const detail = this.listen.finish(currentTime * 1000, skipped);
      interactionService.recordPlay(song.id, ratio, duration || undefined, detail);
      this.hasReportedListen = true;
    }
  }

  /** Position server pe save karo (fail = chupchap). */
  public syncServerProgress(currentTime: number, duration?: number): void {
    const song = this.getCurrentSong();
    const songId = song?.id;
    if (!songId || currentTime < 2) return;
    const dur = duration && duration > 0 ? duration : song?.duration || 0;
    userProgressService
      .saveProgress({
        songId,
        currentTime: Math.round(currentTime * 10) / 10,
        duration: dur,
      })
      .catch(() => {});
  }
}
