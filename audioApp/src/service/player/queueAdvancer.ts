/** Queue ke hisaab se aage badhna (agla gaana, auto-play, preload). */
import { PlayerSong, RepeatMode, Song } from "@/types";
import { store } from "@/store/hook";
import { selectCurrentSongFromQueue } from "@/store/queueSlice";
import { PlayerStore } from "@/storage/PlayerStore";
import { AudioPlayerPool } from "../audioPlayerPool";
import { isEndOfTrackSleep } from "./sleepTimer";

/** Gaana khatam hone ke baad itni der tak doosra 'aage badho' ignore (do baar skip na ho). */
const ADVANCE_GUARD_MS = 1200;

/** Gaana khatam hone par kya karna. */
export type TrackEndAction = "pause-for-sleep" | "repeat-one" | "advance";

/** Pure: gaana khatam hone par kya karna - sleep ke liye ruko, wahi dobara (repeat-one), ya agla. */
export function decideTrackEndAction(params: {
  sleepTimer: number | null;
  repeatMode: RepeatMode;
  hasActivePlayer: boolean;
}): TrackEndAction {
  if (isEndOfTrackSleep(params.sleepTimer)) return "pause-for-sleep";
  if (params.repeatMode === "one" && params.hasActivePlayer) return "repeat-one";
  return "advance";
}

/**
 * Redux queue ko follow karta hai: use save karta hai, bahar se (service ke alawa) index ya gaana
 * badle to apne aap bajata hai, aur pool ke standby slots me agle do gaane
 * taiyar rakhta hai.
 */
export class QueueAdvancer {
  private unsubscribe: (() => void) | null = null;
  private lastPlayedSongId: string | null = null;
  private lastPlayedIndex = -1;
  private isAutoPlaySuppressed = false;
  private lastSavedQueueLength = 0;
  private advancing = false;

  constructor(private pool: AudioPlayerPool) {}

  /** Abhi aage badh rahe hain? */
  public get isAdvancing(): boolean {
    return this.advancing;
  }

  public set isAdvancing(value: boolean) {
    this.advancing = value;
  }

  /** Thodi der ke liye 'aage badh rahe hain' mark karo, taaki doosra khatam event ignore ho. */
  public beginAdvance(): void {
    this.advancing = true;
    setTimeout(() => {
      this.advancing = false;
    }, ADVANCE_GUARD_MS);
  }

  /** Agli baar queue badle to apne aap mat bajao. */
  public suppressAutoPlayOnce(): void {
    this.isAutoPlaySuppressed = true;
  }

  /** Aakhri bajaya gaana aur index yaad rakho (taaki wahi dobara auto-play na ho). */
  public setLastPlayed(songId: string, index: number): void {
    this.lastPlayedSongId = songId;
    this.lastPlayedIndex = index;
  }

  /** Sirf aakhri gaane ka id set karo. */
  public setLastPlayedSongId(songId: string | null): void {
    this.lastPlayedSongId = songId;
  }

  /** Sab bhool jao (logout / stop). */
  public reset(): void {
    this.lastPlayedSongId = null;
    this.lastPlayedIndex = -1;
    this.advancing = false;
  }

  /** Redux store sunna shuru: queue badle to save karo; index / gaana badla ho to onPlay (suppress na ho to). Ek hi baar subscribe hota hai. */
  public subscribe(onPlay: (song: Song | PlayerSong) => Promise<void>): void {
    if (this.unsubscribe) return;

    this.unsubscribe = store.subscribe(() => {
      const state = store.getState();
      const { queue, currentIndex } = state.queue;

      if (
        !queue ||
        queue.length === 0 ||
        currentIndex < 0 ||
        currentIndex >= queue.length
      ) {
        return;
      }

      const currentSong = selectCurrentSongFromQueue(state.queue);
      if (!currentSong) return;

      const hasIndexChanged = currentIndex !== this.lastPlayedIndex;
      const hasSongChanged = currentSong.id !== this.lastPlayedSongId;
      const hasQueueLengthChanged = queue.length !== this.lastSavedQueueLength;

      if (hasQueueLengthChanged || hasIndexChanged) {
        this.lastSavedQueueLength = queue.length;
        PlayerStore.saveLastQueue(queue, currentIndex);
      }

      if (hasIndexChanged || hasSongChanged) {
        this.lastPlayedIndex = currentIndex;
        this.lastPlayedSongId = currentSong.id;

        if (this.isAutoPlaySuppressed) {
          this.isAutoPlaySuppressed = false;
          return;
        }

        onPlay(currentSong).catch((err) => {
          console.warn("[AudioPlayerService] Auto-play from queue error:", err);
        });
      }
    });
  }

  /**
   * Redux queue ke agle 2 gaane Standby 1 aur 2 me load karo.
   */
  public syncUpcomingPreload(): void {
    const state = store.getState();
    const { queue, currentIndex } = state.queue;
    const quality = state.player.audioQuality || "auto";

    if (queue && queue.length > 0 && currentIndex >= 0) {
      const next1 = queue[currentIndex + 1] || null;
      const next2 = queue[currentIndex + 2] || null;
      console.log(
        `[AudioPlayerPool:PRELOAD] Queue Pos: ${currentIndex}/${queue.length - 1} | Standby 1: ${next1 ? `"${next1.title}" (${next1.id})` : "None"} | Standby 2: ${next2 ? `"${next2.title}" (${next2.id})` : "None"}`
      );
      this.pool.syncPreloadQueue(queue, currentIndex, quality).catch((err) => {
        console.warn("[AudioPlayerPool] syncPreloadQueue error:", err);
      });
    }
  }
}
