/** Edit song form ka Zod schema. */
import { z } from "zod";
import {
  fileOrNull,
  fromSeconds,
  lrclibId,
  minutes,
  requiredText,
  seconds,
  toSeconds,
} from "@/lib/forms/schemas";
import type { SongData } from "./types";

/**
 * `SongDetailView.put` jaisa: khaali title, artist ya language API ignore karta hai,
 * isliye form unhe zaroori rakhta hai; album, genre, country khaali ho sakte; LRCLIB number hai.
 */
export const editSongSchema = z.object({
  title: requiredText("Song title"),
  artistName: requiredText("Artist name"),
  language: requiredText("Language"),
  album: z.string().trim(),
  genre: z.string().trim(),
  country: z.string().trim(),
  lrclibId,
  previewStartMin: minutes,
  previewStartSec: seconds,
  previewEndMin: minutes,
  previewEndSec: seconds,
  imageFile: fileOrNull,
  audioFile: fileOrNull,
  videoFile: fileOrNull,
  fullVideoFile: fileOrNull,
  removeVideo: z.boolean(),
  removeFullVideo: z.boolean(),
});

/** EditSongValues ka shape. */
export type EditSongValues = z.infer<typeof editSongSchema>;

/** Gaane se form ki values. */
export function toFormValues(song: SongData): EditSongValues {
  const start = fromSeconds(song.previewStartTime);
  const end = fromSeconds(song.previewEndTime);
  return {
    title: song.title || "",
    artistName: song.artistName || "",
    language: song.language || "Hindi",
    album: song.album || "",
    genre: song.genre || "",
    country: song.country || "India",
    lrclibId: song.lrclibId ? String(song.lrclibId) : "",
    previewStartMin: start.min,
    previewStartSec: start.sec,
    previewEndMin: end.min,
    previewEndSec: end.sec,
    imageFile: null,
    audioFile: null,
    videoFile: null,
    fullVideoFile: null,
    removeVideo: false,
    removeFullVideo: false,
  };
}

/** Form se preview ka shuru / aakhir (second). */
export function previewTimes(v: EditSongValues) {
  return {
    previewStartTime: toSeconds(v.previewStartMin, v.previewStartSec),
    previewEndTime: toSeconds(v.previewEndMin, v.previewEndSec),
  };
}
