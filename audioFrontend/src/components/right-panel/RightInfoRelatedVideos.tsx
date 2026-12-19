/** Right panel: milte-julte music videos. */
"use client";

import React, { type RefObject } from "react";
import { ChevronLeft, ChevronRight } from "lucide-react";
import type { Song } from "@/lib/api";
import { VideoCard } from "@/components/video-card";

/** RightInfoRelatedVideos ke props. */
interface RightInfoRelatedVideosProps {
  videos?: Song[];
  isLoading: boolean;
  scrollVideos: (distance: number) => void;
  relatedVideosRef: RefObject<HTMLDivElement | null>;
}

/** RightInfoRelatedVideos component. */
export function RightInfoRelatedVideos({
  videos = [],
  isLoading,
  scrollVideos,
  relatedVideosRef,
}: RightInfoRelatedVideosProps) {
  if (!isLoading && videos.length === 0) return null;

  return (
    <section className="bg-background rounded-2xl px-1.5 shadow-xl">
      <div className="flex items-center justify-between pb-2 px-1 gap-2">
        <div className="flex items-center gap-2 min-w-0">
          <h3 className="text-sm font-bold text-white tracking-tight shrink-0">
            Similar Videos
          </h3>
        </div>
        {videos.length > 0 && (
          <div className="flex items-center gap-1 shrink-0">
            <button
              onClick={() => scrollVideos(-200)}
              type="button"
              aria-label="Scroll videos left"
              className="w-6 h-6 rounded-full bg-zinc-900/90 hover:bg-zinc-800 border border-white/10 flex items-center justify-center text-zinc-400 hover:text-white transition-all active:scale-95 shadow-sm cursor-pointer"
            >
              <ChevronLeft size={13} />
            </button>
            <button
              onClick={() => scrollVideos(200)}
              type="button"
              aria-label="Scroll videos right"
              className="w-6 h-6 rounded-full bg-zinc-900/90 hover:bg-zinc-800 border border-white/10 flex items-center justify-center text-zinc-400 hover:text-white transition-all active:scale-95 shadow-sm cursor-pointer"
            >
              <ChevronRight size={13} />
            </button>
          </div>
        )}
      </div>

      {isLoading ? (
        <div className="flex gap-2 overflow-hidden pb-1">
          {[1, 2].map((i) => (
            <div
              key={i}
              className="shrink-0 w-44 space-y-1.5 animate-pulse p-2 bg-zinc-950 rounded-xl border border-white/10"
            >
              <div className="w-full aspect-video bg-zinc-900 rounded-lg" />
              <div className="h-3 w-3/4 bg-zinc-800 rounded" />
              <div className="h-2.5 w-1/2 bg-zinc-800/60 rounded" />
            </div>
          ))}
        </div>
      ) : (
        <div
          ref={relatedVideosRef}
          className="flex gap-2.5 overflow-x-auto no-scrollbar pb-1 scroll-smooth"
        >
          {videos.map((video: Song) => (
            <VideoCard
              key={`related-video-${video.id}`}
              song={video}
              className="shrink-0 w-48 p-2"
            />
          ))}
        </div>
      )}
    </section>
  );
}
