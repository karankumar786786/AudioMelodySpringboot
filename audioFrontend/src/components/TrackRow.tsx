/** Gaano ki list ki ek line: number, cover, naam / artist, album, time (design/web dekho). */
"use client";

import { Play } from "lucide-react";
import type { Song } from "@/lib/api";
import { getImageUrl } from "@/lib/image-utils";
import { formatDuration, playSong } from "@/lib/play-song";
import { useAppSelector } from "@/store/hooks";

/** TrackRow ke props. */
interface TrackRowProps {
  song: Song;
  /** Bayein taraf ka number (1, 2, 3...). Na do to number column chhupa. */
  index?: number;
  /** Album ki jagah kuch aur dikhana ho (jaise "58,423 plays"). */
  detail?: string | null;
  /** Album / detail column dikhana hai? */
  showDetail?: boolean;
  /** Dahini taraf time se pehle extra cheez (jaise like ka icon). */
  trailing?: React.ReactNode;
  /** Click pe kya ho - default: gaana bajao. */
  onPlay?: (song: Song) => void;
}

/** TrackRow component (kaam upar file header me). */
export function TrackRow({
  song,
  index,
  detail,
  showDetail = true,
  trailing,
  onPlay,
}: TrackRowProps) {
  const currentSongId = useAppSelector((s) => s.player.currentSong?.id);
  const isActive = currentSongId === song.id;
  const cover = getImageUrl(song.imageKey, {
    width: 96,
    height: 96,
    quality: 80,
    aspectRatio: "1-1",
  });

  const handlePlay = () => {
    if (onPlay) onPlay(song);
    else void playSong(song);
  };

  return (
    <button
      type="button"
      onClick={handlePlay}
      className={`group w-full flex items-center gap-3.5 px-3 py-2 rounded-xl text-left transition-colors ${
        isActive ? "bg-secondary" : "hover:bg-muted"
      }`}
    >
      {index !== undefined && (
        <span className="w-6 shrink-0 text-center font-mono text-xs text-zinc-500">
          <span className="group-hover:hidden">{index}</span>
          <Play
            size={14}
            className="hidden group-hover:inline text-white"
            fill="currentColor"
          />
        </span>
      )}
      <span className="w-10 h-10 shrink-0 rounded-lg overflow-hidden bg-zinc-800">
        {cover ? (
          <img
            src={cover}
            alt=""
            className="w-full h-full object-cover"
            loading="lazy"
          />
        ) : null}
      </span>
      <span className="flex-1 min-w-0">
        <span
          className={`block truncate text-[15px] font-medium ${isActive ? "text-white font-semibold" : "text-white"}`}
        >
          {song.title}
        </span>
        <span className="block truncate text-[13px] text-zinc-400">
          {song.artistName}
        </span>
      </span>
      {showDetail && (
        <span className="hidden md:block w-40 shrink-0 truncate text-[13px] text-zinc-400">
          {detail ?? song.album ?? ""}
        </span>
      )}
      {trailing}
      <span className="w-12 shrink-0 text-right font-mono text-xs text-zinc-500">
        {formatDuration(song.duration)}
      </span>
    </button>
  );
}
