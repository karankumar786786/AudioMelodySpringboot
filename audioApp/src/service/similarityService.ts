/** Milte-julte gaane dhoondna (similar songs / "aage kya chale") - kai sources jod ke apna score. */
import { Song } from "@/types";
import { PlayerSong } from "@/types/player";
import { getAlgoliaClient } from "./algoliaClient";
import { normalizeSong } from "@/utils/normalizeSong";
import { api } from "./baseApi";

/** findSimilarSongs ke options: kitne gaane, kaunse hatane, disliked, aas-paas ke gaane. */
interface FindSimilarOptions {
  count?: number;
  excludeIds?: string[];
  contextPool?: Song[];
  dislikedSongIds?: string[];
  targetUserId?: string;
}

export const similarityService = {
  /**
   * Candidate gaana seed (jis gaane pe click hua) se kitna milta hai - points jod ke ek score.
   * (Neeche ke points code se liye hain.)
   * 1. Genre: saare same +40, kuch same 25 + 15 * Jaccard, sub-genre milta (jaise "dance-pop" me "pop") +20
   * 2. Artist: saare same +12, koi ek same +10, naam ka hissa milta +5
   * 3. Album / movie soundtrack same +8
   * 4. Tempo (BPM) ka farak: <=5 +20, <=12 +14, <=25 +8, <=40 +3
   * 5. Energy ka farak: <=0.12 +10, <=0.25 +5
   * 6. Danceability ka farak: <=0.12 +8, <=0.25 +4
   * 7. Valence (mood) ka farak: <=0.15 +7, <=0.30 +3
   * 8. Acousticness ka farak: <=0.15 +5
   * 9. Language same +15
   * Jaccard = dono sets me common items / kul alag items (0 se 1).
   */
  scoreSimilarity(candidate: Song, seed: Song | PlayerSong): number {
    if (!candidate || !seed || candidate.id === seed.id) return -1;

    let score = 0;

    /** "Pop, Dance" jaisi string -> chhote akshar wale genres ka set. */
    const parseGenres = (genreStr?: string): Set<string> => {
      if (!genreStr) return new Set();
      return new Set(
        genreStr
          .split(",")
          .map((g) => g.trim().toLowerCase())
          .filter(Boolean)
      );
    };

    const seedGenres = parseGenres(seed.genre);
    const candGenres = parseGenres(candidate.genre);

    const seedArtist = (seed.artistName || "").toLowerCase();
    const candArtist = (candidate.artistName || "").toLowerCase();

    const seedAlbum = (seed.album || "").trim().toLowerCase();
    const candAlbum = (candidate.album || "").trim().toLowerCase();

    // 1. Genre (40 points tak)
    // Kai genres (comma se alag) sambhalta hai: poora set same,
    // kuch genres same (Jaccard), ya sub-genre naam ke andar.
    if (seedGenres.size > 0 && candGenres.size > 0) {
      let intersectionCount = 0;
      seedGenres.forEach((g) => {
        if (candGenres.has(g)) intersectionCount++;
      });

      if (seedGenres.size === candGenres.size && intersectionCount === seedGenres.size) {
        score += 40;
      } else if (intersectionCount > 0) {
        const jaccard =
          intersectionCount /
          (seedGenres.size + candGenres.size - intersectionCount);
        score += 25 + Math.round(15 * jaccard);
      } else {
        // Sub-genre / naam ka hissa (jaise "dance-pop" me "pop")
        let subgenreMatch = false;
        for (const sg of seedGenres) {
          for (const cg of candGenres) {
            if (sg.includes(cg) || cg.includes(sg)) {
              subgenreMatch = true;
              break;
            }
          }
          if (subgenreMatch) break;
        }
        if (subgenreMatch) {
          score += 20;
        }
      }
    }

    // 2. Artist (12 points tak - kam rakha taaki sirf ek artist ke gaane na bharein; kai artists sambhalta hai)
    /** "A, B & C ft. D" -> artists ka set. */
    const parseArtists = (artistStr?: string): Set<string> => {
      if (!artistStr) return new Set();
      return new Set(
        artistStr
          .split(/[,/&]|\bft\.?|\bfeat\.?/i)
          .map((a) => a.trim().toLowerCase())
          .filter((a) => a.length > 1)
      );
    };

    const seedArtists = parseArtists(seed.artistName);
    const candArtists = parseArtists(candidate.artistName);

    if (seedArtists.size > 0 && candArtists.size > 0) {
      let sharedArtistCount = 0;
      seedArtists.forEach((a) => {
        if (candArtists.has(a)) sharedArtistCount++;
      });

      if (seedArtists.size === candArtists.size && sharedArtistCount === seedArtists.size) {
        score += 12; // saare artists same (jaise duo / band)
      } else if (sharedArtistCount > 0) {
        score += 10; // koi ek artist same
      } else {
        // Naam ka hissa milta hai (jaise "dj snake" aur "snake")
        let submatch = false;
        for (const sa of seedArtists) {
          for (const ca of candArtists) {
            if (sa.includes(ca) || ca.includes(sa)) {
              submatch = true;
              break;
            }
          }
          if (submatch) break;
        }
        if (submatch) {
          score += 5;
        }
      }
    }

    // 3. Album / movie soundtrack (8 points)
    if (seedAlbum && candAlbum && seedAlbum === candAlbum) {
      score += 8;
    }

    // 4. Tempo / BPM (20 points tak)
    const seedBpm = typeof seed.tempo === "number" ? seed.tempo : 0;
    const candBpm = typeof candidate.tempo === "number" ? candidate.tempo : 0;
    if (seedBpm > 0 && candBpm > 0) {
      const bpmDiff = Math.abs(seedBpm - candBpm);
      if (bpmDiff <= 5) score += 20;
      else if (bpmDiff <= 12) score += 14;
      else if (bpmDiff <= 25) score += 8;
      else if (bpmDiff <= 40) score += 3;
    }

    // 5. Energy (10 points tak)
    const seedEnergy = typeof seed.energy === "number" ? seed.energy : 0;
    const candEnergy = typeof candidate.energy === "number" ? candidate.energy : 0;
    if (seedEnergy > 0 && candEnergy > 0) {
      const energyDiff = Math.abs(seedEnergy - candEnergy);
      if (energyDiff <= 0.12) score += 10;
      else if (energyDiff <= 0.25) score += 5;
    }

    // 6. Danceability (8 points tak)
    const seedDance = typeof seed.danceability === "number" ? seed.danceability : 0;
    const candDance = typeof candidate.danceability === "number" ? candidate.danceability : 0;
    if (seedDance > 0 && candDance > 0) {
      const danceDiff = Math.abs(seedDance - candDance);
      if (danceDiff <= 0.12) score += 8;
      else if (danceDiff <= 0.25) score += 4;
    }

    // 7. Valence / mood (7 points tak)
    const seedValence = typeof seed.valence === "number" ? seed.valence : 0;
    const candValence = typeof candidate.valence === "number" ? candidate.valence : 0;
    if (seedValence > 0 && candValence > 0) {
      const valenceDiff = Math.abs(seedValence - candValence);
      if (valenceDiff <= 0.15) score += 7;
      else if (valenceDiff <= 0.3) score += 3;
    }

    // 8. Acousticness (5 points)
    const seedAcoustic = typeof seed.acousticness === "number" ? seed.acousticness : 0;
    const candAcoustic = typeof candidate.acousticness === "number" ? candidate.acousticness : 0;
    if (seedAcoustic > 0 && candAcoustic > 0) {
      const acousticDiff = Math.abs(seedAcoustic - candAcoustic);
      if (acousticDiff <= 0.15) score += 5;
    }

    // 9. Language (15 points)
    if (
      seed.language &&
      candidate.language &&
      seed.language.trim().toLowerCase() === candidate.language.trim().toLowerCase()
    ) {
      score += 15;
    }

    return score;
  },

  /**
   * Algolia se milte-julte gaane: genre, artist, album aur tempo range ki kai queries ek saath.
   * removeWordsIfNoResults = kuch na mile to Algolia query ke shabd kam karke dobara dhoondta hai.
   * Kam mile (< 10) to catalog se bhar do. Error = [].
   */
  async fetchAlgoliaCandidates(
    seed: Song | PlayerSong,
    limit = 30
  ): Promise<Song[]> {
    if (!seed?.id) return [];

    try {
      const { client, indexName } = getAlgoliaClient();
      const seen = new Set<string>([seed.id]);
      const results: Song[] = [];

      const artists = (seed.artistName || "")
        .split(/[,/&]|\bft\.?|\bfeat\.?/i)
        .map((a) => a.trim())
        .filter((a) => a.length > 1);
      const primaryArtist = artists[0] || "";

      // 1. Genre aur vibe pe zor dene wali queries
      const queries: string[] = [];

      const genreTokens = (seed.genre || "")
        .split(",")
        .map((g) => g.trim())
        .filter(Boolean);
      const primaryGenre = genreTokens[0] || "";

      // Query A: sirf pehla genre (us genre ke saare artists ke gaane milte hain)
      if (primaryGenre) {
        queries.push(primaryGenre);
      }
      // Query B: pehla genre + pehla artist
      if (primaryGenre && primaryArtist) {
        queries.push(`${primaryGenre} ${primaryArtist}`);
      }
      // Query C: baaki genres alag-alag
      for (let i = 1; i < genreTokens.length; i++) {
        queries.push(genreTokens[i]);
      }
      if (seed.genre && genreTokens.length > 1) {
        queries.push(seed.genre);
      }
      // Query D: sirf pehla artist (ek query, limit ke saath)
      if (primaryArtist) {
        queries.push(primaryArtist);
      }
      // Query E: saath wale (collaborator) artists alag-alag
      for (let i = 1; i < artists.length; i++) {
        queries.push(artists[i]);
      }
      // Query F: album
      if (seed.album) {
        queries.push(seed.album);
      }

      for (const q of queries) {
        if (results.length >= limit) break;
        try {
          const res = await client.searchSingleIndex({
            indexName,
            searchParams: {
              query: q,
              filters: `type:song AND NOT objectID:${seed.id}`,
              removeWordsIfNoResults: "allOptional",
              hitsPerPage: Math.min(15, limit),
            },
          });

          for (const h of (res.hits || []) as any[]) {
            const id = String(h.objectID || h.id || "");
            if (id && !seen.has(id)) {
              seen.add(id);
              results.push(normalizeSong(h, "algolia"));
              if (results.length >= limit) break;
            }
          }
        } catch (err) {
          console.warn("[SimilarityService] Algolia query failed for:", q, err);
        }
      }

      // Query G: tempo pata ho to BPM range wali query
      const bpm = typeof seed.tempo === "number" ? seed.tempo : 0;
      if (bpm > 40 && results.length < limit) {
        try {
          const minBpm = Math.max(40, Math.round(bpm - 15));
          const maxBpm = Math.round(bpm + 15);
          const res = await client.searchSingleIndex({
            indexName,
            searchParams: {
              filters: `type:song AND NOT objectID:${seed.id} AND tempo >= ${minBpm} AND tempo <= ${maxBpm}`,
              hitsPerPage: 15,
            },
          });
          for (const h of (res.hits || []) as any[]) {
            const id = String(h.objectID || h.id || "");
            if (id && !seen.has(id)) {
              seen.add(id);
              results.push(normalizeSong(h, "algolia"));
              if (results.length >= limit) break;
            }
          }
        } catch (err) {
          console.warn("[SimilarityService] Algolia tempo query failed:", err);
        }
      }

      // 10 se kam mile to catalog se bharo
      if (results.length < 10) {
        try {
          const res = await client.searchSingleIndex({
            indexName,
            searchParams: {
              query: "",
              filters: `type:song AND NOT objectID:${seed.id}`,
              hitsPerPage: limit,
            },
          });
          for (const h of (res.hits || []) as any[]) {
            const id = String(h.objectID || h.id || "");
            if (id && !seen.has(id)) {
              seen.add(id);
              results.push(normalizeSong(h, "algolia"));
              if (results.length >= limit) break;
            }
          }
        } catch {}
      }

      return results;
    } catch (err) {
      console.warn("[SimilarityService] Algolia candidates search error:", err);
      return [];
    }
  },

  /**
   * Core API (Recombee) se "jo log ye sunte hain wo ye bhi sunte hain" wale gaane. Fail = [].
   */
  async fetchBackendCandidates(seedId: string, limit = 15): Promise<Song[]> {
    if (!seedId) return [];
    try {
      const response = await api.get<Song[]>(
        `/recommendations/similar/${encodeURIComponent(seedId)}?count=${limit}`
      );
      if (Array.isArray(response.data) && response.data.length > 0) {
        return response.data.map((s) => normalizeSong(s, "api"));
      }
    } catch (err) {
      console.warn(`[SimilarityService] Backend /recommendations/similar failed for ${seedId}:`, err);
    }
    return [];
  },

  /**
   * Core API ke radio se gaane (excludeIds hata ke). Fail = [].
   */
  async fetchBackendRadioCandidates(
    seedId: string,
    excludeIds: string[] = [],
    limit = 12
  ): Promise<Song[]> {
    if (!seedId) return [];
    try {
      const excParam =
        excludeIds.length > 0
          ? `&excludeIds=${encodeURIComponent(excludeIds.join(","))}`
          : "";
      const response = await api.get<Song[]>(
        `/recommendations/radio?seedSongId=${encodeURIComponent(seedId)}${excParam}&count=${limit}`
      );
      if (Array.isArray(response.data) && response.data.length > 0) {
        return response.data.map((s) => normalizeSong(s, "api"));
      }
    } catch (err) {
      console.warn(`[SimilarityService] Backend /recommendations/radio failed for ${seedId}:`, err);
    }
    return [];
  },

  /**
   * MAIN function: click hue gaane jaise gaane dhoondo.
   * Recombee, Algolia search, radio aur (diya ho to) aas-paas ke gaane - sab jodo, upar wale score se sort karo,
   * aur ek artist / album ke max 2 gaane rakho (variety ke liye; kam pade to ye shart dheeli).
   * Output: zyada se zyada `count` gaane. Seed na ho = [].
   */
  async findSimilarSongs(
    seedSong: Song | PlayerSong,
    options: FindSimilarOptions = {}
  ): Promise<Song[]> {
    if (!seedSong?.id) return [];

    const count = options.count ?? 15;
    const excludeSet = new Set<string>([
      seedSong.id,
      ...(options.excludeIds || []),
      ...(options.dislikedSongIds || []),
    ]);

    // Seed me genre / tempo jaisi zaroori jaankari na ho to Algolia se poora record lao
    let hydratedSeed: Song | PlayerSong = seedSong;
    if (
      hydratedSeed.id &&
      (hydratedSeed.tempo == null || !hydratedSeed.genre || !hydratedSeed.album)
    ) {
      try {
        const { client, indexName } = getAlgoliaClient();
        const hit = (await client.getObject({
          indexName,
          objectID: hydratedSeed.id,
        })) as any;
        if (hit) {
          hydratedSeed = {
            ...hydratedSeed,
            ...normalizeSong(hit, "algolia"),
          };
        }
      } catch {}
    }

    // 1. Algolia, Recombee aur radio - teeno se ek saath candidates lao
    const [algoliaResults, backendResults, radioResults] = await Promise.allSettled([
      this.fetchAlgoliaCandidates(hydratedSeed, count * 2),
      this.fetchBackendCandidates(hydratedSeed.id, count),
      options.excludeIds && options.excludeIds.length > 0
        ? this.fetchBackendRadioCandidates(hydratedSeed.id, options.excludeIds, count)
        : Promise.resolve([]),
    ]);

    const algoliaCandidates =
      algoliaResults.status === "fulfilled" ? algoliaResults.value : [];
    const backendCandidates =
      backendResults.status === "fulfilled" ? backendResults.value : [];
    const radioCandidates =
      radioResults.status === "fulfilled" ? radioResults.value : [];

    // 2. Sab jagah ke candidates ek list me (duplicate aur exclude wale hata ke)
    const seenCandidateIds = new Set<string>();
    const candidates: Song[] = [];

    /** Candidate jodo - pehle se ho ya exclude list me ho to nahi. */
    const addCandidate = (s: Song | null | undefined) => {
      if (!s || !s.id || !s.title || s.title.trim().length === 0) return;
      if (excludeSet.has(s.id) || seenCandidateIds.has(s.id)) return;
      seenCandidateIds.add(s.id);
      candidates.push(s);
    };

    // Pehle: Recombee ke recommendations
    backendCandidates.forEach(addCandidate);
    radioCandidates.forEach(addCandidate);

    // Phir: Algolia genre / artist / album / tempo search
    algoliaCandidates.forEach(addCandidate);

    // Phir: aas-paas ke gaane (jaise abhi ki feed / album / explore list), diye hon to
    if (options.contextPool && options.contextPool.length > 0) {
      options.contextPool.forEach(addCandidate);
    }

    // 3. 5 se kam candidates hon to trending gaane bhi jodo
    if (candidates.length < 5) {
      try {
        const { homeService } = await import("./homeService");
        const trending = await homeService.getTrendingSongs(count);
        (trending || []).forEach(addCandidate);
      } catch {}
    }

    // 4. Har candidate ka score + thoda random (barabar score me order badle)
    const scored = candidates.map((c) => {
      const baseScore = this.scoreSimilarity(c, hydratedSeed);
      // Thoda random - ek hi seed se har baar thodi alag queue bane
      const jitter = Math.random() * 0.5;
      return {
        song: c,
        score: baseScore + jitter,
      };
    });

    // Bade score pehle
    scored.sort((a, b) => b.score - a.score);

    // 5. Variety: ek artist ke max 2 aur ek album ke max 2 gaane
    const MAX_PER_ARTIST = 2;
    const MAX_PER_ALBUM = 2;

    const artistCounts = new Map<string, number>();
    const albumCounts = new Map<string, number>();
    const diverse: Song[] = [];
    const deferred: Song[] = [];

    for (const item of scored) {
      if (diverse.length >= count) break;
      const song = item.song;
      const primaryArtist =
        song.artistName?.split(/[,/&]|ft\./i)[0]?.trim().toLowerCase() || "unknown";
      const albumKey = song.album?.trim().toLowerCase();

      const artistHits = artistCounts.get(primaryArtist) || 0;
      const albumHits = albumKey ? albumCounts.get(albumKey) || 0 : 0;

      if (artistHits >= MAX_PER_ARTIST || (albumKey && albumHits >= MAX_PER_ALBUM)) {
        deferred.push(song);
        continue;
      }

      diverse.push(song);
      artistCounts.set(primaryArtist, artistHits + 1);
      if (albumKey) albumCounts.set(albumKey, albumHits + 1);
    }

    // Count poora na ho to roke gaye gaane bhi daal do
    if (diverse.length < count && deferred.length > 0) {
      for (const song of deferred) {
        if (diverse.length >= count) break;
        diverse.push(song);
      }
    }

    return diverse.slice(0, count);
  },
};
