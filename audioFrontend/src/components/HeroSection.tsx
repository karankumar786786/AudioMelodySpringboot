/** Home ka bada hero carousel (video / image, title, play). */
import React from "react";
import Link from "next/link";
import { motion, AnimatePresence } from "framer-motion";
import { Disc, Play } from "lucide-react";
import { type Song } from "../lib/api";
import { playerActions, playerStore } from "../store/player.store";
import { mapToPlayerSong, formatDuration } from "../lib/player-utils";
import { getImageUrl, getVideoUrl } from "../lib/image-utils";
import { PlayerTooltip } from "./player/PlayerTooltip";
import { BorderBeam } from "@/components/ui/border-beam";
import { Particles } from "@/components/ui/particles";
import { Badge } from "@/components/ui/badge";
import { ShimmerButton } from "@/components/ui/shimmer-button";

/** HeroSection ke props. */
interface HeroSectionProps {
  songs: Song[];
  index: number;
  setIndex: (idx: number) => void;
  isLoading: boolean;
}

/** HeroSection component (kaam upar file header me). */
export function HeroSection({
  songs,
  index,
  setIndex,
  isLoading,
}: HeroSectionProps) {
  const currentSong = songs[index] || songs[0];

  if (isLoading || !currentSong) {
    return (
      <div className="w-full h-83.75 md:h-93.75 rounded-2xl bg-zinc-900/60 border border-[#282828] overflow-hidden relative flex flex-col justify-end p-7 md:p-9 animate-pulse select-none">
        <div className="space-y-3 max-w-lg mb-2">
          <div className="h-4 w-28 bg-zinc-800/80 rounded-full" />
          <div className="h-10 w-3/4 bg-zinc-800/80 rounded-xl" />
          <div className="h-4 w-1/3 bg-zinc-800/80 rounded-md" />
          <div className="flex items-center gap-3 pt-1">
            <div className="h-3 w-12 bg-zinc-800/80 rounded" />
            <div className="h-3 w-12 bg-zinc-800/80 rounded" />
            <div className="h-3 w-24 bg-zinc-800/80 rounded" />
          </div>
        </div>
      </div>
    );
  }

  const videoKey = currentSong.videoKey;
  const isVideoSong = Boolean(videoKey);
  const videoUrl = videoKey ? getVideoUrl(videoKey) : undefined;

  const bgImageUrl = currentSong.imageKey
    ? getImageUrl(currentSong.imageKey, {
        width: 1920,
        height: 900,
        aspectRatio: "16-9",
        focus: "auto",
        crop: "at_least",
        quality: 100,
        format: "auto",
      })
    : undefined;

  return (
    <section
      onClick={() => playerActions.playWithRadio(mapToPlayerSong(currentSong))}
      className="relative w-full h-83.75 md:h-93.75 rounded-2xl overflow-hidden group bg-zinc-900 border border-white/10 shadow-2xl cursor-pointer hover:border-white/20 transition-all select-none"
    >
      <BorderBeam size={120} duration={10} colorFrom="#ffffff" colorTo="#a1a1aa" />

      {/* ─── Video ya badi background image ─── */}
      <div className="absolute inset-0 z-0">
        <AnimatePresence mode="wait">
          {isVideoSong && videoUrl ? (
            <motion.video
              key={`video-${currentSong.id}-${videoKey}`}
              src={videoUrl}
              autoPlay
              loop
              muted
              playsInline
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              transition={{ duration: 0.4 }}
              className="absolute inset-0 w-full h-full object-cover group-hover:scale-105 transition-transform duration-500"
              style={{ filter: "brightness(0.9) saturate(1.0) contrast(1.0)" }}
            />
          ) : bgImageUrl ? (
            <motion.img
              key={currentSong.id}
              src={bgImageUrl}
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              transition={{ duration: 0.4 }}
              className="absolute inset-0 w-full h-full object-cover object-[70%_center] group-hover:scale-105 transition-transform duration-500"
              style={{ filter: "brightness(0.9) saturate(1.0) contrast(1.0)" }}
              alt={currentSong.title}
            />
          ) : null}
        </AnimatePresence>

        {/* Tairte kan (sundarta ke liye) */}
        {!isVideoSong && (
          <Particles
            quantity={35}
            color="#ffffff"
            className="absolute inset-0 z-2 opacity-40 pointer-events-none"
          />
        )}

        {/* Bottom scrim */}
        <div className="absolute bottom-0 left-0 right-0 h-[65%] bg-linear-to-t from-black/95 via-black/55 to-transparent z-1" />
      </div>

      {/* ─── Content ─── */}
      <div className="relative z-10 h-full w-full flex flex-col justify-end gap-3 p-7 md:p-9">
        {/* Title, artist aur info */}
        <div className="max-w-xl md:max-w-2xl space-y-1.5 mb-2">
          <motion.h1
            key={`title-${currentSong.id}`}
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            transition={{ duration: 0.25 }}
            className="text-3xl md:text-5xl font-black text-white tracking-tight leading-tight line-clamp-2"
          >
            {currentSong.title}
          </motion.h1>

          <motion.p
            key={`artist-${currentSong.id}`}
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            transition={{ duration: 0.25, delay: 0.03 }}
            className="text-sm md:text-base text-zinc-200 font-semibold"
          >
            by{" "}
            <span className="text-white font-bold hover:underline">
              {currentSong.artistName}
            </span>
          </motion.p>

          <div className="flex items-center flex-wrap gap-2.5 sm:gap-3 text-xs text-zinc-300 font-semibold">
            <span>{formatDuration(currentSong.duration)}</span>
            <span className="w-1 h-1 rounded-full bg-zinc-400" />
            <span>{currentSong.language || "Hindi"}</span>
            {currentSong.genre && (
              <>
                <span className="w-1 h-1 rounded-full bg-zinc-400" />
                <Badge variant="secondary" className="border-white/10 text-white font-medium">
                  {currentSong.genre}
                </Badge>
              </>
            )}
            {currentSong.album && (
              <>
                <span className="w-1 h-1 rounded-full bg-zinc-400" />
                <Link
                  href={`/albums/${encodeURIComponent(currentSong.album)}`}
                  className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full bg-white/10 hover:bg-white/20 text-zinc-200 hover:text-white text-[11px] font-medium border border-white/10 max-w-45 transition-colors cursor-pointer"
                  title={`View Album: ${currentSong.album}`}
                  onClick={(e) => e.stopPropagation()}
                >
                  <Disc size={11} className="text-zinc-400 shrink-0" />
                  <span className="truncate">{currentSong.album}</span>
                </Link>
              </>
            )}
            <span className="w-1 h-1 rounded-full bg-zinc-400" />
            <Badge variant="primary" className="font-bold">
              {isVideoSong ? "Music Video" : "Lossless Audio"}
            </Badge>
          </div>

          {/* Buttons: poora video / play */}
          {currentSong.fullVideoKey ? (
            <PlayerTooltip content="Watch Full Video" shortcut="V">
              <div className="pt-2">
                <ShimmerButton
                  shimmerColor="#ffffff"
                  background="rgba(30, 215, 96, 0.25)"
                  onClick={(e) => {
                    e.stopPropagation();
                    if (playerStore.state.currentSong?.id !== currentSong.id) {
                      playerActions.playWithRadio(mapToPlayerSong(currentSong));
                    }
                    playerActions.openFullVideo();
                  }}
                  className="px-4 py-2 text-xs font-bold gap-2 text-white border-primary/40 shadow-primary/20"
                >
                  <svg className="w-3.5 h-3.5" fill="currentColor" viewBox="0 0 20 20">
                    <path d="M6.3 2.841A1.5 1.5 0 004 4.11V15.89a1.5 1.5 0 002.3 1.269l9.344-5.89a1.5 1.5 0 000-2.538L6.3 2.84z" />
                  </svg>
                  <span>Watch Full Video</span>
                </ShimmerButton>
              </div>
            </PlayerTooltip>
          ) : (
            <div className="pt-2">
              <ShimmerButton
                shimmerColor="#ffffff"
                background="rgba(30, 215, 96, 0.25)"
                onClick={(e) => {
                  e.stopPropagation();
                  playerActions.playWithRadio(mapToPlayerSong(currentSong));
                }}
                className="px-4 py-2 text-xs font-bold gap-2 text-white border-primary/40 shadow-primary/20"
              >
                <Play size={13} fill="currentColor" />
                <span>Play Now</span>
              </ShimmerButton>
            </div>
          )}
        </div>

        {/* Neeche: carousel progress */}
        {songs.length > 1 && (
          <div className="flex items-center justify-end z-20">
            <div className="flex items-center gap-2">
              {songs.map((_, i) => (
                <button
                  key={i}
                  onClick={(e) => {
                    e.stopPropagation();
                    setIndex(i);
                  }}
                  className="h-1.5 rounded-full cursor-pointer relative overflow-hidden transition-all duration-300 bg-white/30 hover:bg-white/50"
                  style={{
                    width: i === index ? "28px" : "8px",
                  }}
                  title={`Track ${i + 1}`}
                >
                  {i === index && (
                    <motion.div
                      key={`progress-${currentSong.id}`}
                      initial={{ left: "-100%" }}
                      animate={{ left: "0%" }}
                      transition={{ duration: 12, ease: "linear" }}
                      className="absolute top-0 bottom-0 left-0 right-0 bg-primary rounded-full"
                    />
                  )}
                </button>
              ))}
            </div>
          </div>
        )}
      </div>
    </section>
  );
}