/** Search: seedha Algolia + backend fallback, similar songs. */
import { algoliasearch, type SearchClient } from "algoliasearch";
import { request } from "./client";
import type {
  Artist,
  Playlist,
  Song,
  UnifiedSearchResult,
  UserPlaylist,
} from "./types";

const ALGOLIA_APP_ID = process.env.NEXT_PUBLIC_ALGOLIA_APP_ID || "";
const ALGOLIA_SEARCH_KEY = process.env.NEXT_PUBLIC_ALGOLIA_SEARCH_KEY || "";
const ALGOLIA_INDEX_NAME = process.env.NEXT_PUBLIC_ALGOLIA_INDEX_NAME || "";

let algoliaClientInstance: SearchClient | null = null;

/**
 * Cache wala Algolia SearchClient aur index naam turant lautao.
 */
export function getAlgoliaClient(): {
  client: SearchClient;
  indexName: string;
} | null {
  if (!ALGOLIA_APP_ID || !ALGOLIA_SEARCH_KEY || !ALGOLIA_INDEX_NAME) {
    return null;
  }

  // Placeholder (set na hui) values se bachao
  if (
    ALGOLIA_APP_ID.includes("your_") ||
    ALGOLIA_APP_ID.includes("default_") ||
    ALGOLIA_SEARCH_KEY.includes("your_") ||
    ALGOLIA_INDEX_NAME.includes("your_")
  ) {
    return null;
  }

  if (!algoliaClientInstance) {
    algoliaClientInstance = algoliasearch(ALGOLIA_APP_ID, ALGOLIA_SEARCH_KEY);
  }

  return { client: algoliaClientInstance, indexName: ALGOLIA_INDEX_NAME };
}

/** Algolia song hit -> Song. */
export function mapSongHit(hit: any): Song {
  return {
    id: hit.objectID || hit.id,
    title: hit.title || "",
    artistName: hit.artistName || hit.artist || "",
    duration: hit.duration || 0,
    songKey: hit.songKey || "",
    imageKey: hit.imageKey || hit.coverImageKey || "",
    videoKey: hit.videoKey || null,
    fullVideoKey: hit.fullVideoKey || null,
    previewStartTime:
      typeof hit.previewStartTime === "number"
        ? hit.previewStartTime
        : undefined,
    previewEndTime:
      typeof hit.previewEndTime === "number" ? hit.previewEndTime : undefined,
    album: hit.album || null,
    genre: hit.genre || null,
    language: hit.language || "",
    lrclibId: hit.lrclibId || "",
    isFeatured: Boolean(hit.isFeatured),
    status: hit.status || "ACTIVE",
    jobId: hit.jobId || null,
    createdAt: hit.createdAt || "",
    totalStreams:
      typeof hit.totalStreams === "number"
        ? hit.totalStreams
        : typeof hit.listenCount === "number"
          ? hit.listenCount
          : 0,
  };
}

/** Algolia artist hit -> Artist. */
function mapArtistHit(hit: any): Artist {
  return {
    id: hit.objectID || hit.id,
    name: hit.name || "",
    coverImageKey: hit.coverImageKey || "",
    followersCount:
      typeof hit.followersCount === "number" ? hit.followersCount : undefined,
  };
}

/** Algolia playlist hit -> admin ya user playlist. */
function mapPlaylistHit(hit: any): {
  isUserPlaylist: boolean;
  playlist?: Playlist;
  userPlaylist?: UserPlaylist;
} {
  const id = hit.objectID || hit.id;
  const isUserPlaylist =
    hit.isUserPlaylist || Boolean(hit.ownerId) || hit.type === "userPlaylist";

  if (isUserPlaylist) {
    return {
      isUserPlaylist: true,
      userPlaylist: {
        id,
        name: hit.name || "",
        totalSongs: hit.totalSongs || 0,
        coverImageKey: hit.coverImageKey || "",
        privacy: hit.privacy || "PUBLIC",
        ownerName: hit.ownerName,
      },
    };
  }

  return {
    isUserPlaylist: false,
    playlist: {
      id,
      name: hit.name || "",
      totalSongs: hit.totalSongs || 0,
      coverImageKey: hit.coverImageKey || "",
    },
  };
}

/** Seedha Algolia search (har category alag query; fail ho to ek badi query). */
export async function searchDirectAlgolia(
  query: string,
): Promise<UnifiedSearchResult | null> {
  const trimmed = query.trim();
  if (!trimmed) return null;

  const algolia = getAlgoliaClient();
  if (!algolia) return null;

  const { client, indexName } = algolia;

  // 1. Pehle: har category ki alag query (typo tolerance)
  try {
    const response = await client.search({
      requests: [
        {
          indexName,
          query: trimmed,
          filters: "type:artist",
          hitsPerPage: 8,
          typoTolerance: true,
        },
        {
          indexName,
          query: trimmed,
          filters: "type:song",
          hitsPerPage: 15,
          typoTolerance: true,
        },
        {
          indexName,
          query: trimmed,
          filters: "type:playlist OR type:userPlaylist",
          hitsPerPage: 6,
          typoTolerance: true,
        },
      ],
    });

    const results = response.results || [];
    const artistHits: any[] = (results[0] as any)?.hits || [];
    const songHits: any[] = (results[1] as any)?.hits || [];
    const playlistHits: any[] = (results[2] as any)?.hits || [];

    const songs: Song[] = songHits.map(mapSongHit);
    const artists: Artist[] = artistHits.map(mapArtistHit);
    const playlists: Playlist[] = [];
    const userPlaylists: UserPlaylist[] = [];

    for (const hit of playlistHits) {
      const mapped = mapPlaylistHit(hit);
      if (mapped.isUserPlaylist && mapped.userPlaylist) {
        userPlaylists.push(mapped.userPlaylist);
      } else if (mapped.playlist) {
        playlists.push(mapped.playlist);
      }
    }

    return { songs, artists, playlists, userPlaylists };
  } catch {
    // Ek-query fallback pe chalo
  }

  // 2. Fallback: ek query, 100 hits
  try {
    const singleRes = await client.searchSingleIndex({
      indexName,
      searchParams: {
        query: trimmed,
        hitsPerPage: 100,
        typoTolerance: true,
      },
    });

    const hits: any[] = singleRes.hits || [];
    const songs: Song[] = [];
    const artists: Artist[] = [];
    const playlists: Playlist[] = [];
    const userPlaylists: UserPlaylist[] = [];

    for (const hit of hits) {
      const type = hit.type;

      if (type === "song") {
        if (songs.length < 20) {
          songs.push(mapSongHit(hit));
        }
      } else if (type === "artist") {
        if (artists.length < 8) {
          artists.push(mapArtistHit(hit));
        }
      } else if (type === "playlist" || type === "userPlaylist") {
        const mapped = mapPlaylistHit(hit);
        if (mapped.isUserPlaylist && mapped.userPlaylist) {
          if (userPlaylists.length < 6) {
            userPlaylists.push(mapped.userPlaylist);
          }
        } else if (mapped.playlist) {
          if (playlists.length < 6) {
            playlists.push(mapped.playlist);
          }
        }
      }
    }

    return { songs, artists, playlists, userPlaylists };
  } catch {
    return null;
  }
}

/**
 * Algolia se genre, artist aur album ke hisaab se milte-julte gaane.
 * Diya hua gaana khud list me nahi aata.
 * Kai star: pehle genre + artist, phir dheere dheere dheela.
 */
export async function getAlgoliaSimilarSongs(
  song: {
    id?: string;
    title?: string;
    artistName?: string;
    genre?: string | null;
    album?: string | null;
    language?: string | null;
  },
  limit = 10,
): Promise<Song[]> {
  if (!song?.id) return [];

  const artistTokens = (song.artistName || "")
    .split(/[,/&]|\bft\.?|\bfeat\.?/i)
    .map((a) => a.trim())
    .filter(Boolean);
  const primaryArtist = artistTokens[0] || "";
  const queries: string[] = [];

  const genreTokens = (song.genre || "")
    .split(",")
    .map((g) => g.trim())
    .filter(Boolean);
  const primaryGenre = genreTokens[0] || "";

  if (primaryGenre && primaryArtist) {
    queries.push(`${primaryGenre} ${primaryArtist}`);
  }
  if (primaryGenre) {
    queries.push(primaryGenre);
  }
  for (let i = 1; i < genreTokens.length; i++) {
    queries.push(genreTokens[i]);
  }
  if (song.genre && genreTokens.length > 1) {
    queries.push(song.genre);
  }
  if (primaryArtist) {
    queries.push(primaryArtist);
  }
  for (let i = 1; i < artistTokens.length; i++) {
    queries.push(artistTokens[i]);
  }
  if (song.album) {
    queries.push(song.album);
  }

  const targetLang = song.language?.trim().toLowerCase() || "";
  const isSameLang = (s: Song) =>
    !targetLang || (s.language?.trim().toLowerCase() || "") === targetLang;

  const seen = new Set<string>([song.id]);
  const sameLangResults: Song[] = [];
  const otherLangResults: Song[] = [];
  const pushResult = (s: Song) => {
    if (!s?.id || seen.has(s.id)) return;
    seen.add(s.id);
    if (isSameLang(s)) {
      sameLangResults.push(s);
    } else {
      otherLangResults.push(s);
    }
  };

  const algolia = getAlgoliaClient();
  let algoliaIsAvailable = Boolean(algolia);

  if (algoliaIsAvailable && algolia) {
    const { client, indexName } = algolia;
    const baseFilter = `type:song AND NOT objectID:${song.id}`;
    const safeLang = song.language?.trim().replace(/"/g, '\\"') || "";
    const filterPasses = targetLang
      ? [`${baseFilter} AND language:"${safeLang}"`, baseFilter]
      : [baseFilter];

    for (const activeFilter of filterPasses) {
      if (sameLangResults.length >= limit) break;
      if (activeFilter === baseFilter && sameLangResults.length + otherLangResults.length >= limit) {
        break;
      }

      for (const q of queries) {
        if (sameLangResults.length >= limit) break;
        if (activeFilter === baseFilter && sameLangResults.length + otherLangResults.length >= limit) {
          break;
        }
        try {
          const res = await client.searchSingleIndex({
            indexName,
            searchParams: {
              query: q,
              filters: activeFilter,
              removeWordsIfNoResults: "allOptional",
              hitsPerPage: limit,
            },
          });
          for (const h of (res.hits || []) as any[]) {
            pushResult(mapSongHit(h));
          }
        } catch (err: any) {
          const isNetworkOrHostError =
            err?.name === "RetryError" ||
            err?.message?.includes("Unreachable hosts") ||
            err?.message?.includes("Failed to fetch") ||
            err?.message?.includes("NetworkError");

          if (isNetworkOrHostError) {
            // Na pahunchne wale host ko baar baar try mat karo
            algoliaIsAvailable = false;
            break;
          }
        }
      }
      if (!algoliaIsAvailable) break;
    }

    // 4 se kam mile aur Algolia chal raha ho to bada catalog fallback (same-language pehle)
    if (algoliaIsAvailable && sameLangResults.length + otherLangResults.length < 4) {
      for (const activeFilter of filterPasses) {
        if (sameLangResults.length >= limit) break;
        try {
          const res = await client.searchSingleIndex({
            indexName,
            searchParams: {
              query: "",
              filters: activeFilter,
              hitsPerPage: limit,
            },
          });
          for (const h of (res.hits || []) as any[]) {
            pushResult(mapSongHit(h));
          }
        } catch {}
      }
    }
  }

  // Algolia se kam mile to backend endpoints se
  if (sameLangResults.length < limit) {
    try {
      // 1. Gaane ka album ho to album ke gaane
      if (song.album) {
        const albumTracks = await request<Song[]>(
          `/api/songs/album/${encodeURIComponent(song.album)}`,
        ).catch(() => []);
        if (Array.isArray(albumTracks)) {
          for (const s of albumTracks) {
            pushResult(s);
          }
        }
      }

      // 2. Backend search, pehle genre / artist se
      if (sameLangResults.length < limit && (primaryGenre || primaryArtist)) {
        const searchQ = primaryGenre || primaryArtist;
        const searchRes = await request<UnifiedSearchResult>(
          `/api/search?q=${encodeURIComponent(searchQ)}`,
        ).catch(() => null);
        if (searchRes?.songs) {
          for (const s of searchRes.songs) {
            pushResult(s);
          }
        }
      }

      // 3. Featured gaane - section khaali na rahe
      if (sameLangResults.length + otherLangResults.length < 4) {
        const featured = await request<Song[]>("/api/songs/featured").catch(
          () => [],
        );
        if (Array.isArray(featured)) {
          for (const s of featured) {
            pushResult(s);
          }
        }
      }
    } catch {
      // Best-effort fallback
    }
  }

  return [...sameLangResults, ...otherLangResults].slice(0, limit);
}

export const searchApi = {
  getClient: getAlgoliaClient,
  getSimilarSongs: getAlgoliaSimilarSongs,
  unified: async (query: string): Promise<{ data: UnifiedSearchResult }> => {
    const trimmed = query?.trim();
    if (!trimmed) {
      return {
        data: { songs: [], artists: [], playlists: [], userPlaylists: [] },
      };
    }

    // 1. PEHLE: seedha Algolia search
    // Browser se tez search (typo tolerance); type karte waqt database pe bojh nahi.
    try {
      const direct = await searchDirectAlgolia(trimmed);
      if (direct !== null) {
        return { data: direct };
      }
    } catch (err: any) {
      console.debug(
        "[Search] Direct Algolia search unreachable, falling back to backend:",
        err?.message || err,
      );
    }

    // 2. BACKEND FALLBACK: sirf jab Algolia na mile ya keys na hon
    try {
      const data = await request<UnifiedSearchResult>(
        `/api/search?q=${encodeURIComponent(trimmed)}`,
      );
      if (data) {
        return {
          data: {
            songs: data.songs || [],
            artists: data.artists || [],
            playlists: data.playlists || [],
            userPlaylists: data.userPlaylists || [],
          },
        };
      }
    } catch (err) {
      console.warn("[Search] Backend search fallback failed:", err);
    }

    return {
      data: { songs: [], artists: [], playlists: [], userPlaylists: [] },
    };
  },
};
