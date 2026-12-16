/** Home ka hero: sabse zyada follow hone wala artist (GET /api/artists followers ke order me aata hai). */
"use client";

import { Loader2, Play } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import {
  useArtistFollowStatus,
  useArtists,
  useFollowArtistMutation,
  useUnfollowArtistMutation,
} from "@/hooks/queries";
import { musicApi, type Song } from "@/lib/api";
import { getImageUrl } from "@/lib/image-utils";
import { mapListToPlayerSongs } from "@/lib/player-utils";
import { useAppSelector } from "@/store/hooks";
import { playerActions } from "@/store/player.store";

/** HomeHeroBanner component (kaam upar file header me). */
export function HomeHeroBanner() {
  const systemUser = useAppSelector((s) => s.auth.systemUser);
  const { data: artists = [], isLoading } = useArtists(1, 1);
  const artist = artists[0];
  const { data: followStatus } = useArtistFollowStatus(
    systemUser ? artist?.id : undefined,
  );
  const follow = useFollowArtistMutation();
  const unfollow = useUnfollowArtistMutation();
  const [isStarting, setIsStarting] = useState(false);

  if (isLoading) {
    return (
      <div className="relative z-10 h-52 rounded-3xl bg-zinc-900 animate-pulse" />
    );
  }
  if (!artist) return null;

  const photo = getImageUrl(artist.coverImageKey, {
    width: 640,
    height: 640,
    focus: "face",
    aspectRatio: "1-1",
  });
  const isFollowing = Boolean((followStatus as any)?.isFollowing);

  /** Artist ke top gaane bajao. */
  const playTop = async () => {
    setIsStarting(true);
    try {
      const res = await musicApi.artists.getSongs(
        artist.id,
        1,
        15,
        artist.name,
      );
      const songs: Song[] = res?.data?.data || [];
      if (songs.length > 0) playerActions.playAll(mapListToPlayerSongs(songs));
    } finally {
      setIsStarting(false);
    }
  };

  const toggleFollow = () => {
    if (!systemUser) return;
    if (isFollowing) unfollow.mutate(artist.id);
    else follow.mutate(artist.id);
  };

  return (
    <section className="relative z-10 h-52 sm:h-56 rounded-3xl overflow-hidden bg-[#221b2b] flex">
      {/* Photo ke rang ka dhundhla background */}
      {photo && (
        <div
          className="absolute -inset-10 bg-cover bg-center opacity-55 blur-[40px] saturate-150"
          style={{ backgroundImage: `url(${photo})` }}
        />
      )}
      <div className="absolute inset-0 bg-gradient-to-r from-background/95 via-background/60 to-transparent" />

      <div className="relative flex-1 min-w-0 flex flex-col justify-center gap-1.5 px-6 sm:px-8">
        <span className="text-[11px] font-bold uppercase tracking-[0.08em] text-zinc-300">
          Most followed on One Melody
        </span>
        <Link
          href={`/artists/${artist.id}`}
          className="text-4xl sm:text-5xl font-extrabold text-white tracking-tight leading-[1.15] pb-1 truncate hover:underline"
        >
          {artist.name}
        </Link>
        {typeof artist.followersCount === "number" && (
          <span className="text-sm text-zinc-300">
            {artist.followersCount.toLocaleString("en-IN")} followers
          </span>
        )}
        <div className="flex items-center gap-2.5 mt-3">
          <button
            type="button"
            onClick={playTop}
            disabled={isStarting}
            className="inline-flex items-center gap-2 px-5 py-2.5 rounded-full bg-white text-background text-sm font-bold hover:scale-[1.03] active:scale-95 transition-transform disabled:opacity-70"
          >
            {isStarting ? (
              <Loader2 size={15} className="animate-spin" />
            ) : (
              <Play size={15} fill="currentColor" />
            )}
            Play top songs
          </button>
          {systemUser && (
            <button
              type="button"
              onClick={toggleFollow}
              disabled={follow.isPending || unfollow.isPending}
              className="px-5 py-2.5 rounded-full border border-border-strong text-sm font-semibold text-white hover:border-white/50 transition-colors disabled:opacity-60"
            >
              {isFollowing ? "Following" : "Follow"}
            </button>
          )}
        </div>
      </div>

      {photo && (
        <div
          className="relative hidden sm:block w-52 sm:w-56 shrink-0 bg-cover bg-[center_20%]"
          style={{
            backgroundImage: `url(${photo})`,
            maskImage: "linear-gradient(90deg, transparent, #000 35%)",
            WebkitMaskImage: "linear-gradient(90deg, transparent, #000 35%)",
          }}
        />
      )}
    </section>
  );
}
