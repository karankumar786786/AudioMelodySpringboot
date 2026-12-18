/** Shorts (browser side): ek vertical player, like / share, upar-neeche next short. Upload mobile app se. */
"use client";

import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import {
  ChevronDown,
  ChevronUp,
  Clapperboard,
  Heart,
  Music2,
  Share2,
  Volume2,
  VolumeX,
} from "lucide-react";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { musicApi, type Short, type Song, shortsFeedQuery } from "@/lib/api";
import { getImageUrl } from "@/lib/image-utils";
import { playSong } from "@/lib/play-song";
import { getMediaUrl } from "@/lib/player-utils";
import { playerActions } from "@/store/player.store";

/** Ek short ka video (HLS: Safari me native, baaki me hls.js). */
function ShortVideo({
  short,
  muted,
  onToggleMute,
}: {
  short: Short;
  muted: boolean;
  onToggleMute: () => void;
}) {
  const videoRef = useRef<HTMLVideoElement>(null);
  const src = getMediaUrl(short.hlsKey);
  const poster = getMediaUrl(short.thumbnailKey);

  useEffect(() => {
    const video = videoRef.current;
    if (!video || !src) return;
    let hls: { destroy: () => void } | null = null;
    let cancelled = false;

    if (video.canPlayType("application/vnd.apple.mpegurl")) {
      video.src = src;
      video.play().catch(() => {});
    } else {
      import("hls.js").then(({ default: Hls }) => {
        if (cancelled || !Hls.isSupported()) return;
        const instance = new Hls({ maxBufferLength: 10 });
        instance.loadSource(src);
        instance.attachMedia(video);
        instance.on(Hls.Events.MANIFEST_PARSED, () =>
          video.play().catch(() => {}),
        );
        hls = instance;
      });
    }
    return () => {
      cancelled = true;
      hls?.destroy();
      video.removeAttribute("src");
      video.load();
    };
  }, [src]);

  return (
    <div className="relative h-full w-full bg-black">
      {src ? (
        <video
          ref={videoRef}
          poster={poster}
          muted={muted}
          loop
          playsInline
          className="h-full w-full object-cover"
          onClick={(e) => {
            const v = e.currentTarget;
            if (v.paused) v.play().catch(() => {});
            else v.pause();
          }}
        />
      ) : poster ? (
        <img src={poster} alt="" className="h-full w-full object-cover" />
      ) : null}
      <button
        type="button"
        onClick={onToggleMute}
        aria-label={muted ? "Unmute" : "Mute"}
        className="absolute top-4 right-4 w-10 h-10 rounded-full bg-black/50 backdrop-blur flex items-center justify-center text-white"
      >
        {muted ? <VolumeX size={18} /> : <Volume2 size={18} />}
      </button>
    </div>
  );
}

/** ShortsClientView component (kaam upar file header me). */
export function ShortsClientView({ startId }: { startId?: string }) {
  const [index, setIndex] = useState(0);
  const [muted, setMuted] = useState(true);
  const [likes, setLikes] = useState<
    Record<string, { liked: boolean; count: number }>
  >({});
  const watchStart = useRef<number>(Date.now());

  const {
    data,
    isLoading: isFeedLoading,
    isError,
    fetchNextPage,
    hasNextPage,
    isFetchingNextPage,
    refetch,
  } = useInfiniteQuery(shortsFeedQuery);
  // Link wala short alag se lao (feed me ho ya na ho); na mile to seedhi feed
  const { data: startShort, isLoading: isStartLoading } = useQuery({
    queryKey: ["shorts", "one", startId],
    queryFn: () => musicApi.shorts.getById(startId as string),
    enabled: Boolean(startId),
    retry: false,
    staleTime: 1000 * 60,
  });
  const isLoading = isFeedLoading || isStartLoading;
  const shorts: Short[] = useMemo(() => {
    const feed = data?.pages.flatMap((p) => p?.items || []) ?? [];
    if (!startShort) return feed;
    return [startShort, ...feed.filter((s) => s.id !== startShort.id)];
  }, [data, startShort]);
  const current = shorts[index];

  // Aakhri ke paas pahunche to agla page
  useEffect(() => {
    if (index >= shorts.length - 2 && hasNextPage && !isFetchingNextPage)
      fetchNextPage();
  }, [index, shorts.length, hasNextPage, isFetchingNextPage, fetchNextPage]);

  /** Short badalne se pehle kitna dekha, wo bhejo (views). */
  const go = useCallback(
    (delta: number) => {
      const next = index + delta;
      if (next < 0 || next >= shorts.length) return;
      if (current) {
        const watchedMs = Math.min(Date.now() - watchStart.current, 600_000);
        void musicApi.shorts.recordViews([{ shortId: current.id, watchedMs }]);
      }
      watchStart.current = Date.now();
      setIndex(next);
    },
    [index, shorts.length, current],
  );

  // Keyboard: upar / neeche
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.target as HTMLElement)?.tagName === "INPUT") return;
      if (e.key === "ArrowDown") {
        e.preventDefault();
        go(1);
      } else if (e.key === "ArrowUp") {
        e.preventDefault();
        go(-1);
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [go]);

  /** Awaaz chalu ki to gaane wala player roko (do awaaz saath na bajein). */
  const toggleMute = () => {
    setMuted((m) => {
      if (m) playerActions.setIsPlaying(false);
      return !m;
    });
  };

  const likeState = current
    ? (likes[current.id] ?? { liked: current.liked, count: current.likesCount })
    : null;

  const toggleLike = async () => {
    if (!current || !likeState) return;
    const optimistic = {
      liked: !likeState.liked,
      count: likeState.count + (likeState.liked ? -1 : 1),
    };
    setLikes((l) => ({ ...l, [current.id]: optimistic }));
    try {
      const res = likeState.liked
        ? await musicApi.shorts.unlike(current.id)
        : await musicApi.shorts.like(current.id);
      setLikes((l) => ({
        ...l,
        [current.id]: { liked: res.liked, count: res.likesCount },
      }));
    } catch {
      setLikes((l) => ({ ...l, [current.id]: likeState }));
      toast.error("Could not update like");
    }
  };

  const share = async () => {
    if (!current) return;
    const url = `${window.location.origin}/shorts?start=${encodeURIComponent(current.id)}`;
    try {
      if (navigator.share)
        await navigator.share({
          title: current.caption || "One Melody Short",
          url,
        });
      else {
        await navigator.clipboard.writeText(url);
        toast.success("Link copied");
      }
    } catch {
      // user ne share band kiya
    }
  };

  const playLinkedSong = () => {
    const s = current?.song;
    if (!s) return;
    void playSong({
      id: s.id,
      title: s.title,
      artistName: s.artistName,
      imageKey: s.imageKey || "",
      songKey: s.songKey || "",
      duration: s.duration || 0,
    } as Song);
  };

  const upNext = shorts.slice(index + 1, index + 4);

  return (
    <div className="h-[calc(100vh-64px-88px)] px-4 sm:px-6 md:px-8 xl:px-10 pt-6 pb-6 flex gap-8 justify-center">
      {/* Bayein: title + up next */}
      <aside className="hidden lg:flex w-60 shrink-0 flex-col gap-4">
        <h1 className="text-3xl font-bold text-white tracking-tight">Shorts</h1>
        <p className="text-sm text-zinc-400 leading-relaxed">
          Short vertical clips linked to a song. Tap the sound to play the full
          track. Post shorts from the mobile app.
        </p>
        {upNext.length > 0 && (
          <div className="space-y-2 mt-2">
            <p className="text-[11px] font-bold uppercase tracking-[0.08em] text-zinc-500">
              Up next
            </p>
            <div className="flex gap-2">
              {upNext.map((s, i) => (
                <button
                  key={s.id}
                  type="button"
                  onClick={() => go(i + 1)}
                  className="w-[72px] aspect-[9/16] rounded-xl overflow-hidden bg-zinc-800"
                  style={{ opacity: 1 - i * 0.25 }}
                >
                  {s.thumbnailKey ? (
                    <img
                      src={getMediaUrl(s.thumbnailKey)}
                      alt=""
                      className="w-full h-full object-cover"
                    />
                  ) : null}
                </button>
              ))}
            </div>
          </div>
        )}
      </aside>

      {isLoading ? (
        <div className="h-full aspect-[9/16] rounded-3xl bg-zinc-900 animate-pulse" />
      ) : isError ? (
        <div className="self-center text-center">
          <p className="text-white font-semibold">Shorts could not load.</p>
          <button
            type="button"
            onClick={() => refetch()}
            className="mt-3 px-4 py-2 rounded-full bg-white text-background text-sm font-semibold"
          >
            Try again
          </button>
        </div>
      ) : !current ? (
        <div className="self-center flex flex-col items-center text-center gap-3 max-w-sm">
          <span className="w-16 h-16 rounded-full bg-muted flex items-center justify-center text-zinc-400">
            <Clapperboard size={28} />
          </span>
          <p className="text-lg font-semibold text-white">No shorts yet</p>
          <p className="text-sm text-zinc-500">
            Shorts posted from the One Melody mobile app show up here.
          </p>
        </div>
      ) : (
        <>
          {/* Beech: player */}
          <div className="relative h-full aspect-[9/16] max-w-full rounded-3xl overflow-hidden bg-black shrink-0">
            <ShortVideo
              key={current.id}
              short={current}
              muted={muted}
              onToggleMute={toggleMute}
            />
            <div className="pointer-events-none absolute inset-0 bg-gradient-to-b from-black/30 via-transparent to-black/85" />
            <div className="absolute inset-x-0 bottom-0 p-5 space-y-2.5">
              <p className="text-[15px] font-semibold text-white">
                {current.owner?.type === "ADMIN" || !current.owner?.userName
                  ? "One Melody"
                  : `@${current.owner.userName}`}
              </p>
              {current.caption && (
                <p className="text-sm text-white/90 line-clamp-2">
                  {current.caption}
                </p>
              )}
              {current.song && (
                <button
                  type="button"
                  onClick={playLinkedSong}
                  className="flex items-center gap-2 max-w-full pl-1.5 pr-3 py-1.5 rounded-full bg-black/50 backdrop-blur text-xs text-white"
                >
                  {current.song.imageKey ? (
                    <img
                      src={getImageUrl(current.song.imageKey, {
                        width: 48,
                        height: 48,
                        aspectRatio: "1-1",
                      })}
                      alt=""
                      className="w-6 h-6 rounded-full object-cover"
                    />
                  ) : (
                    <Music2 size={14} />
                  )}
                  <span className="truncate">
                    {current.song.title} · {current.song.artistName}
                  </span>
                </button>
              )}
            </div>
          </div>

          {/* Dahine: actions + upar / neeche */}
          <div className="flex flex-col justify-end gap-5 pb-4">
            <button
              type="button"
              onClick={toggleLike}
              className="flex flex-col items-center gap-1.5 text-zinc-300"
              aria-label={likeState?.liked ? "Unlike" : "Like"}
            >
              <span className="w-12 h-12 rounded-full bg-muted flex items-center justify-center">
                <Heart
                  size={22}
                  className="text-white"
                  fill={likeState?.liked ? "currentColor" : "none"}
                />
              </span>
              <span className="text-xs">
                {(likeState?.count ?? 0).toLocaleString("en-IN")}
              </span>
            </button>
            <button
              type="button"
              onClick={share}
              className="flex flex-col items-center gap-1.5 text-zinc-300"
              aria-label="Share"
            >
              <span className="w-12 h-12 rounded-full bg-muted flex items-center justify-center">
                <Share2 size={20} className="text-white" />
              </span>
              <span className="text-xs">Share</span>
            </button>
            <div className="h-6" />
            <button
              type="button"
              onClick={() => go(-1)}
              disabled={index === 0}
              aria-label="Previous short"
              className="w-11 h-11 rounded-full bg-muted flex items-center justify-center text-white disabled:opacity-30"
            >
              <ChevronUp size={22} />
            </button>
            <button
              type="button"
              onClick={() => go(1)}
              disabled={index >= shorts.length - 1}
              aria-label="Next short"
              className="w-11 h-11 rounded-full bg-muted flex items-center justify-center text-white disabled:opacity-30"
            >
              <ChevronDown size={22} />
            </button>
          </div>
        </>
      )}
    </div>
  );
}
