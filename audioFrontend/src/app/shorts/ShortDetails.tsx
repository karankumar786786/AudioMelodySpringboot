/** Video ke upar, neeche wale hisse me jaankari, Instagram jaisi: kisne daala, gaana, caption, views aur tareekh. */
"use client";

import { Music2 } from "lucide-react";
import { useLayoutEffect, useRef, useState } from "react";
import type { Short } from "@/lib/api";

/** ShortDetails component. Khaali jagah ka click video tak jaata hai (play / pause), sirf button click lete hain. */
export function ShortDetails({
  short,
  onPlaySong,
}: {
  short: Short;
  onPlaySong: () => void;
}) {
  const captionRef = useRef<HTMLParagraphElement>(null);
  const [isExpanded, setIsExpanded] = useState(false);
  const [isCut, setIsCut] = useState(false);

  // Caption 2 line me poora na aaye tabhi "more" dikhao
  useLayoutEffect(() => {
    const el = captionRef.current;
    if (el) setIsCut(el.scrollHeight > el.clientHeight + 1);
  }, []);

  const userName =
    short.owner?.type === "ADMIN" ? null : short.owner?.userName || null;
  const posted = short.publishedAt
    ? new Date(short.publishedAt).toLocaleDateString("en-IN", {
        day: "numeric",
        month: "short",
        year: "numeric",
      })
    : null;
  const views = `${short.viewsCount.toLocaleString("en-IN")} ${short.viewsCount === 1 ? "view" : "views"}`;

  return (
    <div className="pointer-events-none absolute inset-x-0 bottom-0 min-h-64 flex flex-col justify-end gap-2 p-4 pt-20 pr-18 bg-gradient-to-t from-black/85 via-black/50 to-transparent [text-shadow:0_1px_3px_rgb(0_0_0/0.6)]">
      <div className="flex items-center gap-2.5">
        <span className="w-9 h-9 shrink-0 rounded-full bg-black/50 overflow-hidden flex items-center justify-center text-sm font-bold text-white uppercase">
          {userName ? (
            userName.charAt(0)
          ) : (
            // biome-ignore lint/performance/noImgElement: chhota local logo
            <img src="/image.png" alt="" className="w-6 h-6 object-contain" />
          )}
        </span>
        <div className="min-w-0">
          <p className="truncate text-sm font-semibold text-white leading-5">
            {userName ?? "One Melody"}
          </p>
          {short.song && (
            <button
              type="button"
              onClick={onPlaySong}
              aria-label={`Play ${short.song.title} by ${short.song.artistName}`}
              className="pointer-events-auto flex items-center gap-1 max-w-full text-xs text-white/80 hover:text-white transition-colors cursor-pointer"
            >
              <Music2 size={12} className="shrink-0" />
              <span className="truncate">
                {short.song.title} · {short.song.artistName}
              </span>
            </button>
          )}
        </div>
      </div>

      {short.caption && (
        <div className="text-sm text-white leading-5">
          <p
            ref={captionRef}
            className={`whitespace-pre-line break-words ${isExpanded ? "pointer-events-auto max-h-60 overflow-y-auto no-scrollbar" : "line-clamp-2"}`}
          >
            {short.caption}
          </p>
          {isCut && (
            <button
              type="button"
              onClick={() => setIsExpanded((open) => !open)}
              className="pointer-events-auto text-white/70 hover:text-white cursor-pointer"
            >
              {isExpanded ? "less" : "more"}
            </button>
          )}
        </div>
      )}

      <p className="text-xs text-white/70">
        {posted ? `${views} · ${posted}` : views}
      </p>
    </div>
  );
}
