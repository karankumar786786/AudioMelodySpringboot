/** Home: top artists. */
"use client";

import { ArtistCard } from "@/components/ArtistCard";
import type { Artist } from "@/lib/api/types";
import { HomeShelf } from "./HomeShelf";

/** TopArtistsSection component; load ho chuka aur khaali ho to kuch nahi. */
export function TopArtistsSection({
  isLoading,
  artists,
}: {
  isLoading: boolean;
  artists: Artist[];
}) {
  if (!isLoading && artists.length === 0) return null;
  return (
    <HomeShelf title="Artists you love" href="/artists">
      {isLoading
        ? [1, 2, 3, 4, 5, 6].map((i) => (
            <div key={i} className="flex-none w-28.75 sm:w-31 p-2 space-y-2">
              <div className="aspect-square rounded-full bg-zinc-900 animate-pulse" />
              <div className="h-3 w-3/4 bg-zinc-900 rounded mx-auto animate-pulse" />
            </div>
          ))
        : artists.map((artist) => (
            <ArtistCard
              key={artist.id}
              artist={artist}
              className="flex-none w-28.75 sm:w-31 snap-start"
            />
          ))}
    </HomeShelf>
  );
}
