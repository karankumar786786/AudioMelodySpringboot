/** Player ke helpers: PlayerSong banana, time / plays format. */
import { type Song } from "./api/types";
import { getImageUrl } from "./image-utils";

const S3_BASE_URL =
  process.env.NEXT_PUBLIC_S3_BASE_URL ||
  "https://br-fancy-forest-bixci2t8.storage.c-5.ap-southeast-1.aws.neon.tech/one-melody-production";

/** S3 key se poora media URL (Shorts ka HLS / thumbnail). Key na ho to undefined. */
export function getMediaUrl(key?: string | null): string | undefined {
  if (!key) return undefined;
  return `${S3_BASE_URL}/${key.replace(/^\/+/, "")}`;
}

/** HLS ki ek quality. */
export interface QualityTrack {
  index: number;
  bandwidth: number;
  label: string;
}

/** Bajane ke liye taiyar gaana (URLs ke saath). */
export interface PlayerSong extends Song {
  queueId: string; // Queue ki is entry ka unique id
  streamUrl: string;
  coverUrl: string;
  captionUrl?: string;
  posterUrl: string;
}

/**
 * Duration (second ya millisecond) ko mm:ss ya hh:mm:ss me badlo.
 */
export function formatDuration(val?: number | string | null): string {
  if (val === undefined || val === null || val === "") return "0:00";
  const num = typeof val === "string" ? parseFloat(val) : val;
  if (isNaN(num) || !isFinite(num) || num <= 0) return "0:00";

  // 10,000 se bada ho to shayad milliseconds hai, seconds nahi
  const totalSeconds = num > 10000 ? Math.floor(num / 1000) : Math.floor(num);
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;

  if (hours > 0) {
    return `${hours}:${minutes.toString().padStart(2, "0")}:${seconds.toString().padStart(2, "0")}`;
  }
  return `${minutes}:${seconds.toString().padStart(2, "0")}`;
}

/** Song -> PlayerSong (stream / image URLs ke saath). */
export function mapToPlayerSong(song: any): PlayerSong {
  const songKey = song.songKey;
  const fullVideoKey = song.fullVideoKey || undefined;
  const effectiveKey = songKey || fullVideoKey;
  const streamBase = effectiveKey ? `${S3_BASE_URL}/${effectiveKey}` : "";
  const videoKey = song.videoKey || undefined;
  const imageKey = song.imageKey || "";

  return {
    ...song,
    fullVideoKey,
    videoKey,
    imageKey,
    queueId:
      typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
        ? crypto.randomUUID()
        : Math.random().toString(36).substring(7),
    streamUrl: streamBase ? `${streamBase}/master.m3u8` : "",
    captionUrl: streamBase ? `${streamBase}/caption.vtt` : undefined,
    coverUrl:
      getImageUrl(imageKey, {
        width: 400,
        height: 400,
        focus: "auto",
        aspectRatio: "1-1",
      }) || "",
    posterUrl:
      getImageUrl(imageKey, {
        width: 720,
        height: 720,
        focus: "auto",
        aspectRatio: "1-1",
        quality: 90,
      }) || "",
  };
}

/** Kisi bhi shape ka gaana -> PlayerSong. */
export function normalizePlayerSong(song: any): PlayerSong {
  const songKey = song.songKey;
  const fullVideoKey = song.fullVideoKey || undefined;
  const effectiveKey = songKey || fullVideoKey;
  const streamBase = effectiveKey ? `${S3_BASE_URL}/${effectiveKey}` : "";
  const videoKey = song.videoKey || undefined;
  const imageKey = song.imageKey || "";

  return {
    ...song,
    fullVideoKey,
    videoKey,
    imageKey,
    queueId:
      song.queueId ||
      (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
        ? crypto.randomUUID()
        : Math.random().toString(36).substring(7)),
    streamUrl: streamBase ? `${streamBase}/master.m3u8` : "",
    captionUrl: streamBase ? `${streamBase}/caption.vtt` : undefined,
    coverUrl:
      getImageUrl(imageKey, {
        width: 400,
        height: 400,
        focus: "auto",
        aspectRatio: "1-1",
      }) || "",
    posterUrl:
      getImageUrl(imageKey, {
        width: 720,
        height: 720,
        focus: "auto",
        aspectRatio: "1-1",
        quality: 90,
      }) || "",
    fullVideoUrl: fullVideoKey ? `${S3_BASE_URL}/${fullVideoKey}/master.m3u8` : undefined,
  };
}

/** Kai Songs -> PlayerSongs. */
export function mapListToPlayerSongs(songs: Song[]): PlayerSong[] {
  return songs.map(mapToPlayerSong);
}

/** Gaane ke poore video ka HLS URL (S3 pe Shaka se bana) */
export function getFullVideoHlsUrl(song: any): string | undefined {
  const fullVideoKey = song?.fullVideoKey;
  if (!fullVideoKey) return undefined;
  return `${S3_BASE_URL}/${fullVideoKey}/master.m3u8`;
}

/** Poore video ka DASH URL */
export function getFullVideoDashUrl(song: any): string | undefined {
  const fullVideoKey = song?.fullVideoKey;
  if (!fullVideoKey) return undefined;
  return `${S3_BASE_URL}/${fullVideoKey}/master.mpd`;
}

/**
 * Plays ki ginti ko saaf text me badlo.
 * Example:
 *   formatStreamCount(0) => "0 plays"
 *   formatStreamCount(1) => "1 play"
 *   formatStreamCount(1420) => "1,420 plays"
 *   formatStreamCount(15200) => "15.2K plays"
 *   formatStreamCount(1200000) => "1.2M plays"
 */
export function formatStreamCount(
  val?: number | string | null,
  compact: boolean = false,
  includeLabel: boolean = true
): string {
  if (val === undefined || val === null || val === "") {
    return includeLabel ? "0 plays" : "0";
  }
  const num = typeof val === "string" ? parseInt(val, 10) : Math.floor(Number(val));
  if (isNaN(num) || !isFinite(num) || num <= 0) {
    return includeLabel ? "0 plays" : "0";
  }

  let formatted: string;
  if (num >= 1_000_000) {
    formatted = `${(num / 1_000_000).toFixed(1).replace(/\.0$/, "")}M`;
  } else if (compact || num >= 10_000) {
    formatted = `${(num / 1_000).toFixed(1).replace(/\.0$/, "")}K`;
  } else {
    formatted = num.toLocaleString();
  }

  if (!includeLabel) return formatted;
  return num === 1 ? "1 play" : `${formatted} plays`;
}

/**
 * Followers ki ginti ko saaf text me badlo.
 * Example:
 *   formatFollowerCount(0) => "0 followers"
 *   formatFollowerCount(1) => "1 follower"
 *   formatFollowerCount(1420) => "1,420 followers"
 *   formatFollowerCount(15200) => "15.2K followers"
 *   formatFollowerCount(1200000) => "1.2M followers"
 */
export function formatFollowerCount(
  val?: number | string | null,
  compact: boolean = false,
  includeLabel: boolean = true
): string {
  if (val === undefined || val === null || val === "") {
    return includeLabel ? "0 followers" : "0";
  }
  const num = typeof val === "string" ? parseInt(val, 10) : Math.floor(Number(val));
  if (isNaN(num) || !isFinite(num) || num <= 0) {
    return includeLabel ? "0 followers" : "0";
  }

  let formatted: string;
  if (num >= 1_000_000) {
    formatted = `${(num / 1_000_000).toFixed(1).replace(/\.0$/, "")}M`;
  } else if (compact || num >= 10_000) {
    formatted = `${(num / 1_000).toFixed(1).replace(/\.0$/, "")}K`;
  } else {
    formatted = num.toLocaleString();
  }

  if (!includeLabel) return formatted;
  return num === 1 ? "1 follower" : `${formatted} followers`;
}

