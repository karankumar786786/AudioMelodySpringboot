/** Lock screen (Now Playing) ko player ke saath sync rakhne wala controller. */
import { AppState, Platform } from "react-native";
import { AudioPlayer } from "expo-audio";
import { Song, PlayerSong } from "@/types";
import { configureAudioPriority } from "@/utils";
import { activateLockScreenFor } from "./lockScreenMetadata";

/** Controller ko service se kya chahiye (active player, abhi ka gaana). */
interface LockScreenDeps {
  getActivePlayer: () => AudioPlayer | null;
  getCurrentSong: () => PlayerSong | null;
}

/**
 * Lock screen / Now Playing widget ko active player ke saath milaye rakho:
 * app background / foreground hone par aur play / pause badalne par dobara set karo.
 */
export class LockScreenController {
  private hasSyncedActive = false;
  private lastReportedPlayingState: boolean | null = null;
  private appStateSubscription: { remove: () => void } | null = null;
  private resumeTimer: ReturnType<typeof setTimeout> | null = null;

  constructor(private deps: LockScreenDeps) {}

  /** Jo report hua tha bhool jao, taaki agla playing status Now Playing dobara register kare. */
  public resetSync(lastReported: boolean | null = null): void {
    this.hasSyncedActive = false;
    this.lastReportedPlayingState = lastReported;
  }

  /** Lock screen pe gaane ki info lagao (song na diya ho to abhi wala). */
  public update(song?: PlayerSong | Song | null, force = true): void {
    const targetSong = song || this.deps.getCurrentSong();
    const player = this.deps.getActivePlayer();
    if (!player || !targetSong) return;
    activateLockScreenFor(player, targetSong, force);
  }

  /** Abhi wale gaane ke liye lock screen dobara set. */
  public refresh(force = true): void {
    const song = this.deps.getCurrentSong();
    if (!this.deps.getActivePlayer() || !song) return;
    this.update(song, force);
  }

  /** 100ms aur 300ms baad phir refresh - native players rate 1.0 pe tik jaayein tab. */
  public refreshStaggered(isStillPlaying: () => boolean): void {
    setTimeout(() => {
      if (isStillPlaying()) this.refresh(true);
    }, 100);
    setTimeout(() => {
      if (isStillPlaying()) this.refresh(true);
    }, 300);
  }

  /**
   * Active player ke har status update pe call. Awaaz sach me nikal rahi ho aur duration
   * pata ho to Now Playing pakka karo; play / pause badle to dobara sync.
   */
  public onStatus(isPlaying: boolean, durationSeconds: number): void {
    if (isPlaying && durationSeconds > 0 && !this.hasSyncedActive) {
      this.hasSyncedActive = true;
      this.lastReportedPlayingState = true;
      this.refresh(true);
    } else if (this.lastReportedPlayingState !== isPlaying) {
      this.lastReportedPlayingState = isPlaying;
      if (this.hasSyncedActive || isPlaying) {
        this.refresh(true);
      }
    }
  }

  /** App ki haalat (active / inactive / background) badle to lock screen sambhalo. */
  public subscribeToAppState(): void {
    if (this.appStateSubscription) return;
    this.appStateSubscription = AppState.addEventListener("change", (nextState) => {
      console.log(`[AudioPlayerService] AppState -> ${nextState}`);
      this.clearResumeTimer();
      if (!this.deps.getActivePlayer() || !this.deps.getCurrentSong()) return;
      if (nextState === "active") {
        // Wapas foreground: iOS ne Now Playing / remote commands chhod diye ho sakte hain.
        // Thoda ruk ke dono dobara set karo, taaki iOS unlock animation poora kar le.
        this.resumeTimer = setTimeout(() => {
          this.resumeTimer = null;
          configureAudioPriority(true)
            .catch(() => {})
            .finally(() => this.refresh(true));
        }, 300);
      } else if (nextState === "inactive") {
        if (Platform.OS === "ios") {
          // iOS: lock karte waqt "inactive" "background" se PEHLE aata hai.
          // Audio session dobara set karo aur lock screen controls chalu rakho.
          configureAudioPriority(true).catch(() => {});
          this.refresh(true);
        }
      } else {
        // "background" me:
        if (Platform.OS === "ios") {
          this.refresh(true);
          // Transition tikne ke baad ek baar aur (safety)
          setTimeout(() => {
            if (AppState.currentState !== "active") {
              this.refresh(true);
            }
          }, 350);
        } else {
          // Android: AudioControlsService foreground me chalta rehta hai.
          // MediaSession / notification tode bina sirf metadata update - safe.
          this.refresh(false);
        }
      }
    });
  }

  /** Baaki refresh timers band. */
  public clearResumeTimer(): void {
    if (this.resumeTimer) {
      clearTimeout(this.resumeTimer);
      this.resumeTimer = null;
    }
  }
}
