/** Queue ke actions: bajana, jodna, hatana, next / previous, radio, refill, dislike. */
import { toast } from "sonner";
import { musicApi } from "@/lib/api";
import {
  mapListToPlayerSongs,
  mapToPlayerSong,
  type PlayerSong,
} from "@/lib/player-utils";
import { playerStore } from "./index";

/** Queue save (abhi band hai - kuch nahi karta). */
const persistQueue = (_queue: PlayerSong[], _currentIndex: number) => {
  // Queue ko localStorage me save karna band hai
};

/** Same id wale duplicate hatao. */
const dedupeBySongId = (songs: PlayerSong[]) => {
  const seen = new Set<string>();
  return songs.filter((song) => {
    if (seen.has(song.id)) return false;
    seen.add(song.id);
    return true;
  });
};

/** Fisher-Yates shuffle (naya array). */
function shuffleArray<T>(array: T[]): T[] {
  const arr = [...array];
  for (let i = arr.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [arr[i], arr[j]] = [arr[j], arr[i]];
  }
  return arr;
}

/**
 * Rolling window: abhi ke index ke peeche zyada se zyada `maxHistory` bajaye gaane rakho.
 * Output: { trimmedQueue, adjustedIndex }.
 */
const MAX_HISTORY = 2;

function applyRollingWindow(
  queue: PlayerSong[],
  currentIndex: number,
): { trimmedQueue: PlayerSong[]; adjustedIndex: number } {
  const historyCount = currentIndex; // abhi ke index se pehle ke gaane
  if (historyCount <= MAX_HISTORY) {
    return { trimmedQueue: queue, adjustedIndex: currentIndex };
  }
  const trimCount = historyCount - MAX_HISTORY;
  const trimmedQueue = queue.slice(trimCount);
  const adjustedIndex = currentIndex - trimCount;
  console.log(
    `[Queue RollingWindow] Trimmed ${trimCount} played songs from front. New index: ${adjustedIndex}, Queue length: ${trimmedQueue.length}`,
  );
  return { trimmedQueue, adjustedIndex };
}

let activeRefillPromise: Promise<PlayerSong[]> | null = null;

export const queueActions = {
  /** Poori queue badlo. */
  setQueue: (songs: PlayerSong[]) => {
    const nextQueue = dedupeBySongId(songs);
    const { isShuffle } = playerStore.state;
    let queueToPlay = nextQueue;
    let originalQueue: PlayerSong[] = [];

    if (isShuffle && nextQueue.length > 1) {
      originalQueue = [...nextQueue];
      const first = nextQueue[0];
      const rest = shuffleArray(nextQueue.slice(1));
      queueToPlay = [first, ...rest];
    }

    const nextIndex = queueToPlay.length > 0 ? 0 : -1;
    console.log(`[Queue] setQueue: ${queueToPlay.length} songs`);
    playerStore.setState((s) => {
      persistQueue(queueToPlay, nextIndex);
      return {
        ...s,
        queue: queueToPlay,
        originalQueue: isShuffle ? originalQueue : [],
        currentSong: queueToPlay[0] || null,
        lastQueueIndex: nextIndex,
        radioSession: {
          seedSongId: null,
          isActive: false,
          sessionHistoryIds: [],
        },
      };
    });
  },

  /** List bajao (pehle se). */
  playAll: (songs: PlayerSong[], startPlaying = true) => {
    if (songs.length === 0) return;
    const nextQueue = dedupeBySongId(songs);
    const { isShuffle } = playerStore.state;

    let queueToPlay = nextQueue;
    let originalQueue: PlayerSong[] = [];

    if (isShuffle && nextQueue.length > 1) {
      originalQueue = [...nextQueue];
      const first = nextQueue[0];
      const rest = shuffleArray(nextQueue.slice(1));
      queueToPlay = [first, ...rest];
    }

    console.log(
      `[Queue] playAll: ${queueToPlay.length} songs (Shuffle: ${isShuffle})`,
    );
    playerStore.setState((s) => {
      persistQueue(queueToPlay, 0);
      return {
        ...s,
        queue: queueToPlay,
        originalQueue: isShuffle ? originalQueue : [],
        currentSong: queueToPlay[0] || null,
        lastQueueIndex: 0,
        radioSession: {
          seedSongId: null,
          isActive: false,
          sessionHistoryIds: [],
        },
      };
    });

    if (startPlaying && queueToPlay[0]) {
      import("@/store/player/playback.actions").then(({ playbackActions }) => {
        playbackActions.play(queueToPlay[0]);
      });
    }
  },

  /** List ke diye index se bajao. */
  playAllFrom: (
    songs: PlayerSong[],
    startIndex: number,
    startPlaying = true,
  ) => {
    if (songs.length === 0) return;
    const nextQueue = dedupeBySongId(songs);
    const safeIndex = Math.min(Math.max(0, startIndex), nextQueue.length - 1);
    const { isShuffle } = playerStore.state;

    let queueToPlay = nextQueue;
    let playIndex = safeIndex;
    let originalQueue: PlayerSong[] = [];

    if (isShuffle && nextQueue.length > 1) {
      originalQueue = [...nextQueue];
      const selected = nextQueue[safeIndex];
      const others = nextQueue.filter((_, i) => i !== safeIndex);
      const shuffledOthers = shuffleArray(others);
      queueToPlay = [selected, ...shuffledOthers];
      playIndex = 0;
    }

    console.log(
      `[Queue] playAllFrom: ${queueToPlay.length} songs, starting at index ${playIndex} (Shuffle: ${isShuffle})`,
    );

    playerStore.setState((s) => {
      persistQueue(queueToPlay, playIndex);
      return {
        ...s,
        queue: queueToPlay,
        originalQueue: isShuffle ? originalQueue : [],
        currentSong: queueToPlay[playIndex] || null,
        lastQueueIndex: playIndex,
        radioSession: {
          seedSongId: null,
          isActive: false,
          sessionHistoryIds: [],
        },
      };
    });

    if (startPlaying && queueToPlay[playIndex]) {
      import("@/store/player/playback.actions").then(({ playbackActions }) => {
        playbackActions.play(queueToPlay[playIndex]);
      });
    }
  },

  /** Gaana bajao aur peeche se uske jaise gaane (radio) jodo. */
  playWithRadio: async (seedSong: PlayerSong) => {
    console.log(
      `[Queue] Starting Infinite Radio for song: "${seedSong.title}" (${seedSong.id})`,
    );
    const initialSong: PlayerSong = {
      ...seedSong,
      queueId:
        typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
          ? crypto.randomUUID()
          : `${seedSong.id}-${Date.now()}-${Math.random().toString(36).substring(7)}`,
    };

    // UI turant: loading dikhao aur gaane ki info
    playerStore.setState((s) => {
      persistQueue([initialSong], 0);
      return {
        ...s,
        queue: [initialSong],
        originalQueue: [],
        currentSong: initialSong,
        lastQueueIndex: 0,
        isPlaying: true,
        isLoading: true,
        currentTime: 0,
        radioSession: {
          seedSongId: seedSong.id,
          seedTitle: seedSong.title,
          isActive: true,
          sessionHistoryIds: [seedSong.id],
        },
      };
    });

    // songKey na ho tabhi DB se poori jaankari lao
    let effectiveSong = initialSong;
    if (!seedSong.songKey && seedSong.id) {
      try {
        const res = await musicApi.songs.getById(seedSong.id);
        if (res?.data) {
          const mapped = mapToPlayerSong({
            ...seedSong,
            ...res.data,
            id: seedSong.id,
          });
          effectiveSong = {
            ...mapped,
            queueId: initialSong.queueId,
          };
          playerStore.setState((s) => ({
            ...s,
            currentSong:
              s.currentSong?.queueId === initialSong.queueId
                ? effectiveSong
                : s.currentSong,
            queue: s.queue.map((item) =>
              item.queueId === initialSong.queueId ? effectiveSong : item,
            ),
          }));
        }
      } catch (err) {
        console.warn(
          `[Queue] Could not load song details from DB for "${seedSong.title}" (${seedSong.id}):`,
          err,
        );
      }
    }

    if (typeof window !== "undefined") {
      localStorage.setItem("last_current_time", "0");
      localStorage.setItem("last_current_song", JSON.stringify(effectiveSong));
    }

    const { playbackActions } = await import("@/store/player/playback.actions");
    playbackActions.play(effectiveSong);

    // Pehle se radio ka pehla batch lao (aage ke liye)
    setTimeout(() => {
      queueActions.refillQueue(true, "Radio session initialized");
    }, 80);
  },

  /** Gaane abhi wale ke baad jodo (duplicate / disliked chhod ke). */
  enqueue: (songs: PlayerSong[]) => {
    if (songs.length === 0) return;

    playerStore.setState((s) => {
      const dislikedSet = new Set(s.dislikedSongIds || []);
      // Disliked gaane hatao, aur pehla gaana abhi wala hi ho to wo bhi
      const filteredSongs = songs.filter((song, idx) => {
        if (dislikedSet.has(song.id)) return false;
        if (s.currentSong?.id && idx === 0 && song.id === s.currentSong?.id)
          return false;
        return true;
      });

      if (filteredSongs.length === 0) return s;

      // Har jode gaane ka apna alag queueId
      const preparedSongs: PlayerSong[] = filteredSongs.map((song) => ({
        ...song,
        queueId:
          typeof crypto !== "undefined" &&
          typeof crypto.randomUUID === "function"
            ? crypto.randomUUID()
            : `${song.id}-${Date.now()}-${Math.random().toString(36).substring(7)}`,
      }));

      // Abhi wale ke turant baad daalo - aage ki queue me sabse pehle
      const insertIdx = Math.min(
        Math.max(0, s.lastQueueIndex + 1),
        s.queue.length,
      );
      const nextQueue = [...s.queue];
      nextQueue.splice(insertIdx, 0, ...preparedSongs);

      const nextOriginal =
        s.originalQueue && s.originalQueue.length > 0
          ? (() => {
              const orig = [...s.originalQueue];
              orig.splice(insertIdx, 0, ...preparedSongs);
              return orig;
            })()
          : [];

      let nextCurrentSong = s.currentSong;
      let nextIndex = s.lastQueueIndex;
      if (!nextCurrentSong && nextQueue.length > 0) {
        nextCurrentSong = nextQueue[0];
        nextIndex = 0;
      }

      persistQueue(nextQueue, nextIndex >= 0 ? nextIndex : 0);
      console.log(
        `[Queue] Enqueued ${preparedSongs.length} songs at upcoming position ${insertIdx}. Total: ${nextQueue.length}`,
      );

      // Har gaane ka queue-add signal background me bhejo
      for (const song of preparedSongs) {
        musicApi.interactions.recordQueueAdd(song.id);
      }

      return {
        ...s,
        queue: nextQueue,
        originalQueue: nextOriginal,
        currentSong: nextCurrentSong,
        lastQueueIndex: nextIndex >= 0 ? nextIndex : 0,
      };
    });
  },

  /** Gaana turant agla bajao. */
  playNext: (song: PlayerSong) => {
    playerStore.setState((s) => {
      // Agla bajane wala gaana abhi wala hi ho to duplicate mat jodo
      if (s.currentSong && s.currentSong.id === song.id) {
        console.log(
          `[Queue] "${song.title}" is already the playing song. Skipping duplicate playNext.`,
        );
        return s;
      }

      const preparedSong: PlayerSong = {
        ...song,
        queueId:
          typeof crypto !== "undefined" &&
          typeof crypto.randomUUID === "function"
            ? crypto.randomUUID()
            : `${song.id}-${Date.now()}-${Math.random().toString(36).substring(7)}`,
      };

      if (s.queue.length === 0) {
        persistQueue([preparedSong], 0);
        return {
          ...s,
          queue: [preparedSong],
          originalQueue: [],
          currentSong: preparedSong,
          lastQueueIndex: 0,
        };
      }

      const updatedQueue = [...s.queue];
      const insertIdx = Math.min(
        Math.max(0, s.lastQueueIndex + 1),
        updatedQueue.length,
      );

      // insertIdx pe pehle se yahi gaana ho to dobara nahi
      if (updatedQueue[insertIdx] && updatedQueue[insertIdx].id === song.id) {
        console.log(`[Queue] "${song.title}" is already next in queue.`);
        return s;
      }

      // Aage ki queue me is gaane ki doosri copy hatao - saaf "play next" pe aaye
      const existingUpcomingIdx = updatedQueue.findIndex(
        (item, i) => i > s.lastQueueIndex && item.id === song.id,
      );
      if (existingUpcomingIdx !== -1) {
        updatedQueue.splice(existingUpcomingIdx, 1);
      }

      updatedQueue.splice(insertIdx, 0, preparedSong);

      persistQueue(updatedQueue, s.lastQueueIndex);
      console.log(
        `[Queue] Added "${song.title}" to play next at index ${insertIdx}.`,
      );

      return {
        ...s,
        queue: updatedQueue,
      };
    });
  },

  /** Queue ka ye gaana bajao. */
  playQueueItem: (index: number) => {
    const { queue } = playerStore.state;
    if (index < 0 || index >= queue.length) return;

    console.log(`[Queue] playQueueItem: playing song at index ${index}`);
    import("@/store/player/playback.actions").then(({ playbackActions }) => {
      playbackActions.play(queue[index]);
    });
  },

  /** Index se hatao. */
  removeFromQueue: (index: number) => {
    playerStore.setState((s) => {
      if (index < 0 || index >= s.queue.length) return s;

      const removedItem = s.queue[index];
      const nextQueue = [...s.queue];
      nextQueue.splice(index, 1);

      let nextOriginalQueue = s.originalQueue;
      if (removedItem && s.originalQueue && s.originalQueue.length > 0) {
        nextOriginalQueue = s.originalQueue.filter(
          (item) =>
            item.queueId !== removedItem.queueId && item.id !== removedItem.id,
        );
      }

      let nextIndex = s.lastQueueIndex;
      let nextCurrent = s.currentSong;
      let isPlaying = s.isPlaying;

      if (nextQueue.length === 0) {
        nextIndex = -1;
        nextCurrent = null;
        isPlaying = false;
      } else if (index < s.lastQueueIndex) {
        nextIndex = Math.max(0, s.lastQueueIndex - 1);
        nextCurrent = nextQueue[nextIndex] || null;
      } else if (index === s.lastQueueIndex) {
        nextIndex = Math.min(index, nextQueue.length - 1);
        nextCurrent = nextQueue[nextIndex] || null;
      }

      persistQueue(nextQueue, nextIndex);
      console.log(
        `[Queue] Removed item at index ${index}. Remaining: ${nextQueue.length}`,
      );

      if (removedItem?.id) {
        musicApi.interactions.recordQueueRemove(removedItem.id);
      }

      return {
        ...s,
        queue: nextQueue,
        originalQueue: nextOriginalQueue,
        currentSong: nextCurrent,
        lastQueueIndex: nextIndex,
        isPlaying,
      };
    });
  },

  /** Id se hatao (aage wale pehle). */
  removeSongFromQueue: (songId: string) => {
    const { queue, lastQueueIndex } = playerStore.state;
    // Pehle aage ki queue (abhi wale ke baad) se hatao
    let targetIdx = queue.findIndex(
      (s, i) => i > lastQueueIndex && s.id === songId,
    );
    if (targetIdx === -1) {
      targetIdx = queue.findIndex((s) => s.id === songId);
    }
    if (targetIdx !== -1) {
      queueActions.removeFromQueue(targetIdx);
    }
  },

  /** Aage ke saare hatao. */
  clearUpcomingQueue: () => {
    playerStore.setState((s) => {
      if (s.queue.length === 0) return s;
      const keepCount = Math.max(0, s.lastQueueIndex + 1);
      const removedUpcoming = s.queue.slice(keepCount);
      const nextQueue = s.queue.slice(0, keepCount);
      let nextOriginalQueue = s.originalQueue;
      if (s.originalQueue && s.originalQueue.length > 0) {
        const keptIds = new Set(
          nextQueue.map((item) => item.queueId || item.id),
        );
        nextOriginalQueue = s.originalQueue.filter((item) =>
          keptIds.has(item.queueId || item.id),
        );
      }
      persistQueue(nextQueue, s.lastQueueIndex);
      console.log(
        `[Queue] Cleared upcoming queue. Retained count: ${nextQueue.length}`,
      );

      for (const item of removedUpcoming) {
        if (item?.id) {
          musicApi.interactions.recordQueueRemove(item.id);
        }
      }

      return {
        ...s,
        queue: nextQueue,
        originalQueue: nextOriginalQueue,
      };
    });
  },

  /** Gaana khiskao (abhi wale se pehle nahi). */
  moveQueueItem: (fromIndex: number, toIndex: number) => {
    playerStore.setState((s) => {
      if (
        fromIndex < 0 ||
        fromIndex >= s.queue.length ||
        toIndex < 0 ||
        toIndex >= s.queue.length ||
        fromIndex === toIndex
      ) {
        return s;
      }

      // Aage ke gaane khiskate waqt abhi wale se pehle mat jaane do
      const minUpcomingIdx = Math.max(0, s.lastQueueIndex + 1);
      const safeFrom = fromIndex;
      const safeTo =
        fromIndex >= minUpcomingIdx
          ? Math.max(minUpcomingIdx, toIndex)
          : toIndex;

      if (safeFrom === safeTo) return s;

      const nextQueue = [...s.queue];
      const [item] = nextQueue.splice(safeFrom, 1);
      nextQueue.splice(safeTo, 0, item);

      let nextIndex = s.lastQueueIndex;
      if (safeFrom === s.lastQueueIndex) {
        nextIndex = safeTo;
      } else if (safeFrom < s.lastQueueIndex && safeTo >= s.lastQueueIndex) {
        nextIndex = s.lastQueueIndex - 1;
      } else if (safeFrom > s.lastQueueIndex && safeTo <= s.lastQueueIndex) {
        nextIndex = s.lastQueueIndex + 1;
      }

      persistQueue(nextQueue, nextIndex);
      return {
        ...s,
        queue: nextQueue,
        lastQueueIndex: nextIndex,
        currentSong: nextQueue[nextIndex] || s.currentSong,
      };
    });
  },

  /**
   * Queue ko recommended ya trending gaano se bharo.
   * Duplicate hatate waqt sirf AAGE ke gaane dekho,
   * taaki pehle baje gaane recommendation me wapas aa sakein.
   */
  /** Recommendations / trending se queue bharo. */
  refillQueue: async (
    isInit = false,
    reason = "Auto-refill",
  ): Promise<PlayerSong[]> => {
    if (activeRefillPromise) {
      console.log(
        `[Queue Refill] Refill already in progress. Awaiting in-flight promise (Reason: ${reason}).`,
      );
      return activeRefillPromise;
    }

    const { queue, currentSong, systemUser, lastQueueIndex, radioSession } =
      playerStore.state;

    const remaining = queue.length - (lastQueueIndex + 1);
    if (!isInit && remaining > 2 && reason !== "End of queue reached") {
      console.log(
        `[Queue Refill] ${remaining} songs remaining ahead. Skipping refill.`,
      );
      return [];
    }

    activeRefillPromise = (async () => {
      try {
        playerStore.setState((s) => ({ ...s, isRefilling: true }));
        const isLoggedIn = Boolean(systemUser?.id);
        const isRadioActive = Boolean(
          radioSession?.isActive && radioSession?.seedSongId,
        );

        console.group(`🎵 [Queue Refill Triggered] Reason: ${reason}`);
        console.log(
          `📊 Queue status: ${playerStore.state.queue.length} total songs | Current index: ${playerStore.state.lastQueueIndex} | Remaining ahead: ${Math.max(0, remaining)}`,
        );
        console.log(
          `📻 Radio mode: ${isRadioActive ? `ACTIVE (Seed: ${radioSession?.seedTitle || radioSession?.seedSongId})` : "INACTIVE (Standard recommendations)"}`,
        );
        console.log(
          `👤 User authentication: ${isLoggedIn ? `Logged in (${systemUser?.name || systemUser?.email || systemUser?.id})` : "Unauthenticated (Guest)"}`,
        );

        let res: any;
        if (isRadioActive) {
          try {
            const combinedExcludes = Array.from(
              new Set([
                ...(radioSession.sessionHistoryIds || []),
                ...(radioSession.skippedSongIds || []),
                ...(playerStore.state.dislikedSongIds || []),
              ]),
            );
            console.log(
              `📡 Endpoint: Requesting Radio stream for seed [${radioSession.seedSongId}] with ${combinedExcludes.length} exclusions...`,
            );
            res = await musicApi.interactions.getRadioSongs(
              radioSession.seedSongId!,
              combinedExcludes,
              10,
            );
            const data = res?.data?.data || res?.data;
            if (!data || (Array.isArray(data) && data.length === 0)) {
              console.log(
                "⚠️ Radio stream returned 0 tracks. Fallback: Requesting trending songs from GET /api/songs...",
              );
              res = await musicApi.interactions.getTrending(20);
            }
          } catch (err) {
            console.warn(
              "⚠️ Radio stream request failed. Fallback: Requesting trending songs...",
              err,
            );
            res = await musicApi.interactions.getTrending(20);
          }
        } else if (isLoggedIn) {
          try {
            console.log(
              "📡 Endpoint: Requesting recommendations / trending tracks...",
            );
            res = await musicApi.interactions.getRecommendations();
            const data = res?.data?.data || res?.data;
            if (!data || (Array.isArray(data) && data.length === 0)) {
              console.log(
                "⚠️ Recommendations returned 0 tracks. Fallback: Requesting trending songs from GET /api/songs...",
              );
              res = await musicApi.interactions.getTrending(20);
            }
          } catch (err) {
            console.warn(
              "⚠️ Recommendations request failed. Fallback: Requesting trending songs from GET /api/songs...",
              err,
            );
            res = await musicApi.interactions.getTrending(20);
          }
        } else {
          console.log(
            "ℹ️ [Queue Refill] User is unauthenticated. Skipping protected recommendation requests.",
          );
          console.groupEnd();
          return [];
        }

        if (res?.data) {
          const rawData = Array.isArray(res.data)
            ? res.data
            : res.data.data || [];

          console.log(
            `🎵 [FETCH SUMMARY] Raw songs fetched from API: ${rawData.length} tracks.`,
          );
          if (rawData.length === 0) {
            console.warn(
              "⚠️ [FETCH EMPTY]: API returned 0 songs from backend! Backend database catalog returned no available tracks.",
            );
          }

          const newSongs = mapListToPlayerSongs(rawData);
          const {
            queue: latestQueue,
            lastQueueIndex: latestIndex,
            currentSong: activeSong,
            dislikedSongIds,
          } = playerStore.state;
          const dislikedSet = new Set(dislikedSongIds || []);

          // Zaroori: sirf AAGE ke aur disliked gaane hatao, baje hue nahi.
          const upcomingSongs = latestQueue.slice(latestIndex + 1);
          const existingIds = new Set(upcomingSongs.map((s) => s.id));
          if (activeSong?.id) existingIds.add(activeSong.id);

          let uniqueNewSongs = newSongs.filter(
            (s) => !existingIds.has(s.id) && !dislikedSet.has(s.id),
          );

          // Sab duplicate nikle to sirf abhi wale gaane ko hatao (disliked phir bhi nahi)
          if (uniqueNewSongs.length === 0 && newSongs.length > 0) {
            uniqueNewSongs = newSongs.filter(
              (s) => s.id !== activeSong?.id && !dislikedSet.has(s.id),
            );
          }

          console.log(
            `✨ [UNIQUE FILTERED]: ${uniqueNewSongs.length} new songs added to queue.`,
          );

          if (uniqueNewSongs.length > 0) {
            playerStore.setState((s) => {
              const updatedQueue = [...s.queue, ...uniqueNewSongs];
              const nextHistory = isRadioActive
                ? Array.from(
                    new Set([
                      ...(s.radioSession?.sessionHistoryIds || []),
                      ...uniqueNewSongs.map((song) => song.id),
                    ]),
                  )
                : s.radioSession?.sessionHistoryIds || [];

              console.log(
                `📈 [QUEUE SIZE UPDATE]: Previous: ${s.queue.length} songs ➔ New total: ${updatedQueue.length} songs.`,
              );
              persistQueue(updatedQueue, s.lastQueueIndex);
              return {
                ...s,
                queue: updatedQueue,
                radioSession: {
                  ...s.radioSession,
                  sessionHistoryIds: nextHistory,
                },
              };
            });

            // Player me koi gaana nahi to pehla gaana current
            const { currentSong: cur } = playerStore.state;
            if (!cur && uniqueNewSongs.length > 0) {
              console.log(
                `▶️ [PLAYER LOAD]: Auto-loading first song into player bar: "${uniqueNewSongs[0].title}"`,
              );
              playerStore.setState((s) => ({
                ...s,
                currentSong: uniqueNewSongs[0],
                lastQueueIndex: 0,
                isPlaying: false,
              }));
              persistQueue(playerStore.state.queue, 0);
            }
            console.groupEnd();
            return uniqueNewSongs;
          }
        }
        console.groupEnd();
        return [];
      } catch (err) {
        console.error("❌ Exception during queue refill:", err);
        console.groupEnd();
        return [];
      } finally {
        activeRefillPromise = null;
        playerStore.setState((s) => ({ ...s, isRefilling: false }));
      }
    })();

    return activeRefillPromise;
  },

  /** Poori queue khaali. */
  clearQueue: () => {
    console.log("[Queue] Clearing queue...");
    if (typeof window !== "undefined") {
      localStorage.removeItem("last_queue");
      localStorage.removeItem("last_queue_index");
    }
    playerStore.setState((s) => ({
      ...s,
      queue: [],
      lastQueueIndex: -1,
      currentSong: null,
      isPlaying: false,
      currentTime: 0,
      duration: 0,
      qualityTracks: [],
    }));
  },

  /** Shuru me queue taiyar. */
  initQueue: async () => {
    const { queue, systemUser } = playerStore.state;
    if (queue.length === 0 && systemUser?.id) {
      await queueActions.refillQueue(true, "App initialisation (empty queue)");
    }
  },

  /** Agla gaana: skip telemetry, repeat, refill, rolling window, radio seed. */
  next: (isExplicitSkip = true) => {
    const {
      queue,
      lastQueueIndex,
      repeatMode,
      currentSong,
      currentTime,
      duration,
      radioSession,
    } = playerStore.state;

    // Skip ki saza (-1.0) sirf tab jab user ne 75% se pehle khud skip kiya
    const listenRatio = duration > 0 ? currentTime / duration : 0;
    if (isExplicitSkip && currentSong?.id && listenRatio < 0.75) {
      console.log(
        `[Interaction] Recording explicit skip (-1.0) for "${currentSong.title}" (Listened: ${(listenRatio * 100).toFixed(1)}%)`,
      );
      if (radioSession.isActive) {
        playerStore.setState((s) => ({
          ...s,
          radioSession: {
            ...s.radioSession,
            skippedSongIds: Array.from(
              new Set([
                ...(s.radioSession.skippedSongIds || []),
                currentSong.id,
              ]),
            ),
          },
        }));
      }
      import("@/store/player/playback.actions").then(({ playbackActions }) => {
        playbackActions.recordSkip(currentSong.id);
        playbackActions.cancelSearchPlay();
      });
    } else if (
      currentSong?.id &&
      listenRatio >= 0.75 &&
      radioSession.isActive
    ) {
      // Radio ka seed badlo: user ne ye gaana poora suna - aage ka radio iske hisaab se
      playerStore.setState((s) => ({
        ...s,
        radioSession: {
          ...s.radioSession,
          seedSongId: currentSong.id,
          seedTitle: currentSong.title,
        },
      }));
    }

    console.log(
      `[Queue Next] Current Index: ${lastQueueIndex}, Queue Length: ${queue.length}, Repeat: ${repeatMode}`,
    );

    // Queue khaali ho to bharne ki koshish
    if (queue.length === 0) {
      console.log("[Queue Next] Queue is empty. Triggering refill...");
      queueActions
        .refillQueue(false, "next() called on empty queue")
        .then(() => {
          const { queue: refilled } = playerStore.state;
          if (refilled.length > 0) {
            import("@/store/player/playback.actions").then(
              ({ playbackActions }) => {
                playbackActions.play(refilled[0]);
              },
            );
          }
        });
      return;
    }

    const workingQueue = [...queue];
    const nextIdx = lastQueueIndex + 1;

    // Repeat "one" nahi hai to abhi wale jaisa lagataar duplicate hatao
    if (repeatMode !== "one" && currentSong?.id) {
      while (
        nextIdx < workingQueue.length &&
        workingQueue[nextIdx].id === currentSong.id
      ) {
        console.log(
          `[Queue Next] Removed duplicate consecutive track: "${workingQueue[nextIdx].title}" (${workingQueue[nextIdx].id})`,
        );
        workingQueue.splice(nextIdx, 1);
      }
    }

    // Aakhir se 2 gaane pehle background me queue bharo
    if (workingQueue.length - (nextIdx + 1) <= 2) {
      queueActions.refillQueue(
        false,
        "Proactive background refill near end of queue",
      );
    }

    if (nextIdx < workingQueue.length) {
      console.log(
        `[Queue Next] Advancing to song index ${nextIdx}: "${workingQueue[nextIdx].title}"`,
      );

      // Rolling window: naye index ke peeche MAX_HISTORY se zyada baje gaane hatao
      const { trimmedQueue, adjustedIndex } = applyRollingWindow(
        workingQueue,
        nextIdx,
      );

      playerStore.setState((s) => ({
        ...s,
        queue: trimmedQueue,
        lastQueueIndex: adjustedIndex,
      }));

      persistQueue(trimmedQueue, adjustedIndex);
      import("@/store/player/playback.actions").then(({ playbackActions }) =>
        playbackActions.play(trimmedQueue[adjustedIndex]),
      );
    } else if (repeatMode === "all" || repeatMode === "one") {
      console.log(
        "[Queue Next] Reached end of queue. Looping back to start of playlist.",
      );
      if (queue.length > 0) {
        persistQueue(queue, 0);
        import("@/store/player/playback.actions").then(({ playbackActions }) =>
          playbackActions.play(queue[0]),
        );
      }
    } else {
      console.log(
        "[Queue Next] Reached end of queue. Awaiting recommendations/radio refill...",
      );
      // Radio mode me nahi the to abhi wale gaane ko radio ka seed banao - gaane chalte rahein
      if (!playerStore.state.radioSession.isActive && currentSong?.id) {
        console.log(
          `📻 [Autoplay Promotion] Promoting "${currentSong.title}" as Radio Seed for infinite autoplay.`,
        );
        playerStore.setState((s) => ({
          ...s,
          radioSession: {
            seedSongId: currentSong.id,
            seedTitle: currentSong.title,
            isActive: true,
            sessionHistoryIds: [currentSong.id],
          },
        }));
      }
      queueActions.refillQueue(false, "End of queue reached").then(() => {
        const {
          queue: updatedQueue,
          lastQueueIndex: updatedIdx,
          currentSong: activeSong,
          repeatMode: activeRepeat,
        } = playerStore.state;
        const workingRefilled = [...updatedQueue];
        const targetIdx = updatedIdx + 1;

        if (activeRepeat !== "one" && activeSong?.id) {
          while (
            targetIdx < workingRefilled.length &&
            workingRefilled[targetIdx].id === activeSong.id
          ) {
            console.log(
              `[Queue Next] Removed duplicate consecutive track from refilled queue: "${workingRefilled[targetIdx].title}"`,
            );
            workingRefilled.splice(targetIdx, 1);
          }
        }

        if (targetIdx < workingRefilled.length) {
          console.log(
            `[Queue Next] Auto-playing refilled recommended song at index ${targetIdx}: "${workingRefilled[targetIdx].title}"`,
          );
          const { trimmedQueue, adjustedIndex } = applyRollingWindow(
            workingRefilled,
            targetIdx,
          );
          playerStore.setState((s) => ({
            ...s,
            queue: trimmedQueue,
            lastQueueIndex: adjustedIndex,
          }));
          persistQueue(trimmedQueue, adjustedIndex);
          import("@/store/player/playback.actions").then(
            ({ playbackActions }) =>
              playbackActions.play(trimmedQueue[adjustedIndex]),
          );
        } else if (workingRefilled.length > 0) {
          console.log("[Queue Next] Restarting from first song as fallback.");
          persistQueue(workingRefilled, 0);
          import("@/store/player/playback.actions").then(
            ({ playbackActions }) => playbackActions.play(workingRefilled[0]),
          );
        } else {
          console.log(
            "[Queue Next] No new tracks available. Stopping playback.",
          );
          import("@/store/player/playback.actions").then(
            ({ playbackActions }) => {
              playbackActions.setIsPlaying(false);
            },
          );
        }
      });
    }
  },

  /**
   * Queue me pichhle gaane pe jao.
   */
  /** Pichhla gaana (3 second se zyada baja ho to shuru se). */
  previous: () => {
    const { queue, lastQueueIndex, currentTime } = playerStore.state;

    console.log(
      `[Queue Prev] Current Index: ${lastQueueIndex}, Time: ${currentTime.toFixed(1)}s`,
    );

    // 3 second se zyada baja ho to abhi wala hi shuru se
    if (currentTime > 3) {
      console.log("[Queue Prev] >3s played. Restarting current track.");
      import("@/store/player/playback.actions").then(({ playbackActions }) =>
        playbackActions.setCurrentTime(0),
      );
      return;
    }

    const prevIdx = lastQueueIndex - 1;
    if (prevIdx >= 0 && prevIdx < queue.length) {
      console.log(
        `[Queue Prev] Moving to previous song at index ${prevIdx}: "${queue[prevIdx].title}"`,
      );
      persistQueue(queue, prevIdx);
      import("@/store/player/playback.actions").then(({ playbackActions }) =>
        playbackActions.play(queue[prevIdx]),
      );
    } else if (queue.length > 0 && lastQueueIndex >= 0) {
      console.log("[Queue Prev] Already at start of queue. Restarting track.");
      import("@/store/player/playback.actions").then(({ playbackActions }) =>
        playbackActions.setCurrentTime(0),
      );
    }
  },

  /**
   * Saaf 'nahi pasand': gaana dislike / chhupao.
   * Queue se hatao, disliked list me daalo, baj raha ho to agla,
   * Recombee ko -1.0 rating aur chhota message (toast).
   */
  /** Dislike: hatao, list me daalo, Recombee ko -1, message. */
  dislikeSong: (songId: string) => {
    if (!songId) return;
    const { currentSong } = playerStore.state;

    const updatedDisliked = Array.from(
      new Set([...(playerStore.state.dislikedSongIds || []), songId]),
    );
    if (typeof window !== "undefined") {
      try {
        localStorage.setItem(
          "audiomelody_disliked_songs",
          JSON.stringify(updatedDisliked),
        );
      } catch {}
    }

    playerStore.setState((s) => ({
      ...s,
      dislikedSongIds: updatedDisliked,
      queue: s.queue.filter((item) => item.id !== songId),
      originalQueue: s.originalQueue.filter((item) => item.id !== songId),
      radioSession: {
        ...s.radioSession,
        skippedSongIds: Array.from(
          new Set([...(s.radioSession.skippedSongIds || []), songId]),
        ),
      },
    }));

    import("@/store/player/playback.actions").then(({ playbackActions }) => {
      playbackActions.recordDislike(songId);
    });

    if (currentSong?.id === songId) {
      queueActions.next(true);
    }

    toast.success("We won't recommend this song again");
  },
};
