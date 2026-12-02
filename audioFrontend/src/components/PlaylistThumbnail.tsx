/** Playlist ka chhota thumbnail (cover / 2x2 / ek image / icon). */
"use client";

import { useQuery } from "@tanstack/react-query";
import { musicApi } from "@/lib/api";
import { getImageUrl } from "@/lib/image-utils";
import { Music } from "lucide-react";

/** PlaylistThumbnail ke props. */
interface PlaylistThumbnailProps {
  /** Playlist object - kam se kam `id`, chahe to `coverImageKey`. */
  playlist: { id: string; coverImageKey?: string; name?: string };
  /** Chaukor ki lambai pixels me. Default 32. */
  size?: number;
  className?: string;
}

/**
 * Playlist ka chaukor thumbnail - wahi cover logic jo
 * my-playlists detail page pe hai:
 *   1. Apna cover (coverImageKey)          → poori cover image
 *   2. 4 ya zyada gaane, cover nahi        → pehle 4 ka 2×2 jod
 *   3. 1–3 gaane, cover nahi               → pehle gaane ki image
 *   4. Khaali playlist, cover nahi         → gehre background pe music icon
 */
export function PlaylistThumbnail({
  playlist,
  size = 32,
  className = "",
}: PlaylistThumbnailProps) {
  // Gaane tabhi lao jab cover na ho - faltu requests nahi.
  const needsSongs = !playlist.coverImageKey;

  const { data: songsResponse } = useQuery({
    queryKey: ["user-playlist-songs-thumb", playlist.id],
    queryFn: () => musicApi.users.getPlaylistSongs(playlist.id),
    enabled: needsSongs,
    staleTime: 5 * 60 * 1000, // 5 minute - sidebar thumbnails kam badalte hain
  });

  const songs: any[] = songsResponse?.data?.data || [];

  /* ── Image ki haalat ─────────────────────────────────────────── */

  // 2x-3x size - Retina screens pe bhi saaf dikhe
  const targetDimension = Math.max(size * 3, 120);
  const mosaicDimension = Math.max(Math.ceil(size * 1.5), 80);

  const coverUrl = getImageUrl(playlist.coverImageKey, {
    width: targetDimension,
    height: targetDimension,
    quality: 90,
    focus: "auto",
    aspectRatio: "1-1",
  });

  const mosaicImages = songs.slice(0, 4).map((song: any) =>
    getImageUrl(song.imageKey || song.coverImageKey, {
      width: mosaicDimension,
      height: mosaicDimension,
      quality: 90,
      aspectRatio: "1-1",
    })
  );

  const showMosaic = !coverUrl && songs.length >= 4;
  const showSingle = !coverUrl && songs.length > 0 && songs.length < 4;
  const firstSong = songs[0];
  const singleImg = showSingle
    ? getImageUrl(firstSong?.imageKey || firstSong?.coverImageKey, {
        width: targetDimension,
        height: targetDimension,
        quality: 90,
        aspectRatio: "1-1",
      })
    : null;

  /* ── Render ──────────────────────────────────────────────────────── */

  const containerStyle = {
    width: size,
    height: size,
    minWidth: size,
    minHeight: size,
  };

  if (coverUrl) {
    return (
      <div
        className={`shrink-0 overflow-hidden rounded-md bg-zinc-800 ${className}`}
        style={containerStyle}
      >
        <img
          src={coverUrl}
          alt={playlist.name ?? "Playlist"}
          className="h-full w-full object-cover"
        />
      </div>
    );
  }

  if (showMosaic) {
    return (
      <div
        className={`shrink-0 overflow-hidden rounded-md bg-zinc-800 ${className}`}
        style={containerStyle}
      >
        <div className="grid h-full w-full grid-cols-2 grid-rows-2">
          {mosaicImages.map((img, i) =>
            img ? (
              <img
                key={i}
                src={img}
                alt=""
                className="h-full w-full object-cover"
              />
            ) : (
              <div
                key={i}
                className="flex h-full w-full items-center justify-center bg-zinc-800"
              >
                <Music size={size / 4} className="text-zinc-600" />
              </div>
            )
          )}
        </div>
      </div>
    );
  }

  if (showSingle && singleImg) {
    return (
      <div
        className={`shrink-0 overflow-hidden rounded-md bg-zinc-800 ${className}`}
        style={containerStyle}
      >
        <img
          src={singleImg}
          alt={playlist.name ?? "Playlist"}
          className="h-full w-full object-cover"
        />
      </div>
    );
  }

  // Khaali / loading fallback
  return (
    <div
      className={`shrink-0 flex items-center justify-center rounded-md bg-zinc-800 ${className}`}
      style={containerStyle}
    >
      <Music size={size / 2.5} className="text-zinc-500" />
    </div>
  );
}
