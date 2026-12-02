/** Artist page (browser side): photo, follow, popular gaane (infinite). */
"use client";

import { useEffect, useState, useRef, useMemo } from "react";
import { useQuery, useInfiniteQuery, useQueryClient } from "@tanstack/react-query";
import { musicApi, type Artist, type Song } from "@/lib/api";
import { useAppSelector } from "@/store/hooks";
import { getImageUrl } from "@/lib/image-utils";
import { playerActions } from "@/store/player.store";
import { mapListToPlayerSongs } from "@/lib/player-utils";
import { getSolidBgFromImage } from "@/lib/color-utils";
import { toast } from "sonner";
import { NotFoundPage, ServerErrorPage, SomethingWentWrongPage } from "@/components/ErrorPages";
import { previewPlayer } from "@/lib/preview-player";
import { ArtistHero, ArtistPopularSongs, ArtistSkeleton } from "./components";

/** ArtistClientView ke props. */
interface ArtistClientViewProps {
  id: string;
  initialArtist?: Artist | null;
  initialSongs?: Song[];
}

/** ArtistClientView component (kaam upar file header me). */
export function ArtistClientView({
  id,
  initialArtist,
  initialSongs = [],
}: ArtistClientViewProps) {
  const currentSong = useAppSelector((s) => s.player.currentSong);
  const isPlaying = useAppSelector((s) => s.player.isPlaying);
  const systemUser = useAppSelector((s) => s.auth.systemUser);
  const queryClient = useQueryClient();

  const [backgroundColor, setBackgroundColor] = useState("#181818");
  const [isFollowLoading, setIsFollowLoading] = useState(false);
  const [localFollowStatus, setLocalFollowStatus] = useState<{
    followersCount: number;
    isFollowing: boolean;
  } | null>(null);

  /* -------------------------------------------------------------------------- */
  /*                                ARTIST QUERY                                */
  /* -------------------------------------------------------------------------- */

  const {
    data: artistResponse,
    isLoading: isArtistLoading,
    error: artistError,
    refetch: refetchArtist,
  } = useQuery({
    queryKey: ["artist", id],
    queryFn: () => musicApi.artists.getById(id),
    initialData: initialArtist ? { data: initialArtist } : undefined,
  });

  const artist = artistResponse?.data;

  /* -------------------------------------------------------------------------- */
  /*                                 SONG QUERY                                 */
  /* -------------------------------------------------------------------------- */

  const initialInfiniteData = useMemo(() => {
    if (!initialSongs || initialSongs.length === 0) return undefined;
    return {
      pages: [
        {
          data: {
            data: initialSongs,
            pagination: {
              page: 1,
              limit: 15,
              total: initialSongs.length,
              hasNext: initialSongs.length >= 15,
            },
          },
        },
      ],
      pageParams: [1],
    };
  }, [initialSongs]);

  // Gaane seedha Algolia se, infinite scroll (15 ek page me)
  const {
    data: songsInfiniteData,
    isLoading: isSongsLoading,
    isFetching: isSongsFetching,
    isFetchingNextPage,
    hasNextPage,
    fetchNextPage,
    error: _songsError,
    refetch: refetchSongs,
  } = useInfiniteQuery({
    queryKey: ["artist-songs", id, artist?.name],
    queryFn: ({ pageParam = 1 }) =>
      musicApi.artists.getSongs(id, pageParam as number, 15, artist?.name),
    initialPageParam: 1,
    initialData: initialInfiniteData,
    getNextPageParam: (lastPage: any) => {
      if (!lastPage?.data?.pagination) return undefined;
      return lastPage.data.pagination.hasNext
        ? lastPage.data.pagination.page + 1
        : undefined;
    },
    enabled: Boolean(id && (artist?.name || !isArtistLoading)),
  });

  /* -------------------------------------------------------------------------- */
  /*                              FOLLOW STATUS                           */
  /* -------------------------------------------------------------------------- */

  const { data: followStatusData } = useQuery({
    queryKey: ["artist-follow-status", id],
    queryFn: async () => {
      if (!id || !systemUser?.id) return null;
      const res = await musicApi.artists.getFollowStatus(id);
      return res?.data;
    },
    enabled: Boolean(id && systemUser?.id),
    staleTime: 1000 * 60 * 2,
  });

  // Followers ki UI state server cache ke saath sync
  useEffect(() => {
    if (followStatusData) {
      setLocalFollowStatus({
        followersCount: followStatusData.followersCount,
        isFollowing: followStatusData.isFollowing,
      });
    }
  }, [followStatusData]);

  /* -------------------------------------------------------------------------- */
  /*                              DERIVED VALUES                                */
  /* -------------------------------------------------------------------------- */

  const songs = useMemo(() => {
    return (
      songsInfiniteData?.pages?.flatMap(
        (page: any) => page?.data?.data || []
      ) || []
    );
  }, [songsInfiniteData]);

  const totalSongsCount =
    songsInfiniteData?.pages?.[0]?.data?.pagination?.total || songs.length;

  /* -------------------------------------------------------------------------- */
  /*                         INFINITE SCROLL (neeche aane pe aur)                           */
  /* -------------------------------------------------------------------------- */

  const observerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const target = observerRef.current;
    if (!target) return;

    const rootElement = document.querySelector("main");
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries[0].isIntersecting && hasNextPage && !isFetchingNextPage) {
          fetchNextPage();
        }
      },
      {
        root: rootElement,
        rootMargin: "300px",
        threshold: 0.01,
      }
    );

    observer.observe(target);
    return () => {
      observer.unobserve(target);
    };
  }, [hasNextPage, isFetchingNextPage, fetchNextPage]);

  const isFollowing =
    localFollowStatus?.isFollowing ?? followStatusData?.isFollowing ?? false;
  const followersCount =
    localFollowStatus?.followersCount ??
    followStatusData?.followersCount ??
    artist?.followersCount ??
    0;

  const coverUrl = getImageUrl(artist?.coverImageKey, {
    width: 600,
    height: 600,
    focus: "auto",
    aspectRatio: "1-1",
  });

  /* -------------------------------------------------------------------------- */
  /*                         ARTIST KA RANG                               */
  /* -------------------------------------------------------------------------- */

  useEffect(() => {
    let cancelled = false;

    /** Photo se main rang. */
    async function extractColor() {
      if (!coverUrl) {
        setBackgroundColor("#181818");
        return;
      }

      const color = await getSolidBgFromImage(coverUrl, artist?.name || "artist");

      if (!cancelled) {
        setBackgroundColor(color);
      }
    }

    extractColor();

    return () => {
      cancelled = true;
    };
  }, [coverUrl, artist?.name]);

  /* -------------------------------------------------------------------------- */
  /*                                  LOADING                                   */
  /* -------------------------------------------------------------------------- */

  // Loading sirf tab jab server (SSR) se artist / gaane bhi na mile hon
  if (!artist && (isArtistLoading || isSongsLoading)) {
    return <ArtistSkeleton />;
  }

  // Error / nahi mila
  if (artistError || !artist) {
    const is404 =
      !artist ||
      (artistError as any)?.status === 404 ||
      (artistError as any)?.response?.status === 404;
    const is500 =
      (artistError as any)?.status >= 500 ||
      (artistError as any)?.response?.status >= 500;

    if (is404 && !is500) {
      return <NotFoundPage />;
    }
    if (is500) {
      return (
        <ServerErrorPage
          onRetry={() => {
            refetchArtist();
            refetchSongs();
          }}
        />
      );
    }
    return (
      <SomethingWentWrongPage
        error={artistError as Error}
        reset={() => {
          refetchArtist();
          refetchSongs();
        }}
      />
    );
  }

  /* -------------------------------------------------------------------------- */
  /*                              SAARE GAANE BAJAO                                */
  /* -------------------------------------------------------------------------- */

  const handlePlayAll = async () => {
    if (songs.length === 0) return;
    const firstSong = songs[0];
    let songToPlay = firstSong;

    if (!firstSong.songKey && firstSong.id) {
      try {
        const res = await musicApi.songs.getById(firstSong.id);
        if (res?.data) {
          songToPlay = { ...firstSong, ...res.data };
        }
      } catch (err) {
        console.warn("Failed to fetch full song details for playAll:", err);
      }
    }

    const updatedSongs = [...songs];
    updatedSongs[0] = songToPlay;
    playerActions.playAll(mapListToPlayerSongs(updatedSongs));
    toast.success("Playing Songs", {
      description: `Starting playback for ${artist?.name || "artist"}.`,
    });
  };

  /* -------------------------------------------------------------------------- */
  /*                              PLAY SONG                                     */
  /* -------------------------------------------------------------------------- */

  const handlePlaySong = async (song: any, index: number) => {
    previewPlayer.stopPreview(true);
    const isActive = currentSong?.id === song.id;

    if (isActive) {
      playerActions.setIsPlaying(!isPlaying);
      return;
    }

    let songToPlay = song;
    if (!song.songKey && song.id) {
      try {
        const res = await musicApi.songs.getById(song.id);
        if (res?.data) {
          songToPlay = { ...song, ...res.data };
        }
      } catch (err) {
        console.warn("Failed to fetch full song details for song playback:", err);
      }
    }

    const updatedSongs = [...songs];
    updatedSongs[index] = songToPlay;
    const allPlayerSongs = mapListToPlayerSongs(updatedSongs);
    playerActions.playAllFrom(allPlayerSongs, index);
  };

  /* -------------------------------------------------------------------------- */
  /*                              FOLLOW HANDLER                                */
  /* -------------------------------------------------------------------------- */

  const handleFollowToggle = async () => {
    if (!systemUser?.id) {
      playerActions.openAuthModal();
      toast.error("Sign in required", {
        description: "Please sign in to follow artists.",
      });
      return;
    }
    if (!id || isFollowLoading) return;

    try {
      setIsFollowLoading(true);
      const isCurrentlyFollowing = isFollowing;
      let res;
      if (isCurrentlyFollowing) {
        res = await musicApi.artists.unfollow(id);
        toast.success("Unfollowed", {
          description: `You are no longer following ${artist?.name || "this artist"}.`,
        });
      } else {
        res = await musicApi.artists.follow(id);
        toast.success("Following", {
          description: `You are now following ${artist?.name || "this artist"}.`,
        });
      }

      if (res?.data) {
        setLocalFollowStatus({
          followersCount: res.data.followersCount,
          isFollowing: res.data.isFollowing,
        });
        queryClient.setQueryData(["artist-follow-status", id], res.data);
        if (artist?.name) {
          queryClient.setQueryData(["artist-follow-status", artist.name], res.data);
        }
      }
    } catch (err: any) {
      toast.error(
        err?.response?.data?.message || err?.message || "Failed to update follow status"
      );
    } finally {
      setIsFollowLoading(false);
    }
  };

  const isSongsPending = (isSongsLoading || isSongsFetching) && songs.length === 0;

  return (
    <div className="min-h-full pb-24 px-2">
      {/* Hero Header */}
      <ArtistHero
        artist={artist}
        coverUrl={coverUrl}
        backgroundColor={backgroundColor}
        followersCount={followersCount}
        songs={songs}
        isFollowing={isFollowing}
        isFollowLoading={isFollowLoading}
        isSongsLoading={isSongsPending}
        onPlayAll={handlePlayAll}
        onFollowToggle={handleFollowToggle}
      />

      {/* Popular Tracks */}
      <ArtistPopularSongs
        songs={songs}
        totalCount={totalSongsCount}
        currentSong={currentSong}
        isPlaying={isPlaying}
        isLoading={isSongsPending}
        onPlaySong={handlePlaySong}
        hasNextPage={hasNextPage}
        isFetchingNextPage={isFetchingNextPage}
        onLoadMore={() => fetchNextPage()}
        observerRef={observerRef}
      />
    </div>
  );
}
