/** Home: Shorts ki line. Card dabao to Shorts page usi clip se khulta hai. */
"use client";

import { useInfiniteQuery } from "@tanstack/react-query";
import { Clapperboard } from "lucide-react";
import Link from "next/link";
import { type Short, shortsFeedQuery } from "@/lib/api";
import { getImageUrl } from "@/lib/image-utils";
import { getMediaUrl } from "@/lib/player-utils";
import { HomeShelf } from "./HomeShelf";
import { SHELF_CARD_WIDTH } from "./SongShelf";

/** Ek short ka lamba card: thumbnail, aur neeche gaana (na ho to caption). */
function ShortCard({ short }: { short: Short }) {
  const poster =
    getMediaUrl(short.thumbnailKey) ||
    getImageUrl(short.song?.imageKey, { width: 400 });
  const title = short.song?.title || short.caption || "Short";
  const subtitle =
    short.song?.artistName || short.owner?.userName || "One Melody";

  return (
    <Link
      href={`/shorts?start=${encodeURIComponent(short.id)}`}
      aria-label={`Watch short: ${title}`}
      className={`group relative aspect-[3/5] rounded-xl overflow-hidden bg-zinc-800 ${SHELF_CARD_WIDTH}`}
    >
      {poster && (
        // biome-ignore lint/performance/noImgElement: baaki cards jaisa seedha CDN image
        <img
          src={poster}
          alt=""
          loading="lazy"
          className="absolute inset-0 w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
        />
      )}
      <div className="absolute inset-0 bg-gradient-to-b from-background/35 via-transparent via-45% to-background/90" />
      <Clapperboard size={17} className="absolute top-3 left-3 text-white" />
      <div className="absolute inset-x-3 bottom-3">
        <p className="truncate text-sm font-semibold text-white">{title}</p>
        <p className="truncate text-xs text-white/75">{subtitle}</p>
      </div>
    </Link>
  );
}

/** ShortsSection component; feed khaali ya fail ho to poori line chhup jaati hai. */
export function ShortsSection() {
  const { data } = useInfiniteQuery(shortsFeedQuery);
  const shorts = data?.pages[0]?.items ?? [];
  if (shorts.length === 0) return null;

  return (
    <HomeShelf title="Shorts for you" href="/shorts">
      {shorts.map((short) => (
        <ShortCard key={short.id} short={short} />
      ))}
    </HomeShelf>
  );
}
