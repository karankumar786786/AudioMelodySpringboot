/** Home: gaano ki shelf (Jump back in, Made for you). */
"use client";

import { SongCard } from "@/components/SongCard";
import type { Song } from "@/lib/api/types";
import { HomeShelf } from "./HomeShelf";

/** Ek card ki chaudai: chhoti screen pe 2, badi pe 5-6 ek line me. */
export const SHELF_CARD_WIDTH =
  "flex-none snap-start w-[calc(50%-6px)] sm:w-[calc(33.333%-8px)] lg:w-[calc(25%-9px)] xl:w-[calc(20%-10px)] 2xl:w-[calc(16.666%-10px)]";

/** SongShelf component; gaane na hon to kuch nahi. */
export function SongShelf({
  title,
  href,
  songs,
}: {
  title: string;
  href?: string;
  songs: Song[];
}) {
  if (songs.length === 0) return null;
  return (
    <HomeShelf title={title} href={href}>
      {songs.map((song) => (
        <SongCard key={song.id} song={song} className={SHELF_CARD_WIDTH} />
      ))}
    </HomeShelf>
  );
}
