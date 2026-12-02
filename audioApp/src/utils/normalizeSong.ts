/** Alag alag sources ka song data ek jaisa banana. */
import { Song } from "@/types";
import { extractLyricsMatch } from "./lyricsMatch";

/**
 * normalizeSong ko batao data kahan se aaya.
 * - 'api':      Backend REST API - seedha Song, fields pehle se camelCase.
 * - 'algolia':  Algolia search hit - `objectID`, kabhi `coverImageKey` ya `artist`.
 * - 'recombee': Recombee recommendation - values `hit.values` ke andar.
 */
export type SongSource = "api" | "algolia" | "recombee";

/**
 * Song ko ek jaisa banane ka EK hi function.
 *
 * Teeno sources (Backend API, Algolia hits, Recombee items) ke field naamon
 * ka farak sambhalta hai aur hamesha ek jaisa
 * `Song` object lautata hai.
 *
 * Use:
 *   normalizeSong(backendSong, 'api')
 *   normalizeSong(algoliaHit, 'algolia')
 *   normalizeSong(recombeeRecomm, 'recombee')
 */
export function normalizeSong(raw: any, source: SongSource = "api"): Song {
  if (!raw) {
    return {
      id: "",
      title: "",
      artistName: "",
    };
  }

  // Recombee item ki properties `hit.values` ke andar rakhta hai
  const data = source === "recombee" ? (raw.values || raw) : raw;

  // --- ID nikalna ---
  // Algolia `objectID`, Recombee `hit.id`, API `id` use karta hai
  const id =
    source === "algolia"
      ? String(raw.objectID || raw.id || "")
      : source === "recombee"
        ? String(raw.id || data.id || "")
        : String(data.id || "");

  // --- Keys (alag sources se camelCase aur snake_case dono) ---
  const songKey = data.songKey || data.audioKey || data.song_key || "";
  const audioKey = data.audioKey || data.songKey || data.audio_key || "";
  const imageKey = data.imageKey || data.coverImageKey || data.image_key || "";
  const videoKey = data.videoKey || data.canvasKey || data.video_key || null;
  const canvasKey = data.canvasKey || data.videoKey || data.canvas_key || null;
  const fullVideoKey = data.fullVideoKey || data.full_video_key || null;

  // --- Clip / canvas ka time ---
  const clipStartSec =
    typeof data.clipStartSec === "number"
      ? data.clipStartSec
      : typeof data.canvasStartTime === "number"
        ? data.canvasStartTime
        : undefined;
  const clipEndSec =
    typeof data.clipEndSec === "number"
      ? data.clipEndSec
      : typeof data.canvasEndTime === "number"
        ? data.canvasEndTime
        : undefined;

  return {
    id,
    title: data.title || "",
    artistName: data.artistName || data.artist || "",
    duration: typeof data.duration === "number" ? data.duration : 0,
    songKey,
    audioKey,
    imageKey,
    videoKey,
    canvasKey,
    fullVideoKey,
    previewStartTime:
      typeof data.previewStartTime === "number"
        ? data.previewStartTime
        : undefined,
    previewEndTime:
      typeof data.previewEndTime === "number"
        ? data.previewEndTime
        : undefined,
    clipStartSec,
    clipEndSec,
    canvasStartTime: clipStartSec,
    canvasEndTime: clipEndSec,
    album: data.album || undefined,
    genre: data.genre || undefined,
    language: data.language || "",
    lrclibId: data.lrclibId || data.lrclib_id || "",
    isFeatured: Boolean(data.isFeatured),
    status: data.status || "ACTIVE",
    jobId: data.jobId || undefined,
    createdAt: data.createdAt || undefined,
    totalStreams:
      typeof data.totalStreams === "number"
        ? data.totalStreams
        : typeof data.listenCount === "number"
          ? data.listenCount
          : 0,
    tempo:
      data.tempo != null && !isNaN(Number(data.tempo))
        ? Number(data.tempo)
        : undefined,
    danceability:
      data.danceability != null && !isNaN(Number(data.danceability))
        ? Number(data.danceability)
        : undefined,
    energy:
      data.energy != null && !isNaN(Number(data.energy))
        ? Number(data.energy)
        : undefined,
    valence:
      data.valence != null && !isNaN(Number(data.valence))
        ? Number(data.valence)
        : undefined,
    acousticness:
      data.acousticness != null && !isNaN(Number(data.acousticness))
        ? Number(data.acousticness)
        : undefined,
    instrumentalness:
      data.instrumentalness != null && !isNaN(Number(data.instrumentalness))
        ? Number(data.instrumentalness)
        : undefined,
    lyricsMatch: source === "algolia" ? extractLyricsMatch(raw) : undefined,
  };
}
