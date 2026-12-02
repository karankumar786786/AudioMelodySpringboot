/**
 * Player ki state (Redux): abhi ka gaana, play / pause, time, volume, quality, sleep timer...
 * Asli audio audioPlayerService bajata hai; ye slice sirf UI ke liye haalat rakhta hai.
 */
import { createSlice, PayloadAction } from "@reduxjs/toolkit";
import { PlayerSong, PlayerState, PlaybackMode, VideoQuality, AudioQuality } from "@/types";
import { stringToSolidDarkColor } from "@/utils/colorUtils";
import { clearAuthToken } from "./authSlice";
import { clampCrossfadeSeconds } from "@/service/player/transitionMath";

const initialState: PlayerState = {
  currentSong: null,
  isPlaying: false,
  isLoading: false,
  currentTime: 0,
  duration: 0,
  bufferedTime: 0,
  seekTarget: null,
  volume: 1,
  isMuted: false,
  playbackRate: 1,
  selectedQuality: "auto",
  audioQuality: "auto",
  sleepTimer: null,
  crossfadeSeconds: 0,
  dominantColor: "#1A1A1A",
  playbackMode: "audio",
};

/** Player slice. Zyadatar reducers "set*" hain - bas wo value state me likh dete hain. */
export const playerSlice = createSlice({
  name: "player",
  initialState,
  reducers: {
    /** Naya gaana set karo (aur uski duration / time reset). */
    setCurrentSong: (state, action: PayloadAction<PlayerSong | null>) => {
      state.currentSong = action.payload;
      state.currentTime = 0;
      state.seekTarget = null;
      if (action.payload?.duration) {
        state.duration = action.payload.duration;
      }
      if (action.payload) {
        const fallbackKey = `${action.payload.title || ""}-${action.payload.artistName || ""}-${action.payload.id || ""}`;
        state.dominantColor = stringToSolidDarkColor(fallbackKey);
      } else {
        state.dominantColor = "#1A1A1A";
      }
    },
    setIsPlaying: (state, action: PayloadAction<boolean>) => {
      state.isPlaying = action.payload;
    },
    /** Play / pause ulta karo. */
    togglePlay: (state) => {
      state.isPlaying = !state.isPlaying;
    },
    setIsLoading: (state, action: PayloadAction<boolean>) => {
      state.isLoading = action.payload;
    },
    setCurrentTime: (state, action: PayloadAction<number>) => {
      state.currentTime = action.payload;
    },
    setDuration: (state, action: PayloadAction<number>) => {
      state.duration = action.payload;
    },
    setBufferedTime: (state, action: PayloadAction<number>) => {
      state.bufferedTime = action.payload;
    },
    setSeekTarget: (state, action: PayloadAction<number | null>) => {
      state.seekTarget = action.payload;
    },
    setVolume: (state, action: PayloadAction<number>) => {
      state.volume = Math.max(0, Math.min(1, action.payload));
    },
    setIsMuted: (state, action: PayloadAction<boolean>) => {
      state.isMuted = action.payload;
    },
    setPlaybackRate: (state, action: PayloadAction<number>) => {
      state.playbackRate = action.payload;
    },
    setSelectedQuality: (state, action: PayloadAction<VideoQuality>) => {
      state.selectedQuality = action.payload;
    },
    setAudioQuality: (state, action: PayloadAction<AudioQuality>) => {
      state.audioQuality = action.payload;
    },
    setSleepTimer: (state, action: PayloadAction<number | null>) => {
      state.sleepTimer = action.payload;
    },
    setCrossfadeSeconds: (state, action: PayloadAction<number>) => {
      state.crossfadeSeconds = clampCrossfadeSeconds(action.payload);
    },
    setDominantColor: (state, action: PayloadAction<string>) => {
      state.dominantColor = action.payload;
    },
    setPlaybackMode: (state, action: PayloadAction<PlaybackMode>) => {
      state.playbackMode = action.payload;
    },
    /** Sab default pe (crossfade chhod ke). */
    resetPlayer: (state) => {
      state.currentSong = null;
      state.isPlaying = false;
      state.isLoading = false;
      state.currentTime = 0;
      state.duration = 0;
      state.bufferedTime = 0;
      state.seekTarget = null;
      state.playbackMode = "audio";
    },
  },
  extraReducers: (builder) => {
    builder.addCase(clearAuthToken.fulfilled, (state) => {
      // Crossfade device ki setting hai (PlayerStore me), account ki nahi - isliye logout pe bhi rehti hai.
      return { ...initialState, crossfadeSeconds: state.crossfadeSeconds };
    });
  },
});

export const {
  setCurrentSong,
  setIsPlaying,
  togglePlay,
  setIsLoading,
  setCurrentTime,
  setDuration,
  setBufferedTime,
  setSeekTarget,
  setVolume,
  setIsMuted,
  setPlaybackRate,
  setSelectedQuality,
  setAudioQuality,
  setSleepTimer,
  setCrossfadeSeconds,
  setDominantColor,
  setPlaybackMode,
  resetPlayer,
} = playerSlice.actions;

export default playerSlice.reducer;

