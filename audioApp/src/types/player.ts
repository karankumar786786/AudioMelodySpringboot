/** Player aur queue ke types. */
import { Song } from "./entity/SongEntity";

/** Repeat: none = nahi, one = wahi gaana, all = poori queue. */
export type RepeatMode = "none" | "one" | "all";

/** Kya chal raha hai: sirf audio, canvas ke saath, ya poora video. */
export type PlaybackMode = "audio" | "canvas" | "fullVideo";

/**
 * PlayerSong = Song + bajane ke liye taiyar CDN URLs.
 * Sirf abhi wala gaana (+ pehle se load standby) PlayerSong banta hai;
 * queue khud halke Song objects rakhti hai.
 */
export interface PlayerSong extends Song {
  queueId: string; // Queue ki is entry ka unique id (ek gaana do baar ho to bhi alag)
  audioStreamUrl: string; // S3 HLS audio: {S3_BASE_URL}/{songKey}/master.m3u8
  videoStreamUrl?: string; // S3 HLS poora video: {S3_BASE_URL}/{fullVideoKey}/master.m3u8
  coverUrl: string; // ImageKit URL (jaise 400x400)
  posterUrl: string; // ImageKit URL (jaise 720x720)
  canvasVideoUrl?: string; // ImageKit URL - loop wala chhota canvas video
}

/** Radio session ki jaankari (seed gaana, recommId...). */
export interface RadioSession {
  seedSongId: string | null;
  seedTitle?: string;
  seedSong?: Song;
  isActive: boolean;
  sessionHistoryIds: string[];
  skippedSongIds: string[];
}

/** Queue slice ki state. */
export interface QueueState {
  queue: Song[];
  currentIndex: number;

  // Shuffle: poori queue copy karne ke bajaye index ka order rakho.
  // null = shuffle nahi; number[] = shuffle hua order.
  shuffleOrder: number[] | null;

  repeatMode: RepeatMode;
  isShuffle: boolean;
  dislikedSongIds: string[];
  isRefilling: boolean;
  isLoading?: boolean;
  radioSession: RadioSession;
}

/** VideoQuality ka data shape. */
export type VideoQuality = "auto" | "1080p" | "720p" | "480p" | "360p";
/** AudioQuality ka data shape. */
export type AudioQuality = "auto" | "lossless" | "high" | "standard";

/** PlayerState ka data shape. */
export interface PlayerState {
  currentSong: PlayerSong | null;
  isPlaying: boolean;      
  isLoading: boolean;
  currentTime: number; // second me
  duration: number; // second me
  bufferedTime: number; // second me
  seekTarget: number | null;
  volume: number; // 0.0 to 1.0
  isMuted: boolean;
  playbackRate: number; // default: 1 (1x)
  selectedQuality: VideoQuality; // default: "auto"
  audioQuality: AudioQuality; // default: "auto"
  sleepTimer: number | null; // minute me, null = band
  crossfadeSeconds: number; // 0 = band (gapless), 12 tak
  dominantColor: string;
  playbackMode: PlaybackMode;
}
