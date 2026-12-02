/** Queue (aage bajne wale gaane) ki Redux state: list, index, shuffle, repeat, radio, dislikes. */
import { createSlice, PayloadAction } from "@reduxjs/toolkit";
import { Song, QueueState, RepeatMode } from "@/types";
import { shuffleArray } from "@/utils/playerUtils";
import { clearAuthToken } from "./authSlice";

const initialState: QueueState = {
  queue: [],
  currentIndex: -1,
  shuffleOrder: null,
  repeatMode: "none",
  isShuffle: false,
  dislikedSongIds: [],
  isRefilling: false,
  isLoading: false,
  radioSession: {
    seedSongId: null,
    seedTitle: undefined,
    isActive: false,
    sessionHistoryIds: [],
    skippedSongIds: [],
  },
};

/**
 * Design note: `currentIndex` HAMESHA `queue` ka asli index hai, aur `queue` ka order bilkul wahi
 * hai jisme gaane bajenge. Shuffle sach me abhi wale ke baad ke gaane ulat-pulat kar deta hai,
 * isliye Redux aur native player kabhi alag nahi sochte. `shuffleOrder` type me hai par hamesha null.
 */

/** Queue slice. */
export const queueSlice = createSlice({
  name: "queue",
  initialState,
  reducers: {
    setQueue: (
      state,
      action: PayloadAction<{ queue: Song[]; index?: number }>,
    ) => {
      const q = action.payload.queue;
      state.queue = q;
      const idx = action.payload.index !== undefined ? action.payload.index : 0;
      state.currentIndex = q.length === 0 ? -1 : Math.min(Math.max(0, idx), q.length - 1);
      state.shuffleOrder = null;
    },
    /** Aakhir me ek ya kai gaane jodo. */
    addToQueue: (state, action: PayloadAction<Song | Song[]>) => {
      const items = Array.isArray(action.payload)
        ? action.payload
        : [action.payload];
      state.queue.push(...items);
    },
    /** Gaana abhi wale ke turant baad daalo. */
    playNextTrack: (state, action: PayloadAction<Song>) => {
      const insertIdx = Math.max(0, state.currentIndex + 1);
      state.queue.splice(insertIdx, 0, action.payload);
      if (state.currentIndex < 0) state.currentIndex = 0;
    },
    /** Index se gaana hatao (index sahi rakho). */
    removeFromQueue: (state, action: PayloadAction<number>) => {
      const idx = action.payload;
      if (idx < 0 || idx >= state.queue.length) return;
      state.queue.splice(idx, 1);
      if (state.queue.length === 0) {
        state.currentIndex = -1;
      } else if (idx < state.currentIndex) {
        state.currentIndex -= 1;
      } else if (idx === state.currentIndex) {
        // Bajta hua gaana hataya: agla gaana isi jagah aa jaata hai.
        state.currentIndex = Math.min(state.currentIndex, state.queue.length - 1);
      }
    },
    /** Id se gaana hatao. */
    removeSongFromQueue: (state, action: PayloadAction<string>) => {
      const songId = action.payload;
      const idx = state.queue.findIndex(
        (s, i) => i > state.currentIndex && s.id === songId,
      );
      if (idx !== -1) {
        state.queue.splice(idx, 1);
      }
    },
    /** Poori queue khaali. */
    clearQueue: (state) => {
      state.queue = [];
      state.currentIndex = -1;
      state.shuffleOrder = null;
    },
    /** Sirf aage wale gaane hatao. */
    clearUpcomingQueue: (state) => {
      const keepCount = Math.max(0, state.currentIndex + 1);
      state.queue = state.queue.slice(0, keepCount);
    },
    /** Index set karo. */
    setQueueIndex: (state, action: PayloadAction<number>) => {
      state.currentIndex = action.payload;
    },
    /** Agle gaane pe (repeat-all ho to aakhir ke baad shuru pe). */
    advanceToNextTrack: (state) => {
      if (state.queue.length === 0) return;
      if (state.currentIndex < state.queue.length - 1) {
        state.currentIndex += 1;
      } else if (state.repeatMode === "all") {
        state.currentIndex = 0;
      }
    },
    /** Pichhle gaane pe. */
    retreatToPrevTrack: (state) => {
      if (state.queue.length === 0) return;
      if (state.currentIndex > 0) {
        state.currentIndex -= 1;
      }
    },
    /** Shuffle on / off. */
    toggleShuffle: (state) => {
      state.isShuffle = !state.isShuffle;
      state.shuffleOrder = null;
      // Sirf abhi wale ke BAAD ke gaane shuffle; pichhle aur abhi wala
      // apni jagah rahte hain. Shuffle band karne par order jaisa hai waisa rehta hai.
      if (state.isShuffle && state.currentIndex >= 0) {
        const head = state.queue.slice(0, state.currentIndex + 1);
        const tail = state.queue.slice(state.currentIndex + 1);
        if (tail.length > 1) {
          state.queue = [...head, ...shuffleArray(tail)];
        }
      }
    },
    /** Repeat: none -> all -> one -> none. */
    toggleRepeat: (state) => {
      const nextModes: Record<RepeatMode, RepeatMode> = {
        none: "all",
        all: "one",
        one: "none",
      };
      state.repeatMode = nextModes[state.repeatMode] || "none";
    },
    /** Repeat mode set. */
    setRepeatMode: (state, action: PayloadAction<RepeatMode>) => {
      state.repeatMode = action.payload;
    },
    /** Recommendations se queue bhar rahe hain? */
    setIsRefilling: (state, action: PayloadAction<boolean>) => {
      state.isRefilling = action.payload;
    },
    /** Queue load ho rahi hai? */
    setIsLoadingQueue: (state, action: PayloadAction<boolean>) => {
      state.isLoading = action.payload;
    },
    startRadioSession: (
      state,
      action: PayloadAction<{ seedSongId: string; seedTitle?: string; seedSong?: Song }>,
    ) => {
      state.radioSession = {
        seedSongId: action.payload.seedSongId,
        seedTitle: action.payload.seedTitle,
        seedSong: action.payload.seedSong,
        isActive: true,
        sessionHistoryIds: [action.payload.seedSongId],
        skippedSongIds: [],
      };
    },
    /** Radio session khatam (recommId wagairah hatao). */
    endRadioSession: (state) => {
      state.radioSession = {
        seedSongId: null,
        seedTitle: undefined,
        seedSong: undefined,
        isActive: false,
        sessionHistoryIds: [],
        skippedSongIds: [],
      };
    },
    /** Gaana dislike list me daalo. */
    dislikeSong: (state, action: PayloadAction<string>) => {
      const songId = action.payload;
      if (!state.dislikedSongIds.includes(songId)) {
        state.dislikedSongIds.push(songId);
      }
    },
    /** Dislike on / off. */
    toggleDislikeSong: (state, action: PayloadAction<string>) => {
      const songId = action.payload;
      const idx = state.dislikedSongIds.indexOf(songId);
      if (idx >= 0) {
        state.dislikedSongIds.splice(idx, 1);
      } else {
        state.dislikedSongIds.push(songId);
      }
    },
    /** Drag se gaane ka order badlo (index sahi rakho). */
    reorderQueue: (
      state,
      action: PayloadAction<{ fromIndex: number; toIndex: number }>,
    ) => {
      const { fromIndex, toIndex } = action.payload;
      if (
        fromIndex < 0 ||
        fromIndex >= state.queue.length ||
        toIndex < 0 ||
        toIndex >= state.queue.length ||
        fromIndex === toIndex
      ) {
        return;
      }
      const [item] = state.queue.splice(fromIndex, 1);
      if (!item) return;
      state.queue.splice(toIndex, 0, item);

      if (fromIndex === state.currentIndex) {
        state.currentIndex = toIndex;
      } else if (
        fromIndex < state.currentIndex &&
        toIndex >= state.currentIndex
      ) {
        state.currentIndex -= 1;
      } else if (
        fromIndex > state.currentIndex &&
        toIndex <= state.currentIndex
      ) {
        state.currentIndex += 1;
      }
    },
  },
  extraReducers: (builder) => {
    builder.addCase(clearAuthToken.fulfilled, () => {
      return initialState;
    });
  },
});

// Helper selector: queue se abhi ka gaana
export function selectCurrentSongFromQueue(state: QueueState): Song | null {
  if (state.currentIndex < 0 || state.queue.length === 0) return null;
  return state.queue[state.currentIndex] || null;
}

// Helper selector: aane wale gaane
export function selectUpcomingSongs(state: QueueState, count = 5): Song[] {
  if (state.currentIndex < 0) return [];
  return state.queue.slice(state.currentIndex + 1, state.currentIndex + 1 + count);
}

export const {
  setQueue,
  addToQueue,
  playNextTrack,
  removeFromQueue,
  removeSongFromQueue,
  clearQueue,
  clearUpcomingQueue,
  setQueueIndex,
  advanceToNextTrack,
  retreatToPrevTrack,
  toggleShuffle,
  toggleRepeat,
  setRepeatMode,
  setIsRefilling,
  setIsLoadingQueue,
  startRadioSession,
  endRadioSession,
  dislikeSong,
  toggleDislikeSong,
  reorderQueue,
} = queueSlice.actions;

export default queueSlice.reducer;