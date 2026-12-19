/** Home page (browser side): hero artist, SSE stream, fallback queries, shelves. */
"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useMemo, useRef, useState } from "react";
import {
  readRecentlyPlayed,
  subscribeRecentlyPlayed,
} from "@/lib/recently-played";
import { useAppSelector } from "@/store/hooks";
import {
  ServerErrorPage,
  SomethingWentWrongPage,
} from "../../components/ErrorPages";
import {
  clearSessionStorage,
  formatPaginated,
  musicApi,
  type Song,
  subscribeHomeStream,
} from "../../lib/api";
import { mapListToPlayerSongs } from "../../lib/player-utils";
import { playerActions } from "../../store/player.store";
import {
  FeaturedPlaylistsSection,
  FullVideosSection,
  HomeHeroBanner,
  HomeSkeleton,
  ShortsSection,
  SongShelf,
  TopArtistsSection,
} from "./components";

const HOME_CACHE_TTL_MS = 5 * 60 * 1000;

/** HomeClientView component (kaam upar file header me). */
export function HomeClientView() {
  const queryClient = useQueryClient();
  const systemUser = useAppSelector((s) => s.auth.systemUser);
  const hasCachedHome = () => {
    const artistsState = queryClient.getQueryState(["home-artists", systemUser?.id]);
    const playlistsState = queryClient.getQueryState(["home-playlists", systemUser?.id]);
    const now = Date.now();
    return Boolean(
      artistsState?.data &&
        playlistsState?.data &&
        now - artistsState.dataUpdatedAt < HOME_CACHE_TTL_MS &&
        now - playlistsState.dataUpdatedAt < HOME_CACHE_TTL_MS,
    );
  };
  const [streamActive, setStreamActive] = useState(() => !hasCachedHome());
  const [useFallback, setUseFallback] = useState(false);
  const videosScrollRef = useRef<HTMLDivElement>(null);

  const scrollVideos = (distance: number) => {
    if (videosScrollRef.current) {
      videosScrollRef.current.scrollBy({ left: distance, behavior: "smooth" });
    }
  };

  // 0. Pehle: ek SSE stream - saare home sections ek connection pe ek-ek karke
  //    (agar cache abhi fresh hai to wapas aane pe dobara refetch nahi karna)
  useEffect(() => {
    if (hasCachedHome()) {
      setStreamActive(false);
      return;
    }

    setStreamActive(true);
    const timer: NodeJS.Timeout | null = setTimeout(() => {
      // 3.5 second me stream poora na ho to alag queries (fallback)
      setUseFallback(true);
      setStreamActive(false);
    }, 3500);

    const unsubscribe = subscribeHomeStream({
      userId: systemUser?.id,
      onSection: (section, payload) => {
        if (section === "featured") {
          queryClient.setQueryData(["featured-songs"], payload);
        } else if (section === "trending") {
          queryClient.setQueryData(["trending-songs"], payload);
        } else if (section === "artists") {
          queryClient.setQueryData(
            ["home-artists", systemUser?.id],
            formatPaginated(payload),
          );
        } else if (section === "playlists") {
          queryClient.setQueryData(
            ["home-playlists", systemUser?.id],
            formatPaginated(payload),
          );
        } else if (section === "videos") {
          queryClient.setQueryData(["home-videos", systemUser?.id], payload);
        } else if (section === "recommendations" && systemUser?.id) {
          queryClient.setQueryData(["recommendations", systemUser.id], payload);
        }
      },
      onComplete: () => {
        if (timer) clearTimeout(timer);
        setStreamActive(false);
      },
      onError: () => {
        if (timer) clearTimeout(timer);
        setUseFallback(true);
        setStreamActive(false);
      },
    });

    return () => {
      if (timer) clearTimeout(timer);
      unsubscribe();
    };
  }, [systemUser?.id, queryClient]);

  // 1. Featured gaane (fallback)
  const { data: featuredSongs } = useQuery({
    queryKey: ["featured-songs"],
    queryFn: () => musicApi.songs.getFeatured(),
    enabled: useFallback,
    staleTime: 5 * 60 * 1000,
  });

  // 2. Trending gaane - apni shelf nahi, bas baaki shelves khaali hon to kaam aate hain
  const { data: trending } = useQuery({
    queryKey: ["trending-songs"],
    queryFn: () => musicApi.interactions.getTrending(15),
    enabled: useFallback,
    staleTime: 5 * 60 * 1000,
  });

  // 3. Home artists (user ke followed + popular, max 8)
  const {
    data: artists,
    isLoading: isArtistsLoading,
    error: artistsError,
  } = useQuery({
    queryKey: ["home-artists", systemUser?.id],
    queryFn: () => musicApi.artists.home(8),
    enabled: useFallback,
    staleTime: 5 * 60 * 1000,
  });

  // 3b. Home playlists (user ke hisaab se personalized, max 8; reload pe fresh mix, navigation pe cache reuse)
  const { data: playlists, isLoading: isPlaylistsLoading } = useQuery({
    queryKey: ["home-playlists", systemUser?.id],
    queryFn: () => musicApi.playlists.home(8),
    enabled: useFallback,
    staleTime: HOME_CACHE_TTL_MS,
    refetchOnWindowFocus: false,
  });

  // 3c. Home videos (stream ke "videos" section se, warna personalized /api/videos/for-you; reload pe fresh mix)
  const { data: homeVideos = [] } = useQuery({
    queryKey: ["home-videos", systemUser?.id],
    queryFn: () => musicApi.videos.getForYou(12),
    enabled: useFallback,
    staleTime: HOME_CACHE_TTL_MS,
    refetchOnWindowFocus: false,
  });

  // 4. Personal recommendations (Recombee; reload pe fresh mix, navigation pe cache reuse)
  const { data: recommendations } = useQuery({
    queryKey: ["recommendations", systemUser?.id],
    queryFn: () => musicApi.interactions.getRecommendations(10),
    enabled: useFallback && !!systemUser?.id,
    staleTime: HOME_CACHE_TTL_MS,
    refetchOnWindowFocus: false,
  });

  // Recommendations aate hi queue me jodo
  useEffect(() => {
    const songs = recommendations?.data?.data || recommendations?.data;
    if (Array.isArray(songs) && songs.length > 0) {
      playerActions.enqueue(mapListToPlayerSongs(songs));
    }
  }, [recommendations]);

  // 5. Haal me sune - sirf is device ki list (localStorage)
  const [effectiveRecentlyPlayed, setRecentlyPlayed] = useState<Song[]>(() => {
    const saved = readRecentlyPlayed();
    if (saved.length > 0 || typeof window === "undefined") return saved;
    // Purane version ne sirf aakhri gaana rakha ho
    try {
      const lastSong = JSON.parse(
        localStorage.getItem("last_current_song") || "null",
      );
      if (lastSong?.id) return [lastSong];
    } catch {}
    return [];
  });

  useEffect(() => subscribeRecentlyPlayed(setRecentlyPlayed), []);

  const effectiveIsArtistsLoading =
    isArtistsLoading || (streamActive && !artists?.data?.data);

  const playlistList = playlists?.data?.data || [];
  const effectiveIsPlaylistsLoading =
    isPlaylistsLoading || (streamActive && !playlists?.data?.data);

  // Jump Back In / Made For You: dono shelves alag-alag gaane dikhayein (duplicate nahi)
  const hasRecentHistory = Boolean(
    effectiveRecentlyPlayed && effectiveRecentlyPlayed.length > 0,
  );
  const recsRaw = recommendations?.data?.data || recommendations?.data || [];
  const recsList: Song[] = Array.isArray(recsRaw) ? recsRaw : [];
  const hasRecommendations = recsList.length > 0;

  const uniqueById = (items: Song[]) => {
    const seen = new Set<string>();
    const out: Song[] = [];
    for (const s of items) {
      if (!s?.id || seen.has(s.id)) continue;
      seen.add(s.id);
      out.push(s);
    }
    return out;
  };

  // 1. Made For You: personal recommendations, na ho to featured, warna trending
  const madeForYouSongs = useMemo(() => {
    const trendList: Song[] = trending?.data?.data || [];
    const featList: Song[] = featuredSongs || [];
    const primary = hasRecommendations
      ? recsList
      : featList.length > 0
        ? featList
        : trendList;
    return uniqueById(primary).slice(0, 10);
  }, [hasRecommendations, recsList, featuredSongs, trending?.data?.data]);

  const jumpBackInTitle = hasRecentHistory
    ? "Jump back in"
    : "Featured for you";

  // 2. Jump Back In / Featured for you: Made For You me dikh chuke gaane hata kar alag list
  const jumpBackInSongs = useMemo(() => {
    const usedIds = new Set(madeForYouSongs.map((s) => s.id));
    const trendList: Song[] = trending?.data?.data || [];
    const featList: Song[] = featuredSongs || [];

    if (hasRecentHistory) {
      const distinctHistory = uniqueById(effectiveRecentlyPlayed).filter(
        (s) => !usedIds.has(s.id),
      );
      if (distinctHistory.length > 0) {
        return distinctHistory.slice(0, 10);
      }
    }

    // Fallback pool (trending pehle taaki featured se alag aaye)
    const fallbackPool = uniqueById([...trendList, ...featList]).filter(
      (s) => !usedIds.has(s.id),
    );
    if (fallbackPool.length > 0) {
      return fallbackPool.slice(0, 10);
    }

    return hasRecentHistory ? uniqueById(effectiveRecentlyPlayed).slice(0, 10) : [];
  }, [
    hasRecentHistory,
    effectiveRecentlyPlayed,
    madeForYouSongs,
    featuredSongs,
    trending?.data?.data,
  ]);

  const artistList = artists?.data?.data || [];

  const hasAnyData = Boolean(
    (featuredSongs && featuredSongs.length > 0) ||
      (trending?.data?.data && trending.data.data.length > 0) ||
      artistList.length > 0 ||
      hasRecentHistory,
  );

  // Zaroori data aa raha ho tab loading
  const isInitialPageLoading =
    !hasAnyData && (effectiveIsArtistsLoading || streamActive);

  // Zaroori queries fail huin?
  const hasCriticalError =
    !isInitialPageLoading && !hasAnyData && !!artistsError;

  if (hasCriticalError) {
    const anyError = artistsError as any;
    const isAuthError =
      anyError?.response?.status === 401 ||
      anyError?.response?.status === 403 ||
      anyError?.status === 401 ||
      anyError?.status === 403 ||
      anyError?.message?.toLowerCase()?.includes("authentication") ||
      anyError?.message?.toLowerCase()?.includes("unauthorized");

    if (isAuthError) {
      if (typeof window !== "undefined") {
        clearSessionStorage();
        window.location.replace("/signup?session_expired=1");
      }
      return <HomeSkeleton />;
    }

    const isServerError = anyError && (anyError as any)?.status >= 500;
    if (isServerError) {
      return <ServerErrorPage onRetry={() => window.location.reload()} />;
    }
    return (
      <SomethingWentWrongPage
        error={anyError as Error}
        reset={() => window.location.reload()}
      />
    );
  }

  if (isInitialPageLoading) {
    return <HomeSkeleton />;
  }

  return (
    <div className="px-4 sm:px-6 md:px-8 xl:px-10 pb-20 bg-background select-none min-h-full">
      <h1 className="sr-only">Home</h1>
      <div className="pt-4 space-y-7">
        <HomeHeroBanner />
        <TopArtistsSection
          isLoading={effectiveIsArtistsLoading}
          artists={artistList}
        />
        <FeaturedPlaylistsSection
          isLoading={effectiveIsPlaylistsLoading}
          playlists={playlistList}
        />
        <SongShelf title="Made for you" songs={madeForYouSongs} />
        <FullVideosSection
          scrollRef={videosScrollRef}
          onScroll={scrollVideos}
          videos={Array.isArray(homeVideos) ? homeVideos : []}
          title="Videos you love"
        />
        <SongShelf
          title={jumpBackInTitle}
          href={hasRecentHistory ? "/history" : undefined}
          songs={jumpBackInSongs}
        />
        <ShortsSection />
      </div>
    </div>
  );
}
