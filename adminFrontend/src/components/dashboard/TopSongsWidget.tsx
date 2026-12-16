/** Dashboard: sabse zyada stream hue gaane, streams ke bar ke saath (redesign "Most streamed"). */
"use client";

import { TrendingUp } from "lucide-react";
import { SkeletonCard } from "@/components/SkeletonCard";
import type { TopSong } from "@/lib/api";
import { getImageUrl } from "@/lib/image-utils";

/** TopSongsWidget ke props. */
interface TopSongsWidgetProps {
  songs: TopSong[] | undefined;
  loading: boolean;
}

/** TopSongsWidget component (kaam upar file header me). */
export function TopSongsWidget({ songs, loading }: TopSongsWidgetProps) {
  const max = Math.max(1, ...(songs ?? []).map((s) => s.streams || 0));

  return (
    <div className="bg-card rounded-2xl border border-white/8 p-6 shadow-sm">
      <div className="flex items-center gap-3 mb-5 pb-4 border-b border-white/6">
        <div className="p-2 rounded-xl bg-background border border-white/10">
          <TrendingUp className="w-5 h-5 text-lavender" />
        </div>
        <div>
          <h2 className="text-base font-bold text-white">Most streamed</h2>
          <p className="text-xs text-zinc-400">
            All-time plays across the catalog
          </p>
        </div>
      </div>

      {loading ? (
        <SkeletonCard variant="activity" count={5} />
      ) : !songs || songs.length === 0 ? (
        <p className="py-10 text-center text-sm text-zinc-500">
          No streams recorded yet.
        </p>
      ) : (
        <ol className="space-y-3.5">
          {songs.map((song, i) => {
            const cover = getImageUrl(song.imageKey, { width: 80, height: 80 });
            const pct = Math.max(
              2,
              Math.round(((song.streams || 0) / max) * 100),
            );
            return (
              <li key={song.id} className="flex items-center gap-3">
                <span className="w-9 h-9 shrink-0 rounded-md overflow-hidden bg-surface-2">
                  {cover ? (
                    <img
                      src={cover}
                      alt=""
                      className="w-full h-full object-cover"
                    />
                  ) : null}
                </span>
                <div className="flex-1 min-w-0 space-y-1.5">
                  <div className="flex items-center gap-2">
                    <span className="flex-1 truncate text-sm text-white">
                      {song.title}
                    </span>
                    <span className="font-mono text-xs text-zinc-400">
                      {(song.streams || 0).toLocaleString("en-IN")}
                    </span>
                  </div>
                  <div className="h-1.5 rounded-full bg-surface-3 overflow-hidden">
                    <div
                      className={`h-full rounded-full ${i === 0 ? "bg-white" : "bg-lavender"}`}
                      style={{ width: `${pct}%` }}
                    />
                  </div>
                </div>
              </li>
            );
          })}
        </ol>
      )}
    </div>
  );
}
