/** Home: featured playlists. */
"use client";

import { PlaylistCard } from "@/components/PlaylistCard";
import type { Playlist } from "@/lib/api/types";
import { HomeShelf } from "./HomeShelf";

/** FeaturedPlaylistsSection component; load ho chuka aur khaali ho to kuch nahi. */
export function FeaturedPlaylistsSection({
  isLoading,
  playlists,
}: {
  isLoading: boolean;
  playlists: Playlist[];
}) {
  if (!isLoading && playlists.length === 0) return null;
  return (
    <HomeShelf title="Featured playlists" href="/playlists">
      {isLoading
        ? [1, 2, 3, 4, 5, 6].map((i) => (
            <div key={i} className="flex-none w-37.5 sm:w-45 space-y-3">
              <div className="aspect-square rounded-xl bg-zinc-900 animate-pulse" />
              <div className="h-3 w-1/2 bg-zinc-900 rounded animate-pulse" />
            </div>
          ))
        : playlists.map((playlist) => (
            <PlaylistCard key={playlist.id} playlist={playlist} />
          ))}
    </HomeShelf>
  );
}
