/** Player ka bahar wala object: saare actions + hydrate (page khulte hi saved state wapas). */
import { normalizePlayerSong } from "@/lib/player-utils";
import { playerStore } from "./player/index";
import { playbackActions } from "./player/playback.actions";
import { queueActions } from "./player/queue.actions";
import { sessionActions } from "./player/session.actions";

export { playerStore };

export const playerActions = {
  ...queueActions,
  ...playbackActions,
  ...sessionActions,

  // Bade (kai cheezein ek saath karne wale) actions
  /** localStorage se volume, repeat, shuffle, user, aakhri gaana wapas lao. */
  hydrate: () => {
    if (typeof window === "undefined") return;
    try {
      // localStorage se purani queue hatao (ab save nahi karte)
      localStorage.removeItem("last_queue");
      localStorage.removeItem("last_queue_index");

      const savedRepeat = localStorage.getItem("audiomelody_repeat_mode") as
        | "none"
        | "all"
        | "one"
        | null;
      const savedShuffle = localStorage.getItem("audiomelody_shuffle");
      const savedRate = localStorage.getItem("audiomelody_playback_rate");
      const parsedRate = savedRate ? parseFloat(savedRate) : 1;

      const savedVolume = localStorage.getItem("audiomelody_volume");
      const parsedVolume = savedVolume ? parseFloat(savedVolume) : NaN;

      const savedTime = localStorage.getItem("last_current_time");
      const parsedTime = savedTime ? parseFloat(savedTime) : 0;

      // Saved current gaana wapas lao
      let restoredSong: any = null;
      try {
        const savedSong = localStorage.getItem("last_current_song");
        if (savedSong) {
          const parsed = JSON.parse(savedSong);
          if (
            parsed &&
            typeof parsed === "object" &&
            typeof parsed.id === "string" &&
            parsed.id
          ) {
            restoredSong = parsed;
          }
        }
      } catch {
        // ignore
      }

      let savedDisliked: string[] = [];
      try {
        const raw = localStorage.getItem("audiomelody_disliked_songs");
        if (raw) savedDisliked = JSON.parse(raw);
      } catch {}

      let restoredUser: any = null;
      try {
        const savedUser = localStorage.getItem("system_user");
        if (savedUser) {
          const parsed = JSON.parse(savedUser);
          if (parsed && typeof parsed === "object" && parsed.id) {
            restoredUser = parsed;
          }
        }
      } catch {}

      playerStore.setState((s) => {
        const nextState: typeof s = {
          ...s,
          systemUser: s.systemUser || restoredUser,
          dislikedSongIds: Array.isArray(savedDisliked)
            ? savedDisliked
            : s.dislikedSongIds,
          currentTime:
            !isNaN(parsedTime) && parsedTime > 0 ? parsedTime : s.currentTime,
          repeatMode:
            savedRepeat === "none" ||
            savedRepeat === "all" ||
            savedRepeat === "one"
              ? savedRepeat
              : s.repeatMode,
          isShuffle:
            savedShuffle !== null ? savedShuffle === "true" : s.isShuffle,
          playbackRate:
            !isNaN(parsedRate) && parsedRate > 0 ? parsedRate : s.playbackRate,
          volume:
            !isNaN(parsedVolume) && parsedVolume >= 0 && parsedVolume <= 1
              ? parsedVolume
              : s.volume,
        };

        // Store me gaana nahi par saved hai - to wapas lao
        if (!s.currentSong && restoredSong) {
          nextState.currentSong = restoredSong;
          // Queue khaali ho to isi gaane se shuru karo
          if (s.queue.length === 0) {
            nextState.queue = [restoredSong];
            nextState.lastQueueIndex = 0;
          }
        }

        return nextState;
      });
    } catch (err) {
      console.error("[PlayerStore] Hydration failed:", err);
    }
  },

  // Purane code ke liye doosra naam
  /** play() ka purana naam. */
  playSong: (song: any) =>
    queueActions.playWithRadio(normalizePlayerSong(song)),
  /** Radio ke saath bajao. */
  playWithRadio: (song: any) =>
    queueActions.playWithRadio(normalizePlayerSong(song)),
  /** Queue ka diya hua index bajao. */
  playFromQueue: (index: number) => {
    const { queue } = playerStore.state;
    if (index >= 0 && index < queue.length) {
      playbackActions.play(queue[index]);
    }
  },
};
