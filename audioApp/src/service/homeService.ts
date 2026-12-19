/** Home screen ka data: recommendations, featured, trending, artists, playlists, discover. */
import { api } from "./baseApi";
import { Song, Artist, Playlist, PaginatedResponse } from "@/types";

/** Home service ke functions. */
export interface HomeService {
  getFeaturedSongs(): Promise<Song[]>;
  getTrendingSongs(limit?: number, window?: string, genre?: string, language?: string): Promise<Song[]>;
  getTopArtists(page?: number, size?: number): Promise<PaginatedResponse<Artist>>;
  getFeaturedPlaylists(page?: number, size?: number): Promise<PaginatedResponse<Playlist>>;
  getDiscoverFeed(page?: number, size?: number): Promise<PaginatedResponse<Song>>;
  getSongById(id: string): Promise<Song>;
  getPersonalizedRecommendations(count?: number): Promise<Song[]>;
}

export const homeService: HomeService = {
  /** User ke liye recommendations (Recombee). Fail = [] - home phir bhi dikhe. */
  async getPersonalizedRecommendations(count = 10): Promise<Song[]> {
    try {
      const response = await api.get<Song[]>("/recommendations/user", {
        params: { count },
      });
      return Array.isArray(response.data) ? response.data : [];
    } catch (e) {
      console.warn("[homeService] getPersonalizedRecommendations fallback note:", e);
      return [];
    }
  },
  /** Admin ke chune "featured" gaane. */
  async getFeaturedSongs(): Promise<Song[]> {
    const response = await api.get<Song[]>("/songs/featured");
    return Array.isArray(response.data) ? response.data : [];
  },

  /** Trending gaane (window jaise "7d", genre / language filter optional). Fail = []. */
  async getTrendingSongs(limit = 12, window = "7d", genre?: string, language?: string): Promise<Song[]> {
    try {
      const queryParams: Record<string, any> = { limit, window };
      if (genre && genre !== "All") queryParams.genre = genre;
      if (language) queryParams.language = language;
      const response = await api.get<Song[]>("/songs/trending", { params: queryParams });
      return Array.isArray(response.data) ? response.data : [];
    } catch (e) {
      console.warn("[homeService] getTrendingSongs error:", e);
      return [];
    }
  },

  /** Home ke liye user ke followed + popular artists (limited). */
  async getTopArtists(_page = 0, size = 8): Promise<PaginatedResponse<Artist>> {
    const response = await api.get<PaginatedResponse<Artist>>(
      `/artists/home?limit=${size}`,
    );
    return response.data;
  },

  /** Home ke liye user ke personalized playlists (limited). */
  async getFeaturedPlaylists(
    _page = 0,
    size = 8,
  ): Promise<PaginatedResponse<Playlist>> {
    const response = await api.get<PaginatedResponse<Playlist>>(
      `/playlists/home?limit=${size}`,
    );
    return response.data;
  },

  /** Naye gaane (discover), pages me. */
  async getDiscoverFeed(
    page = 0,
    size = 15,
  ): Promise<PaginatedResponse<Song>> {
    const response = await api.get<PaginatedResponse<Song>>(
      `/songs?page=${page}&size=${size}`,
    );
    return response.data;
  },

  /** Ek gaana id se. */
  async getSongById(id: string): Promise<Song> {
    const response = await api.get<Song>(`/songs/${id}`);
    return response.data;
  },
};
