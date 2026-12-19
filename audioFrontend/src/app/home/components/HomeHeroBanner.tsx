/** Home ka hero: admin ka chuna hua artist (GET /api/artists/featured); koi na chuna ho to sabse zyada follow hone wala. */
"use client";

import { Loader2, Play } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import {
  useArtistFollowStatus,
  useFeaturedArtist,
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
  const { data: artist, isLoading } = useFeaturedArtist();
  const { data: followStatus } = useArtistFollowStatus(
    systemUser ? artist?.id : undefined,
  );
  const follow = useFollowArtistMutation();
  const unfollow = useUnfollowArtistMutation();
  const [isStarting, setIsStarting] = useState(false);

  if (isLoading) {
    return (
      <div className="h-56 sm:h-64 rounded-2xl bg-zinc-900 animate-pulse" />
    );
  }
  if (!artist) return null;

  const photo = getImageUrl(artist.coverImageKey, {
    width: 900,
    height: 900,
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
    <section className="relative h-56 sm:h-64 rounded-2xl overflow-hidden bg-zinc-900 flex items-end">
      {photo && (
        <>
          {/* Wahi photo dhundhli karke poore card me, taaki khaali hissa photo ke rang ka lage */}
          <div
            className="absolute -inset-10 bg-cover bg-center blur-[40px]"
            style={{ backgroundImage: `url(${photo})` }}
          />
          {/* Asli photo dahine; baayan kinara dhundhle hisse me ghul jaata hai */}
          <div
            className="absolute inset-y-0 right-0 w-full sm:w-[58%] bg-cover bg-[center_20%] sm:[mask-image:linear-gradient(90deg,transparent,#000_40%)]"
            style={{ backgroundImage: `url(${photo})` }}
          />
        </>
      )}
      <div className="absolute inset-0 bg-gradient-to-t from-background/90 via-background/35 to-transparent" />

      <div className="relative flex-1 min-w-0 flex items-end gap-3 p-5 sm:px-6">
        <div className="flex-1 min-w-0">
          <span className="text-[13px] text-white/80">
            Today's Melody Artist
          </span>
          <Link
            href={`/artists/${artist.id}`}
            className="block text-4xl sm:text-5xl font-extrabold text-white tracking-tight leading-[1.2] pb-1 truncate"
          >
            {artist.name}
          </Link>
        </div>
        {systemUser && (
          <button
            type="button"
            onClick={toggleFollow}
            disabled={follow.isPending || unfollow.isPending}
            className="shrink-0 mb-2 h-10 px-5 rounded-full border border-white/35 text-sm font-semibold text-white hover:border-white/70 transition-colors disabled:opacity-60 cursor-pointer"
          >
            {isFollowing ? "Following" : "Follow"}
          </button>
        )}
        <button
          type="button"
          onClick={playTop}
          disabled={isStarting}
          aria-label={`Play top songs by ${artist.name}`}
          className="shrink-0 mb-0.5 w-13 h-13 rounded-full bg-white text-background flex items-center justify-center hover:scale-105 active:scale-95 transition-transform disabled:opacity-70 cursor-pointer"
        >
          {isStarting ? (
            <Loader2 size={20} className="animate-spin" />
          ) : (
            <Play size={20} fill="currentColor" className="ml-0.5" />
          )}
        </button>
      </div>
    </section>
  );
}
