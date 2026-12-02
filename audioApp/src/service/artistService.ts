/** Artist ki API: detail, uske gaane (Algolia search se), follow / unfollow. */
import { api } from "./baseApi";
import { Artist, Song, PaginatedResponse, ArtistFollowStatus } from "@/types";
import { getAlgoliaClient } from "./algoliaClient";
import { normalizeSong } from "@/utils/normalizeSong";

// Database id jaisa UUID (8-4-4-4-12 hex)
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Artist service ke functions. */
export interface ArtistService {
  getArtistById(id: string): Promise<Artist>;
  getArtistSongs(
    id: string,
    page?: number,
    size?: number,
    artistName?: string
  ): Promise<PaginatedResponse<Song>>;
  getFollowStatus(id: string): Promise<ArtistFollowStatus>;
  followArtist(id: string): Promise<ArtistFollowStatus>;
  unfollowArtist(id: string): Promise<ArtistFollowStatus>;
}

export const artistService: ArtistService = {
  /** Ek artist id se (core API). */
  async getArtistById(id: string): Promise<Artist> {
    const response = await api.get<Artist>(`/artists/${encodeURIComponent(id)}`);
    return response.data;
  },

  /** Artist ke gaane Algolia se (naam se search, pages me). Kuch na mile ya error ho to khaali page - DB pe nahi jaate. */
  async getArtistSongs(
    id: string,
    page = 0,
    size = 20,
    artistName?: string
  ): Promise<PaginatedResponse<Song>> {
    // Search ke liye artist ka naam chahiye: diya ho to wahi; warna agar id UUID nahi hai to id hi naam hai
    const idLooksLikeUuid = UUID_PATTERN.test(id);
    const targetQuery = artistName?.trim() || (!idLooksLikeUuid ? id.trim() : "");

    if (targetQuery.length > 0) {
      try {
        const { client, indexName } = getAlgoliaClient();
        const baseParams = {
          query: targetQuery,
          filters: "type:song",
          hitsPerPage: size,
          page: page,
          typoTolerance: true,
        };
        let response: any;
        try {
          // Pehle sirf artistName field me dhoondo (zyada sahi results)
          response = await client.searchSingleIndex({
            indexName,
            searchParams: { ...baseParams, restrictSearchableAttributes: ["artistName"] },
          });
        } catch (attrErr) {
          // Index settings me artistName searchable na ho to error aata hai - tab bina restriction ke dobara
          response = await client.searchSingleIndex({ indexName, searchParams: baseParams });
        }

        const hits: any[] = response.hits || [];
        if (hits.length > 0) {
          const songs: Song[] = hits.map((h: any) => normalizeSong(h, "algolia"));
          const totalHits = response.nbHits || songs.length;
          return {
            content: songs,
            page,
            size,
            paginationMetaData: {
              totalCount: totalHits,
              activeCount: totalHits,
            },
          };
        }
      } catch (err) {
        console.warn("[ArtistService] Algolia songs query error:", err);
      }
    }

    // DB pe koi query nahi - mehenga fallback chalane ke bajaye khaali result
    return {
      content: [],
      page,
      size,
      paginationMetaData: {
        totalCount: 0,
        activeCount: 0,
      },
    };
  },

  /** User is artist ko follow karta hai ya nahi. */
  async getFollowStatus(id: string): Promise<ArtistFollowStatus> {
    const response = await api.get<ArtistFollowStatus>(
      `/artists/${encodeURIComponent(id)}/follow-status`
    );
    return response.data;
  },

  /** Artist follow karo; nayi status lautao. */
  async followArtist(id: string): Promise<ArtistFollowStatus> {
    const response = await api.post<ArtistFollowStatus>(
      `/artists/${encodeURIComponent(id)}/follow`
    );
    return response.data;
  },

  /** Unfollow karo; nayi status lautao. */
  async unfollowArtist(id: string): Promise<ArtistFollowStatus> {
    const response = await api.post<ArtistFollowStatus>(
      `/artists/${encodeURIComponent(id)}/unfollow`
    );
    return response.data;
  },
};
