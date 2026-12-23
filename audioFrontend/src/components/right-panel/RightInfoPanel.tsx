/** Right panel: media, milte-julte gaane, artist aur gaane ki jaankari. */
"use client";

import React, { useEffect, useRef, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useStore } from "@tanstack/react-store";
import { Info } from "lucide-react";
import { toast } from "sonner";
import { musicApi, type Song } from "@/lib/api";
import { getImageUrl, getVideoUrl } from "@/lib/image-utils";
import { getSongInfo } from "@/lib/song-info";
import { playerActions, playerStore } from "@/store/player.store";
import { PlaylistPickerModal } from "@/components/PlaylistPickerModal";
import { RightInfoArtistSection } from "./RightInfoArtistSection";
import { RightInfoMediaHeader } from "./RightInfoMediaHeader";
import { RightInfoRelatedSongs } from "./RightInfoRelatedSongs";
import { RightInfoRelatedVideos } from "./RightInfoRelatedVideos";
import { RightInfoSongBioSection } from "./RightInfoSongBioSection";

/** RightInfoPanel component (kaam upar file header me). */
export function RightInfoPanel() {
  const currentSong = useStore(playerStore, (s) => s.currentSong);
  const systemUser = useStore(playerStore, (s) => s.systemUser);
  const favourites = useStore(playerStore, (s) => s.favourites);

  const [isPlaylistModalOpen, setIsPlaylistModalOpen] = useState(false);
  const [isFavLoading, setIsFavLoading] = useState(false);
  const [mediaLoaded, setMediaLoaded] = useState(false);
  const [isMounted, setIsMounted] = useState(false);
  const queryClient = useQueryClient();
  const relatedSongsRef = useRef<HTMLDivElement>(null);
  const relatedVideosRef = useRef<HTMLDivElement>(null);
  const currentSongRef = useRef(currentSong);
  currentSongRef.current = currentSong;
  const excludeIdsRef = useRef<{ songId: string; ids: string[] } | null>(null);

  useEffect(() => {
    setIsMounted(true);
  }, []);

  // Gaana badle to mediaLoaded reset
  useEffect(() => {
    setMediaLoaded(false);
  }, [currentSong?.id]);

  /** Milte-julte gaano ki line left / right scroll. */
  const scrollRelated = (distance: number) => {
    if (relatedSongsRef.current) {
      relatedSongsRef.current.scrollBy({ left: distance, behavior: "smooth" });
    }
  };

  /** Milte-julte videos ki line left / right scroll. */
  const scrollRelatedVideos = (distance: number) => {
    if (relatedVideosRef.current) {
      relatedVideosRef.current.scrollBy({ left: distance, behavior: "smooth" });
    }
  };

  const isFavourite = currentSong
    ? Array.from(favourites).some((id) => String(id) === String(currentSong.id))
    : false;

  // Gaane + artist ki info (peeche load)
  const { data: info, isLoading: isInfoLoading } = useQuery({
    queryKey: [
      "song-info",
      currentSong?.id,
      currentSong?.title,
      currentSong?.artistName,
    ],
    queryFn: () =>
      getSongInfo(currentSong?.title || "", currentSong?.artistName || ""),
    enabled: !!currentSong,
    staleTime: 1000 * 60 * 60,
    gcTime: 1000 * 60 * 60,
    refetchOnMount: false,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });

  // Queue ke agle gaano ke IDs sirf currentSong.id badalne pe snapshot karo,
  // taaki queue updates / page navigation pe right panel dobara refetch na kare.
  if (currentSong?.id && excludeIdsRef.current?.songId !== currentSong.id) {
    const { queue, lastQueueIndex } = playerStore.state;
    const start = lastQueueIndex >= 0 ? lastQueueIndex + 1 : 0;
    const ids = queue
      .slice(start, start + 15)
      .map((s) => String(s.id))
      .filter(Boolean);
    excludeIdsRef.current = { songId: currentSong.id, ids };
  }

  // 1. Milte-julte gaane (Recombee discovery API with queue excludeIds + Algolia)
  const { data: similarSongList = [], isLoading: isRelatedLoading } = useQuery({
    queryKey: ["similar-songs-unified", currentSong?.id],
    queryFn: async () => {
      const song = currentSongRef.current;
      if (!song?.id) return [];
      const upcomingQueueIds =
        excludeIdsRef.current?.songId === song.id
          ? excludeIdsRef.current.ids
          : [];

      // Backend discovery similar songs (excluding queue) aur Algolia ek saath
      const [recombeeResult, algoliaResult] = await Promise.allSettled([
        musicApi.interactions.getSimilarSongs(song.id, 10, upcomingQueueIds),
        musicApi.search.getSimilarSongs(song, 10),
      ]);

      const recombeeTracks: Song[] =
        recombeeResult.status === "fulfilled"
          ? (recombeeResult.value?.data?.data || []).filter(
              (s: Song) =>
                s && s.id && s.id !== song.id && s.title && s.title.trim().length > 0,
            )
          : [];

      const algoliaTracks: Song[] =
        algoliaResult.status === "fulfilled"
          ? (algoliaResult.value || []).filter(
              (s: Song) =>
                s && s.id && s.id !== song.id && s.title && s.title.trim().length > 0,
            )
          : [];

      /** "Pop, Dance" -> genres ka set. */
      const parseGenres = (genreStr?: string | null): Set<string> => {
        if (!genreStr) return new Set();
        return new Set(
          genreStr
            .split(",")
            .map((g) => g.trim().toLowerCase())
            .filter(Boolean),
        );
      };

      /** "A, B & C" -> artists ka set. */
      const parseArtists = (artistStr?: string | null): Set<string> => {
        if (!artistStr) return new Set();
        return new Set(
          artistStr
            .split(/[,/&]|\bft\.?|\bfeat\.?/i)
            .map((a) => a.trim().toLowerCase())
            .filter(Boolean),
        );
      };

      const targetGenres = parseGenres(song.genre);
      const targetArtists = parseArtists(song.artistName);

      // Genre mile to zyada points, artist mile to thode (kai artists sambhalta hai)
      const scoreSong = (s: Song) => {
        let score = 0;
        if (targetGenres.size > 0 && s.genre) {
          const sGenres = parseGenres(s.genre);
          let match = false;
          sGenres.forEach((g) => {
            if (targetGenres.has(g)) match = true;
          });
          if (match) {
            score += 15;
          } else {
            for (const tg of targetGenres) {
              for (const sg of sGenres) {
                if (tg.includes(sg) || sg.includes(tg)) {
                  score += 10;
                  break;
                }
              }
            }
          }
        }
        if (targetArtists.size > 0 && s.artistName) {
          const sArtists = parseArtists(s.artistName);
          let match = false;
          sArtists.forEach((a) => {
            if (targetArtists.has(a)) match = true;
          });
          if (match) {
            score += 8;
          } else {
            for (const ta of targetArtists) {
              for (const sa of sArtists) {
                if (ta.includes(sa) || sa.includes(ta)) {
                  score += 4;
                  break;
                }
              }
            }
          }
        }
        return score;
      };

      const seen = new Set<string>([song.id]);
      const pool: Song[] = [];

      for (const s of recombeeTracks) {
        if (!seen.has(s.id)) {
          seen.add(s.id);
          pool.push(s);
        }
      }

      for (const s of algoliaTracks) {
        if (!seen.has(s.id)) {
          seen.add(s.id);
          pool.push(s);
        }
      }

      const targetLang = song.language?.trim().toLowerCase() || "";
      const diversifyTier = (tierPool: Song[], limit: number, artistCounts: Map<string, number>) => {
        if (targetGenres.size > 0 || targetArtists.size > 0) {
          tierPool.sort((a, b) => scoreSong(b) - scoreSong(a));
        }

        // Variety: ek artist ke max 2 gaane
        const out: Song[] = [];
        const deferred: Song[] = [];

        for (const s of tierPool) {
          const sArtists = parseArtists(s.artistName);
          let artistLimitReached = false;
          for (const a of sArtists) {
            if ((artistCounts.get(a) || 0) >= 2) {
              artistLimitReached = true;
              break;
            }
          }
          if (!artistLimitReached) {
            out.push(s);
            sArtists.forEach((a) => artistCounts.set(a, (artistCounts.get(a) || 0) + 1));
          } else {
            deferred.push(s);
          }
          if (out.length >= limit) break;
        }

        if (out.length < limit) {
          for (const s of deferred) {
            out.push(s);
            if (out.length >= limit) break;
          }
        }
        return out;
      };

      const artistCounts = new Map<string, number>();
      if (!targetLang) {
        return diversifyTier(pool, 10, artistCounts).slice(0, 10);
      }

      // Same language pehle; sirf kam padne par hi doosri language ke gaane
      const sameLangPool = pool.filter(
        (s) => (s.language?.trim().toLowerCase() || "") === targetLang,
      );
      const otherLangPool = pool.filter(
        (s) => (s.language?.trim().toLowerCase() || "") !== targetLang,
      );
      const selected = diversifyTier(sameLangPool, 10, artistCounts);
      if (selected.length < 10) {
        selected.push(
          ...diversifyTier(otherLangPool, 10 - selected.length, artistCounts),
        );
      }
      return selected.slice(0, 10);
    },
    enabled: !!currentSong?.id,
    staleTime: Infinity,
    gcTime: 1000 * 60 * 60,
    refetchOnMount: false,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });

  // 2. Similar music videos (dedicated backend /api/videos/{id}/similar - sound-first + artist/album affinity)
  const { data: similarVideos = [], isLoading: isRelatedVideosLoading } = useQuery({
    queryKey: ["similar-videos", currentSong?.id],
    queryFn: () => musicApi.videos.getSimilar(currentSong!.id, 10),
    enabled: !!currentSong?.id,
    staleTime: Infinity,
    gcTime: 1000 * 60 * 60,
    refetchOnMount: false,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });

  // 3. Artist follow status / followers
  const { data: artistFollowData } = useQuery({
    queryKey: ["artist-follow-status", currentSong?.artistName],
    queryFn: () => musicApi.artists.getFollowStatus(currentSong!.artistName),
    enabled: !!currentSong?.artistName,
    staleTime: Infinity,
    gcTime: 1000 * 60 * 60,
    refetchOnMount: false,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });

  if (!isMounted || !currentSong) {
    return (
      <aside className="hidden lg:flex w-72.5 xl:w-[320px] 2xl:w-85 bg-background h-[calc(100vh-64px)] fixed right-0 top-16 z-40 p-6 flex-col items-center justify-center text-center pb-24">
        <div className="w-14 h-14 rounded-full bg-muted border border-border flex items-center justify-center text-zinc-600 mb-3">
          <Info size={24} />
        </div>

        <p className="text-sm font-semibold text-white">Song & Artist Info</p>

        <p className="text-xs text-zinc-400 mt-1 max-w-50">
          Play a song to view description, artist biography, and source links.
        </p>
      </aside>
    );
  }

  const activeVideoKey = currentSong.videoKey;

  const directVideoUrl = activeVideoKey
    ? getVideoUrl(activeVideoKey)
    : undefined;

  const songImage = currentSong.imageKey
    ? getImageUrl(currentSong.imageKey, {
        width: 700,
        height: 700,
        quality: 90,
        aspectRatio: "1-1",
      })
    : currentSong.posterUrl;

  const artistCoverUrl = currentSong.imageKey
    ? getImageUrl(currentSong.imageKey, {
        width: 600,
        height: 600,
        aspectRatio: "1-1",
      })
    : null;

  /** Playlist me jodo modal. */
  const handlePlaylist = () => {
    if (!systemUser?.id) {
      toast.error("Sign in required", {
        description: "Please sign in to add songs to playlists.",
      });
      return;
    }
    setIsPlaylistModalOpen(true);
  };

  /** Like / unlike. */
  const handleFavourite = async () => {
    if (!systemUser?.id) {
      toast.error("Sign in required", {
        description: "Please sign in to save songs to your library.",
      });
      return;
    }
    if (!currentSong?.id || isFavLoading) return;

    try {
      setIsFavLoading(true);
      const wasFav = isFavourite;
      await playerActions.toggleFavourite(currentSong.id);

      queryClient.invalidateQueries({ queryKey: ["favourites"] });
      queryClient.invalidateQueries({ queryKey: ["favourite-songs"] });

      toast.success(
        wasFav ? "Removed from Favourites" : "Added to Favourites",
        {
          description: wasFav
            ? `"${currentSong.title}" removed from your collection.`
            : `"${currentSong.title}" added to your collection.`,
        },
      );
    } catch (err: any) {
      toast.error(err?.response?.data?.message || err?.message || "Failed to update favourites");
    } finally {
      setIsFavLoading(false);
    }
  };

  const artistName = currentSong?.artistName?.trim() || "";

  return (
    <>
      <aside className="hidden lg:block w-72.5 xl:w-[320px] 2xl:w-85 bg-background h-[calc(100vh-64px)] fixed right-0 top-16 z-40 overflow-y-auto no-scrollbar pb-36">
        <div>
          {/* 1. MEDIA */}
          <RightInfoMediaHeader
            currentSong={currentSong}
            directVideoUrl={directVideoUrl}
            songImage={songImage}
            mediaLoaded={mediaLoaded}
            setMediaLoaded={setMediaLoaded}
            isFavourite={isFavourite}
            isFavLoading={isFavLoading}
            onPlaylist={handlePlaylist}
            onFavourite={handleFavourite}
            onOpenFullVideo={() => playerActions.openFullVideo()}
          />

          {/* Video ke neeche */}
          <div className="px-4 pl-0 space-y-4">
            {/* 2. MILTE-JULTE GAANE */}
            <RightInfoRelatedSongs
              similarSongs={similarSongList}
              artistMoreSongs={similarSongList}
              isRelatedLoading={isRelatedLoading}
              scrollRelated={scrollRelated}
              relatedSongsRef={relatedSongsRef}
            />

            {/* 2b. MILTE-JULTE VIDEOS */}
            <RightInfoRelatedVideos
              videos={similarVideos}
              isLoading={isRelatedVideosLoading}
              scrollVideos={scrollRelatedVideos}
              relatedVideosRef={relatedVideosRef}
            />

            {/* 3. ARTIST KE BAARE ME */}
            <RightInfoArtistSection
              info={info}
              isInfoLoading={isInfoLoading}
              artistCoverUrl={artistCoverUrl}
              artistName={artistName}
              followersCount={artistFollowData?.data?.followersCount}
              artistId={artistFollowData?.data?.artistId}
            />

            {/* 4. GAANE KE BAARE ME */}
            <RightInfoSongBioSection
              description={info?.song?.description}
              source={info?.song?.source}
            />
          </div>
        </div>
      </aside>

      {/* Playlist Modal */}
      <PlaylistPickerModal
        isOpen={isPlaylistModalOpen}
        onClose={() => setIsPlaylistModalOpen(false)}
        songId={currentSong.id}
        songTitle={currentSong.title}
      />
    </>
  );
}
