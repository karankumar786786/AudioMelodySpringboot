/** Playback ke actions: play, seek, volume, quality, shuffle, telemetry, lyrics, sleep timer, zen mode. */
import type { ListenDetail } from "@/lib/listenTracker";
import { markWebSkip } from "@/lib/web-listen";
import { toast } from "sonner";
import { musicApi } from "@/lib/api";
import { mapToPlayerSong, type PlayerSong } from "@/lib/player-utils";
import { previewPlayer } from "@/lib/preview-player";
import { playerStore } from "./index";

export const playbackActions = {
  /** Gaana bajao: zaroorat ho to poora lao, queue me sahi jagah, save, aakhir paas ho to refill. */
  play: (song: PlayerSong) => {
    previewPlayer.stopPreview(true);
    if (!playerStore.state.systemUser) {
      toast.error("Authentication required", {
        description: "Please sign in to play audio tracks.",
      });
      playerStore.setState((s) => ({ ...s, isAuthModalOpen: true }));
      return;
    }

    // songKey na ho (jaise purana / adhoora search hit) to backend se poora gaana lao
    if (!song.songKey && song.id) {
      musicApi.songs
        .getById(song.id)
        .then((res) => {
          if (res?.data?.songKey) {
            const mapped = mapToPlayerSong(res.data);
            playerStore.setState((s) => ({
              ...s,
              currentSong:
                s.currentSong?.id === song.id
                  ? { ...s.currentSong, ...mapped }
                  : s.currentSong,
              queue: s.queue.map((item) =>
                item.id === song.id ? { ...item, ...mapped } : item,
              ),
            }));
          }
        })
        .catch(() => {});
    }

    playerStore.setState((s) => {
      const updatedQueue = [...s.queue];
      // Pehle queueId se dhoondo (wahi entry), warna song id se
      let idx = updatedQueue.findIndex((item) => item.queueId === song.queueId);
      if (idx === -1) {
        // Pehle aage dhoondo
        idx = updatedQueue.findIndex(
          (item, i) => i >= s.lastQueueIndex && item.id === song.id,
        );
        if (idx === -1)
          idx = updatedQueue.findIndex((item) => item.id === song.id);
      }

      if (idx === -1) {
        // Na mile to abhi ki jagah ke baad daalo
        const insertIdx = Math.max(0, s.lastQueueIndex + 1);
        updatedQueue.splice(insertIdx, 0, song);
        idx = insertIdx;
        console.log(
          `[Playback] song NOT in queue. INSERTED "${song.title}" at index ${idx}. QueueID: ${song.queueId}`,
        );
      } else {
        console.log(
          `[Playback] song found in queue. JUMPING to "${song.title}" at index ${idx}. QueueID: ${song.queueId}`,
        );
      }

      console.log(
        `[Queue State] Current Index: ${idx}, Total Songs: ${updatedQueue.length}`,
      );

      // Bajne wale gaane ki copy turant baad ho to hatao
      while (
        idx + 1 < updatedQueue.length &&
        updatedQueue[idx + 1].id === song.id
      ) {
        console.log(
          `[Playback] Removed consecutive duplicate song "${song.title}" (${song.id}) at index ${idx + 1}`,
        );
        updatedQueue.splice(idx + 1, 1);
      }

      const radioSession =
        s.radioSession.isActive && s.radioSession.seedSongId
          ? s.radioSession
          : {
              seedSongId: song.id,
              seedTitle: song.title,
              isActive: true,
              sessionHistoryIds: [song.id],
              skippedSongIds: [],
            };

      const newState = {
        ...s,
        queue: updatedQueue,
        currentSong: song,
        isPlaying: true,
        isLoading: true,
        lastQueueIndex: idx,
        currentTime: 0,
        radioSession,
      };

      if (typeof window !== "undefined") {
        localStorage.setItem("last_current_time", "0");
        // Poora gaana save - page reload pe wapas aa sake
        try {
          localStorage.setItem("last_current_song", JSON.stringify(song));
          const existingRaw = localStorage.getItem("recently_played_songs");
          const existing: any[] = existingRaw ? JSON.parse(existingRaw) : [];
          const updated = [
            song,
            ...existing.filter((s: any) => s.id !== song.id),
          ].slice(0, 20);
          localStorage.setItem(
            "recently_played_songs",
            JSON.stringify(updated),
          );
          window.dispatchEvent(
            new CustomEvent("audiomelody:recently_played_updated", {
              detail: updated,
            }),
          );
        } catch {
          // Storage bhar gaya ho to ignore
        }
      }

      // Queue aakhir ke paas ho to background me radio se bharo
      if (updatedQueue.length - (idx + 1) <= 2) {
        import("@/store/player/queue.actions").then(({ queueActions }) => {
          queueActions.refillQueue(false, "Playback radio auto-refill");
        });
      }

      return newState;
    });
  },

  /** Loading set. */
  setIsLoading: (isLoading: boolean) => {
    playerStore.setState((s) => ({ ...s, isLoading }));
  },

  /** Playing set. */
  setIsPlaying: (isPlaying: boolean) => {
    console.log("[PlaybackActions] setIsPlaying ->", isPlaying);
    playerStore.setState((s) => ({
      ...s,
      isPlaying,
      isLoading: isPlaying ? s.isLoading : false,
    }));
  },

  /** Video active set. */
  setIsVideoActive: (isVideoActive: boolean) => {
    playerStore.setState((s) => ({ ...s, isVideoActive }));
  },

  /** Poora video kholo. */
  openFullVideo: () => {
    const song = playerStore.state.currentSong;
    const hasVideo = Boolean(
      song?.fullVideoKey || (song as any)?.full_video_key,
    );
    if (!hasVideo) {
      toast.info("Video unavailable", {
        description: "Music video is not available for this track.",
      });
      return;
    }
    playerStore.setState((s) => ({
      ...s,
      isFullVideoOpen: true,
      isVideoActive: true,
    }));
  },

  /** Poora video band. */
  closeFullVideo: () => {
    playerStore.setState((s) => ({
      ...s,
      isFullVideoOpen: false,
      isVideoActive: false,
    }));
  },

  /** Poora video khol / band. */
  toggleFullVideo: () => {
    const song = playerStore.state.currentSong;
    const hasVideo = Boolean(
      song?.fullVideoKey || (song as any)?.full_video_key,
    );
    if (!playerStore.state.isFullVideoOpen && !hasVideo) {
      toast.info("Video unavailable", {
        description: "Music video is not available for this track.",
      });
      return;
    }
    playerStore.setState((s) => {
      const next = !s.isFullVideoOpen;
      return { ...s, isFullVideoOpen: next, isVideoActive: next };
    });
  },

  /** Time set. */
  setCurrentTime: (time: number) => {
    playerStore.setState((s) => ({ ...s, currentTime: time }));
  },

  /** Diye second pe jao. */
  seek: (time: number) => {
    const validTime = Math.max(0, isNaN(time) ? 0 : time);
    playerStore.setState((s) => ({
      ...s,
      currentTime: validTime,
      seekTarget: validTime,
    }));
    if (typeof window !== "undefined") {
      localStorage.setItem("last_current_time", validTime.toFixed(2));
    }
  },

  /** Seek target set. */
  setSeekTarget: (seekTarget: number | null) => {
    playerStore.setState((s) => ({ ...s, seekTarget }));
  },

  /** Duration set. */
  setDuration: (duration: number) => {
    playerStore.setState((s) => ({ ...s, duration }));
  },

  /** Volume. */
  setVolume: (v: number) => {
    playerStore.setState((s) => ({ ...s, volume: v, isMuted: v === 0 }));
  },

  /** Mute. */
  setIsMuted: (isMuted: boolean) => {
    playerStore.setState((s) => ({ ...s, isMuted }));
  },

  /** Main rang. */
  setDominantColor: (dominantColor: string) => {
    playerStore.setState((s) => ({ ...s, dominantColor }));
  },

  /** HLS qualities. */
  setQualityTracks: (tracks: any[]) => {
    playerStore.setState((s) => ({ ...s, qualityTracks: tracks }));
  },

  /** Quality chuno. */
  setSelectedQuality: (quality: "auto" | number) => {
    playerStore.setState((s) => ({ ...s, selectedQuality: quality }));
  },

  /** Speed. */
  setPlaybackRate: (rate: number) => {
    playerStore.setState((s) => ({ ...s, playbackRate: rate }));
    if (typeof window !== "undefined") {
      localStorage.setItem("audiomelody_playback_rate", rate.toString());
    }
  },

  /** Shuffle on (aage ke gaane ulat-pulat) / off (asli order wapas). */
  toggleShuffle: () => {
    playerStore.setState((s) => {
      const nextShuffle = !s.isShuffle;

      if (nextShuffle) {
        // Shuffle ON
        if (s.queue.length <= 1) {
          return { ...s, isShuffle: true, originalQueue: [...s.queue] };
        }

        const currentIdx = Math.max(0, s.lastQueueIndex);
        const originalQueue =
          s.originalQueue && s.originalQueue.length > 0
            ? s.originalQueue
            : [...s.queue];

        const played = s.queue.slice(0, currentIdx + 1);
        const upcoming = s.queue.slice(currentIdx + 1);

        // Aage ke gaane Fisher-Yates se shuffle
        const shuffledUpcoming = [...upcoming];
        for (let i = shuffledUpcoming.length - 1; i > 0; i--) {
          const j = Math.floor(Math.random() * (i + 1));
          [shuffledUpcoming[i], shuffledUpcoming[j]] = [
            shuffledUpcoming[j],
            shuffledUpcoming[i],
          ];
        }

        const newQueue = [...played, ...shuffledUpcoming];
        if (typeof window !== "undefined") {
          localStorage.setItem("audiomelody_shuffle", "true");
        }

        return {
          ...s,
          isShuffle: true,
          originalQueue,
          queue: newQueue,
        };
      } else {
        // Shuffle OFF: playlist / album ka asli order wapas
        const originalQueue =
          s.originalQueue && s.originalQueue.length > 0
            ? s.originalQueue
            : s.queue;
        const currentSong = s.currentSong;

        let newIdx = 0;
        if (currentSong) {
          newIdx = originalQueue.findIndex(
            (item) =>
              item.queueId === currentSong.queueId ||
              item.id === currentSong.id,
          );
          if (newIdx === -1) {
            newIdx = Math.min(
              Math.max(0, s.lastQueueIndex),
              originalQueue.length - 1,
            );
          }
        }

        if (typeof window !== "undefined") {
          localStorage.setItem("audiomelody_shuffle", "false");
        }

        return {
          ...s,
          isShuffle: false,
          queue: originalQueue,
          originalQueue: [],
          lastQueueIndex: newIdx,
        };
      }
    });
  },

  /** Repeat badlo. */
  toggleRepeat: () => {
    playerStore.setState((s) => {
      const modes: ("none" | "all" | "one")[] = ["none", "all", "one"];
      const nextMode = modes[(modes.indexOf(s.repeatMode) + 1) % modes.length];
      if (typeof window !== "undefined") {
        localStorage.setItem("audiomelody_repeat_mode", nextMode);
      }
      return { ...s, repeatMode: nextMode };
    });
  },

  /** Listen telemetry (fail = ignore). */
  recordListen: async (songId: string, part: number, detail?: ListenDetail | null, durationSec?: number) => {
    const { systemUser } = playerStore.state;
    if (systemUser?.id && songId) {
      try {
        await musicApi.interactions.recordListen(songId, part, detail, durationSec);
      } catch {
        // Unmount / offline me telemetry fail - ignore
      }
    }
  },

  /** Skip telemetry (fail = ignore). */
  recordSkip: async (songId: string) => {
    const { systemUser } = playerStore.state;
    if (systemUser?.id && songId) {
      markWebSkip();
      try {
        await musicApi.interactions.recordSkip(songId, playerStore.state.currentTime);
      } catch {
        // Unmount / offline me telemetry fail - ignore
      }
    }
  },

  /** Search se play hone wala hai - note karo. */
  stageSearchPlay: (songId: string) => {
    if (!songId) return;
    playerStore.setState((s) => ({
      ...s,
      pendingSearchConfirmation: { songId },
    }));
  },

  /** Search se play sach me hua - bhejo. */
  confirmSearchPlay: async (songId: string) => {
    const { pendingSearchConfirmation } = playerStore.state;
    if (
      pendingSearchConfirmation &&
      pendingSearchConfirmation.songId === songId
    ) {
      playerStore.setState((s) => ({
        ...s,
        pendingSearchConfirmation: null,
      }));
      await playbackActions.recordSearchPlay(songId);
    }
  },

  /** Search play cancel. */
  cancelSearchPlay: () => {
    playerStore.setState((s) => ({
      ...s,
      pendingSearchConfirmation: null,
    }));
  },

  /** Search play telemetry. */
  recordSearchPlay: async (songId: string, query?: string) => {
    if (songId) {
      try {
        await musicApi.interactions.recordSearchPlay(songId, query);
      } catch {
        // Offline me telemetry fail - ignore
      }
    }
  },

  /** Dislike telemetry. */
  recordDislike: async (songId: string) => {
    if (!songId) return;
    try {
      await musicApi.interactions.recordDislike(songId);
    } catch {
      // Offline me telemetry fail - ignore
    }
  },

  /** Share telemetry. */
  recordShare: async (songId: string) => {
    if (!songId) return;
    try {
      await musicApi.interactions.recordShare(songId);
    } catch {
      // Offline me telemetry fail - ignore
    }
  },

  /** Search click telemetry. */
  recordSearchClick: async (
    type: "SONG" | "ARTIST" | "PLAYLIST",
    id: string,
    query?: string,
  ) => {
    if (id && type) {
      try {
        await musicApi.interactions.recordSearchClick(type, id, query);
      } catch {
        // Offline me telemetry fail - ignore
      }
    }
  },

  /** Lyrics khula / band. */
  setIsLyricsOpen: (isLyricsOpen: boolean) => {
    playerStore.setState((s) => ({ ...s, isLyricsOpen }));
  },

  /** Lyrics toggle. */
  toggleLyrics: () => {
    playerStore.setState((s) => ({ ...s, isLyricsOpen: !s.isLyricsOpen }));
  },

  /** Lyrics band. */
  closeLyrics: () => {
    playerStore.setState((s) =>
      s.isLyricsOpen ? { ...s, isLyricsOpen: false } : s,
    );
  },

  /** Sleep timer lagao. */
  setSleepTimer: (
    minutes: number | null,
    mode: "minutes" | "end_of_track" = "minutes",
  ) => {
    if (minutes === null && mode === "minutes") {
      playerStore.setState((s) => ({
        ...s,
        sleepTimer: { targetTimestamp: null, mode: null },
      }));
      toast.success("Sleep timer turned off");
      return;
    }

    if (mode === "end_of_track") {
      playerStore.setState((s) => ({
        ...s,
        sleepTimer: { targetTimestamp: null, mode: "end_of_track" },
      }));
      toast.success("Sleep timer set to end of current track");
      return;
    }

    if (typeof minutes === "number" && minutes > 0) {
      const targetTimestamp = Date.now() + minutes * 60 * 1000;
      playerStore.setState((s) => ({
        ...s,
        sleepTimer: {
          targetTimestamp,
          mode: "minutes",
          durationMinutes: minutes,
        },
      }));
      toast.success(`Sleep timer set for ${minutes} min`);
    }
  },

  /** Sleep timer hatao. */
  clearSleepTimer: () => {
    playerStore.setState((s) => ({
      ...s,
      sleepTimer: { targetTimestamp: null, mode: null },
    }));
  },

  /** Lyrics hain ya nahi. */
  setHasLyrics: (hasLyrics: boolean) => {
    playerStore.setState((s) => {
      if (s.hasLyrics === hasLyrics) return s;
      const nextState = { ...s, hasLyrics };
      if (!hasLyrics && s.isZenMode) {
        nextState.isZenMode = false;
        toast.info("Zen Focus Mode disabled", {
          description: "Lyrics are not available for this track.",
        });
      }
      return nextState;
    });
  },

  /** Zen mode (sirf artwork / lyrics) toggle. */
  toggleZenMode: () => {
    playerStore.setState((s) => {
      if (!s.isZenMode && !s.hasLyrics) {
        toast.info("Zen Focus Mode unavailable", {
          description: "Lyrics are not available for this track.",
        });
        return s;
      }
      const nextZen = !s.isZenMode;
      return { ...s, isZenMode: nextZen };
    });
  },

  /** Zen mode band. */
  closeZenMode: () => {
    playerStore.setState((s) => (s.isZenMode ? { ...s, isZenMode: false } : s));
  },
};
