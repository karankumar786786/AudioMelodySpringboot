/** Song ke lyrics core API (/lyrics/<songId>) se laane wali service. */
import { api } from "./baseApi";

/** Lyrics API ka jawab: plain text aur / ya synced (time ke saath) lyrics. */
export interface LyricsResponse {
  songId: string;
  lrclibId?: string;
  trackName?: string;
  artistName?: string;
  duration?: number;
  instrumental?: boolean;
  plainLyrics?: string;
  syncedLyrics?: string;
}

export const lyricsService = {
  /** Song ke lyrics lao. songId khaali ho ya request fail ho to null (screen "lyrics nahi" dikhati hai). */
  async getLyrics(songId: string): Promise<LyricsResponse | null> {
    if (!songId) return null;
    try {
      const response = await api.get<LyricsResponse>(`/lyrics/${encodeURIComponent(songId)}`);
      return response.data;
    } catch (e) {
      console.warn(`[lyricsService] Failed to fetch lyrics for ${songId}:`, e);
      return null;
    }
  },
};

