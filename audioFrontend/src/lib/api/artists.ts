/** Artists ki API: detail, gaane (Algolia pehle), follow. */
import { formatPaginated, request } from "./client";
import { getAlgoliaClient, mapSongHit } from "./search";
import type { Artist, ArtistFollowStatus, Song } from "./types";

export const artistsApi = {
  list: async (page = 1, size = 15) => {
    const res = await request(`/api/artists?page=${page - 1}&size=${size}`);
    return formatPaginated<Artist>(res);
  },
  /** Home shelf ke liye user ke followed + popular artists (limited). */
  home: async (limit = 8) => {
    const res = await request(`/api/artists/home?limit=${limit}`);
    return formatPaginated<Artist>(res);
  },
  /** Home hero ka artist (admin ka chuna hua, warna top followed). 204 = koi artist nahi -> null. */
  featured: async () => {
    const data = await request<Artist | "">("/api/artists/featured");
    return data && typeof data === "object" && data.id ? data : null;
  },
  getById: async (id: string) => {
    const data = await request<Artist>(`/api/artists/${id}`);
    return { data };
  },
  getSongsFromAlgolia: async (artistName: string, page = 1, size = 15) => {
    if (!artistName?.trim()) return null;
    const algolia = await getAlgoliaClient();
    if (!algolia) return null;

    try {
      let response: any;
      try {
        response = await algolia.client.searchSingleIndex({
          indexName: algolia.indexName,
          searchParams: {
            query: artistName.trim(),
            filters: "type:song",
            restrictSearchableAttributes: ["artistName"],
            hitsPerPage: size,
            page: Math.max(0, page - 1),
            typoTolerance: true,
          },
        });
      } catch (attrErr) {
        response = await algolia.client.searchSingleIndex({
          indexName: algolia.indexName,
          searchParams: {
            query: artistName.trim(),
            filters: "type:song",
            hitsPerPage: size,
            page: Math.max(0, page - 1),
            typoTolerance: true,
          },
        });
      }

      const hits: any[] = response.hits || [];

      const songs: Song[] = hits.map(mapSongHit);

      return {
        data: {
          data: songs,
          pagination: {
            page,
            limit: size,
            total: response.nbHits || songs.length,
            hasNext: page * size < (response.nbHits || songs.length),
          },
        },
      };
    } catch (err) {
      console.warn(
        "[ArtistsApi] Direct Algolia artist songs query failed:",
        err,
      );
      return null;
    }
  },
  getSongsFromDbFallback: async (idOrName: string, page = 1, size = 15) => {
    try {
      const res = await request(
        `/api/artists/${encodeURIComponent(idOrName)}/songs?page=${page - 1}&size=${size}`,
      );
      return formatPaginated<Song>(res);
    } catch (err) {
      console.warn(
        `[ArtistsApi] Database fallback failed for ${idOrName}:`,
        err,
      );
      return {
        data: {
          data: [],
          pagination: { page, limit: size, total: 0, hasNext: false },
        },
      };
    }
  },
  getSongs: async (
    idOrName: string,
    page = 1,
    size = 15,
    artistName?: string,
  ) => {
    // 1. Pehle: artist ke gaane seedha Algolia se, pages me (tez, DB query nahi)
    const targetQuery = artistName || idOrName;
    if (targetQuery) {
      try {
        const algoliaResult = await artistsApi.getSongsFromAlgolia(
          targetQuery,
          page,
          size,
        );
        if (
          algoliaResult &&
          algoliaResult.data?.data &&
          algoliaResult.data.data.length > 0
        ) {
          return algoliaResult;
        }
      } catch (err) {
        console.warn(
          "[ArtistsApi] Algolia query error, falling back to database backup API:",
          err,
        );
      }
    }

    // 2. Fallback: backend database API se
    return artistsApi.getSongsFromDbFallback(idOrName, page, size);
  },
  follow: async (idOrName: string) => {
    const data = await request<ArtistFollowStatus>(
      `/api/artists/${encodeURIComponent(idOrName)}/follow`,
      {
        method: "POST",
      },
    );
    return { data };
  },
  unfollow: async (idOrName: string) => {
    const data = await request<ArtistFollowStatus>(
      `/api/artists/${encodeURIComponent(idOrName)}/unfollow`,
      {
        method: "POST",
      },
    );
    return { data };
  },
  getFollowStatus: async (idOrName: string) => {
    const data = await request<ArtistFollowStatus>(
      `/api/artists/${encodeURIComponent(idOrName)}/follow-status`,
    );
    return { data };
  },
  /** Current user jin artists ko follow karta hai (Library page). */
  getFollowing: async () => {
    const res = await request<Artist[]>("/api/artists/following");
    return { data: res || [] };
  },
  getOnboardingList: async () => {
    const res = await request<Artist[]>("/api/artists/onboarding-list");
    return { data: res || [] };
  },
  search: async (query: string) => {
    const res = await request<Artist[]>(
      `/api/artists/search?q=${encodeURIComponent(query)}`,
    );
    return { data: res || [] };
  },
  completeOnboarding: async (artistIds: string[]) => {
    const data = await request<{
      success: boolean;
      followedCount: number;
      message: string;
    }>("/api/artists/onboarding", {
      method: "POST",
      body: JSON.stringify({ artistIds }),
    });
    return { data };
  },
};
