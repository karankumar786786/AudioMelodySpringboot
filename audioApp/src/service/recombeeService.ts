/** Recommendations ki API (Recombee, core API ke through): mood radio, similar songs, radio. */
import { api } from "./baseApi";
import { Song } from "@/types";
import { normalizeSong } from "@/utils/normalizeSong";

/** Radio ka jawab: gaane + recommId. */
export interface RadioResponse {
  songs: Song[];
  /** Recombee ka recommId - agli baar queue bharte waqt wapas bhejo, taaki "aage kya chale" session ke hisaab se rahe. */
  recommId?: string;
}

/** GET /recommendations/radio/mood ke moods (dekho coreEngine Recommendation/Mood.java). */
export type Mood = "chill" | "workout" | "focus" | "happy" | "sad";

export const recombeeService = {
  /**
   * Mood radio: jin gaano ke audio features mood se milte hain, server ranking karta hai aur
   * user ke haal me sune gaane hata deta hai. Fail = [].
   */
  async getMoodRadio(mood: Mood, count = 20): Promise<Song[]> {
    try {
      const response = await api.get<Song[]>(
        `/recommendations/radio/mood?mood=${encodeURIComponent(mood)}&count=${count}`
      );
      if (Array.isArray(response.data)) {
        return response.data.map((s) => normalizeSong(s, "api"));
      }
    } catch (err) {
      console.warn(`[RecombeeService] Backend /recommendations/radio/mood failed for ${mood}:`, err);
    }
    return [];
  },

  /**
   * Kisi gaane jaise gaane (core API se). songId khaali ya fail = [].
   */
  async getSimilarSongs(songId: string, count = 15): Promise<Song[]> {
    if (!songId) return [];
    try {
      const response = await api.get<Song[]>(
        `/recommendations/similar/${encodeURIComponent(songId)}?count=${count}`
      );
      if (Array.isArray(response.data) && response.data.length > 0) {
        return response.data.map((s) => normalizeSong(s, "api"));
      }
    } catch (err) {
      console.warn(
        `[RecombeeService] Backend /recommendations/similar failed for ${songId}:`,
        err
      );
    }
    return [];
  },

  /**
   * Radio ke gaane, session ke recommId ke saath (taaki agla batch pichhle se jude).
   * recommId ho to "agle items" maango; nahi to /radio/session (jo { songs, recommId } deta hai);
   * wo bhi na chale to purana /radio endpoint.
   */
  async getRadioSongs(
    seedSongId: string,
    excludeIds: string[] = [],
    count = 15,
    recommId?: string
  ): Promise<RadioResponse> {
    if (!seedSongId) return { songs: [] };

    const excParam =
      excludeIds.length > 0
        ? `&excludeIds=${encodeURIComponent(excludeIds.join(","))}`
        : "";

    // recommId diya hai to RecommendNextItems - session ke hisaab se aage ke gaane
    if (recommId) {
      try {
        const response = await api.get<{ songs: Song[]; recommId?: string }>(
          `/recommendations/radio/session?seedSongId=${encodeURIComponent(seedSongId)}${excParam}&count=${count}&recommId=${encodeURIComponent(recommId)}`
        );
        if (response.data?.songs?.length > 0) {
          return {
            songs: response.data.songs.map((s) => normalizeSong(s, "api")),
            recommId: response.data.recommId,
          };
        }
      } catch (err) {
        if (__DEV__) console.warn("[RecombeeService] /radio/session with recommId failed:", err);
      }
    }

    // Pehli call ya fallback: session endpoint se recommId lo
    try {
      const response = await api.get<{ songs: Song[]; recommId?: string }>(
        `/recommendations/radio/session?seedSongId=${encodeURIComponent(seedSongId)}${excParam}&count=${count}`
      );
      if (response.data?.songs?.length > 0) {
        return {
          songs: response.data.songs.map((s) => normalizeSong(s, "api")),
          recommId: response.data.recommId,
        };
      }
    } catch {
      // Neeche wale plain radio endpoint pe chalo
    }

    // Purana fallback: plain /radio endpoint
    try {
      const response = await api.get<Song[]>(
        `/recommendations/radio?seedSongId=${encodeURIComponent(seedSongId)}${excParam}&count=${count}`
      );
      if (Array.isArray(response.data) && response.data.length > 0) {
        return {
          songs: response.data.map((s) => normalizeSong(s, "api")),
        };
      }
    } catch (err) {
      console.warn(
        `[RecombeeService] Backend /recommendations/radio failed for ${seedSongId}:`,
        err
      );
    }
    return { songs: [] };
  },
};
