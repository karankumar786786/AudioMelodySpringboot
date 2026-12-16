/** Home ki quick picks grid (Liked Songs + haal ke gaane). */
"use client";

import { motion } from "framer-motion";
import {
  CornerDownRight,
  Heart,
  ListPlus,
  Loader2,
  Pause,
  Play,
  Radio,
} from "lucide-react";
import { useRouter } from "next/navigation";
import type React from "react";
import { toast } from "sonner";
import {
  ContextMenu,
  ContextMenuContent,
  ContextMenuItem,
  ContextMenuSeparator,
  ContextMenuTrigger,
} from "@/components/ui/context-menu";
import { Skeleton } from "@/components/ui/skeleton";
import { useAppSelector } from "@/store/hooks";
import { musicApi, type Song } from "../lib/api";
import { getImageUrl } from "../lib/image-utils";
import {
  formatStreamCount,
  mapListToPlayerSongs,
  mapToPlayerSong,
} from "../lib/player-utils";
import { previewPlayer } from "../lib/preview-player";
import { playerActions } from "../store/player.store";

/** QuickPicksGrid ke props. */
interface QuickPicksGridProps {
  songs: Song[];
  isLoading?: boolean;
  favouritesCount?: number;
  onLikedSongsClick?: () => void;
}

/** QuickPicksGrid component (kaam upar file header me). */
export function QuickPicksGrid({
  songs,
  isLoading = false,
  favouritesCount,
  onLikedSongsClick,
}: QuickPicksGridProps) {
  const router = useRouter();
  const currentSong = useAppSelector((s) => s.player.currentSong);
  const isPlaying = useAppSelector((s) => s.player.isPlaying);
  const isAudioLoading = useAppSelector((s) => s.player.isLoading);
  const previewState = useAppSelector((s) => s.preview);

  if (isLoading) {
    return (
      <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-2 sm:gap-2.5">
        {[1, 2, 3, 4, 5, 6].map((i) => (
          <div
            key={i}
            className="h-11 sm:h-12 rounded-lg bg-zinc-900/80 border border-white/5 flex items-center gap-2.5 overflow-hidden"
          >
            <Skeleton className="w-11 sm:w-12 h-full rounded-none shrink-0" />
            <div className="flex-1 space-y-1.5 pr-3">
              <Skeleton className="h-3 w-3/5" />
              <Skeleton className="h-2 w-2/5" />
            </div>
          </div>
        ))}
      </div>
    );
  }

  const hasLikedTile = favouritesCount !== undefined;
  // Liked Songs tile ho to 5 gaane, warna 6
  const displaySongs = songs.slice(0, hasLikedTile ? 5 : 6);

  if (displaySongs.length === 0 && !hasLikedTile) {
    return null;
  }

  /** Liked Songs tile: liked page kholo. */
  const handleLikedTileClick = () => {
    previewPlayer.stopPreview(true);
    if (onLikedSongsClick) {
      onLikedSongsClick();
    } else {
      router.push("/my-playlists/favourites");
    }
  };

  /** Liked Songs seedha bajao. */
  const handleLikedPlayClick = async (e?: React.MouseEvent) => {
    e?.stopPropagation();
    previewPlayer.stopPreview(true);
    try {
      const res = await musicApi.users.getFavourites(1, 50);
      const favSongs = res?.data?.data || [];
      if (favSongs.length > 0) {
        playerActions.playAll(mapListToPlayerSongs(favSongs));
        return;
      }
    } catch {}
    router.push("/my-playlists/favourites");
  };

  return (
    <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-2 sm:gap-2.5 select-none">
      {/* Liked Songs tile */}
      {hasLikedTile && (
        <motion.div
          initial={{ opacity: 0, y: 8 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.25 }}
          onClick={handleLikedTileClick}
          className="group relative flex items-center h-11 sm:h-12 rounded-lg overflow-hidden transition-all duration-200 cursor-pointer border bg-white/6 hover:bg-white/12 border-white/5 hover:border-white/10 select-none"
        >
          {/* Left cover gradient */}
          <div className="w-11 sm:w-12 h-11 sm:h-12 shrink-0 relative bg-linear-to-br from-[#450af5] to-[#8e8ee5] flex items-center justify-center shadow-inner">
            <Heart className="w-5 h-5 text-white fill-white drop-shadow-sm" />
          </div>

          {/* Info */}
          <div className="flex-1 min-w-0 px-2.5 py-0.5 flex flex-col justify-center">
            <p className="text-xs sm:text-[13px] font-bold text-zinc-100 group-hover:text-white truncate leading-tight">
              Liked Songs
            </p>
            <p className="text-[10.5px] sm:text-[11px] text-zinc-400 truncate mt-0.5 font-medium">
              {favouritesCount > 0 ? `${favouritesCount} songs` : "Playlist"}
            </p>
          </div>

          {/* Hover pe play button */}
          <div className="pr-2.5 pl-1 shrink-0 flex items-center justify-center">
            <button
              type="button"
              onClick={handleLikedPlayClick}
              aria-label="Play Liked Songs"
              className="w-8 h-8 flex items-center justify-center rounded-full bg-white text-black shadow-md opacity-0 translate-y-1 group-hover:opacity-100 group-hover:translate-y-0 transition-all duration-200 hover:scale-105 cursor-pointer"
            >
              <Play className="w-4 h-4 fill-current ml-0.5 text-black" />
            </button>
          </div>
        </motion.div>
      )}

      {displaySongs.map((song, index) => {
        const isCurrent = currentSong?.id === song.id;
        const isCurrentActive = isCurrent && isPlaying;

        // Is gaane ki preview haalat
        const isPreviewTarget = previewState.songId === song.id;
        const isCountingDown =
          isPreviewTarget && previewState.status === "countdown";
        const isPreviewLoading =
          isPreviewTarget && previewState.status === "loading";
        const isPreviewPlaying =
          isPreviewTarget && previewState.status === "playing";

        const showPlayButton =
          isCurrentActive ||
          isPreviewPlaying ||
          isCountingDown ||
          isPreviewLoading;

        const rawImageKey = song.imageKey || (song as any).coverImageKey;
        const imageUrl = rawImageKey
          ? getImageUrl(rawImageKey, {
              width: 160,
              height: 160,
              focus: "auto",
              aspectRatio: "1-1",
            })
          : (song as any).posterUrl || "";

        const handlePlayClick = async (e?: React.MouseEvent) => {
          e?.stopPropagation();
          previewPlayer.stopPreview(true);
          if (isCurrent) {
            playerActions.setIsPlaying(!isPlaying);
          } else {
            let songToPlay = song;
            if (!song.songKey && song.id) {
              try {
                const res = await musicApi.songs.getById(song.id);
                if (res?.data) {
                  songToPlay = { ...song, ...res.data };
                }
              } catch (err) {
                console.warn(
                  "Failed to load song details from DB for quick pick:",
                  err,
                );
              }
            }
            playerActions.playWithRadio(mapToPlayerSong(songToPlay));
          }
        };

        const handleCardClick = async () => {
          previewPlayer.stopPreview(true);
          if (isCurrent) {
            playerActions.setIsPlaying(!isPlaying);
          } else {
            let songToPlay = song;
            if (!song.songKey && song.id) {
              try {
                const res = await musicApi.songs.getById(song.id);
                if (res?.data) {
                  songToPlay = { ...song, ...res.data };
                }
              } catch (err) {
                console.warn(
                  "Failed to load song details from DB for quick pick:",
                  err,
                );
              }
            }
            playerActions.playWithRadio(mapToPlayerSong(songToPlay));
          }
        };

        const handlePlayMouseEnter = () => {
          if (!isCurrent || !isPlaying) {
            previewPlayer.startHoverCountdown(song);
          }
        };

        const handlePlayMouseLeave = () => {
          previewPlayer.stopPreview();
        };

        const handlePlayNext = (e?: React.MouseEvent) => {
          e?.stopPropagation();
          playerActions.playNext(mapToPlayerSong(song));
          toast.success("Playing next", {
            description: `"${song.title}" will play next.`,
          });
        };

        const handleStartRadio = (e?: React.MouseEvent) => {
          e?.stopPropagation();
          previewPlayer.stopPreview(true);
          playerActions.playWithRadio(mapToPlayerSong(song));
          toast.success("Playing Song Radio", {
            description: `Starting infinite radio for "${song.title}"...`,
          });
        };

        const handleAddToQueue = (e?: React.MouseEvent) => {
          e?.stopPropagation();
          playerActions.enqueue([mapToPlayerSong(song)]);
          toast.success("Added to queue", {
            description: `"${song.title}" added to queue.`,
          });
        };

        return (
          <ContextMenu key={`quick-pick-${song.id}-${index}`}>
            <ContextMenuTrigger asChild>
              <motion.div
                initial={{ opacity: 0, y: 8 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.25, delay: index * 0.03 }}
                onClick={handleCardClick}
                className={`group relative flex items-center h-11 sm:h-12 rounded-lg overflow-hidden transition-all duration-200 cursor-pointer border ${
                  isCurrent || isPreviewPlaying
                    ? "bg-white/15 border-white/25 shadow-md"
                    : "bg-white/6 hover:bg-white/12 border-white/5 hover:border-white/10"
                }`}
              >
                {/* Left cover artwork */}
                <div className="w-11 sm:w-12 h-11 sm:h-12 shrink-0 relative bg-zinc-800 overflow-hidden">
                  {imageUrl ? (
                    <img
                      src={imageUrl}
                      alt={song.title}
                      className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
                      loading="lazy"
                    />
                  ) : (
                    <div className="w-full h-full flex items-center justify-center bg-zinc-850 text-zinc-500 text-xs font-semibold">
                      ♪
                    </div>
                  )}

                  {/* Gaana / preview baj raha ho to thumbnail pe chhota equalizer */}
                  {(isCurrentActive || isPreviewPlaying) && (
                    <div className="absolute inset-0 bg-black/45 flex items-center justify-center gap-0.5 z-10">
                      <span className="w-0.5 h-2 bg-white rounded-full animate-bounce [animation-delay:-0.3s]" />
                      <span className="w-0.5 h-3 bg-white rounded-full animate-bounce [animation-delay:-0.15s]" />
                      <span className="w-0.5 h-2 bg-white rounded-full animate-bounce" />
                    </div>
                  )}
                </div>

                {/* Song Info */}
                <div className="flex-1 min-w-0 px-2.5 py-0.5 flex flex-col justify-center">
                  <div className="flex items-center gap-1.5 min-w-0">
                    <p
                      className={`text-xs sm:text-[13px] font-bold truncate leading-tight transition-colors ${
                        isCurrent || isPreviewPlaying
                          ? "text-white"
                          : "text-zinc-100 group-hover:text-white"
                      }`}
                    >
                      {song.title}
                    </p>
                    {isPreviewPlaying && (
                      <span className="shrink-0 text-[8.5px] uppercase tracking-wider font-extrabold px-1 py-0.5 rounded bg-white text-black leading-none">
                        Preview
                      </span>
                    )}
                  </div>
                  <p
                    className="text-[10.5px] sm:text-[11px] text-zinc-400 truncate mt-0.5 font-medium flex items-center gap-1.5"
                    title={[
                      song.artistName || "Unknown Artist",
                      song.album,
                      song.genre,
                    ]
                      .filter(Boolean)
                      .join(" • ")}
                  >
                    <span className="truncate">
                      {song.artistName || "Unknown Artist"}
                    </span>
                    <span className="text-zinc-600 shrink-0">•</span>
                    <span className="text-white font-mono text-[10px] shrink-0 font-semibold drop-shadow-[0_0_6px_rgba(255,255,255,0.45)]">
                      {formatStreamCount(song.totalStreams)}
                    </span>
                    {song.album && (
                      <span className="text-zinc-500 font-normal truncate hidden sm:inline">
                        {" "}
                        • {song.album}
                      </span>
                    )}
                  </p>
                </div>

                {/* Tairta play / pause button (hover preview ke saath) */}
                <div className="pr-2.5 pl-1 shrink-0 flex items-center justify-center">
                  <div
                    className={`relative w-8 h-8 flex items-center justify-center transition-all duration-200 ${
                      showPlayButton
                        ? "opacity-100 scale-100 translate-y-0"
                        : "opacity-0 translate-y-1 group-hover:opacity-100 group-hover:translate-y-0 group-focus-within:opacity-100 group-focus-within:translate-y-0"
                    }`}
                  >
                    {/* Preview shuru hone se pehle gol countdown ring */}
                    {isCountingDown && (
                      <svg
                        className="absolute -top-1 -left-1 w-10 h-10 -rotate-90 pointer-events-none z-20"
                        viewBox="0 0 40 40"
                        aria-hidden="true"
                      >
                        <circle
                          cx="20"
                          cy="20"
                          r="17"
                          fill="none"
                          stroke="rgba(255, 255, 255, 0.2)"
                          strokeWidth="2"
                        />
                        <motion.circle
                          cx="20"
                          cy="20"
                          r="17"
                          fill="none"
                          stroke="#ffffff"
                          strokeWidth="2"
                          strokeDasharray={107}
                          initial={{ strokeDashoffset: 107 }}
                          animate={{ strokeDashoffset: 0 }}
                          transition={{ duration: 1, ease: "linear" }}
                          strokeLinecap="round"
                        />
                      </svg>
                    )}

                    {/* Preview chal raha ho to progress ring aur dhadkan */}
                    {isPreviewPlaying && (
                      <>
                        <span className="absolute -inset-0.5 rounded-full border border-white animate-ping opacity-50 pointer-events-none" />
                        <motion.span
                          className="absolute -inset-1.5 rounded-full border border-white/40 pointer-events-none"
                          animate={{
                            scale: [1, 1.15, 1],
                            opacity: [0.6, 0, 0.6],
                          }}
                          transition={{
                            duration: 1.2,
                            repeat: Infinity,
                            ease: "easeInOut",
                          }}
                        />
                        <svg
                          className="absolute -top-1 -left-1 w-10 h-10 -rotate-90 pointer-events-none z-20 drop-shadow-[0_0_6px_rgba(255,255,255,0.7)]"
                          viewBox="0 0 40 40"
                          aria-hidden="true"
                        >
                          <circle
                            cx="20"
                            cy="20"
                            r="17"
                            fill="none"
                            stroke="rgba(255, 255, 255, 0.2)"
                            strokeWidth="2"
                          />
                          <circle
                            cx="20"
                            cy="20"
                            r="17"
                            fill="none"
                            stroke="#ffffff"
                            strokeWidth="2"
                            strokeDasharray={107}
                            strokeDashoffset={
                              107 *
                              (1 -
                                Math.min(
                                  1,
                                  Math.max(0, previewState.progress || 0),
                                ))
                            }
                            strokeLinecap="round"
                            className="transition-[stroke-dashoffset] duration-150 ease-linear"
                          />
                        </svg>
                      </>
                    )}

                    <button
                      type="button"
                      onClick={handlePlayClick}
                      onMouseEnter={handlePlayMouseEnter}
                      onMouseLeave={handlePlayMouseLeave}
                      aria-label={
                        isCurrentActive
                          ? "Pause track"
                          : isPreviewPlaying
                            ? "Play full track"
                            : "Play track"
                      }
                      title={
                        isCurrentActive
                          ? "Pause"
                          : isPreviewPlaying
                            ? "Playing Preview (Click for Full Track)"
                            : "Play Track (Hover for preview)"
                      }
                      className={`w-8 h-8 rounded-full bg-[#ffffff] hover:bg-zinc-200 text-black flex items-center justify-center shadow-md transition-transform duration-200 cursor-pointer hover:scale-105 active:scale-95 relative z-10 ${
                        isPreviewPlaying
                          ? "ring-2 ring-white ring-offset-2 ring-offset-black"
                          : ""
                      }`}
                    >
                      {isCurrentActive ? (
                        isAudioLoading ? (
                          <Loader2
                            size={13}
                            className="animate-spin text-black"
                          />
                        ) : (
                          <Pause size={14} className="fill-black text-black" />
                        )
                      ) : isPreviewLoading ? (
                        <Loader2
                          size={13}
                          className="animate-spin text-black"
                        />
                      ) : isPreviewPlaying ? (
                        <div className="flex items-end justify-center gap-0.5 h-3 w-3">
                          <motion.span
                            animate={{ height: ["30%", "100%", "40%"] }}
                            transition={{
                              duration: 0.5,
                              repeat: Infinity,
                              repeatType: "reverse",
                              ease: "easeInOut",
                            }}
                            className="w-0.5 bg-background rounded-full"
                          />
                          <motion.span
                            animate={{ height: ["80%", "30%", "100%"] }}
                            transition={{
                              duration: 0.4,
                              repeat: Infinity,
                              repeatType: "reverse",
                              ease: "easeInOut",
                              delay: 0.1,
                            }}
                            className="w-0.5 bg-background rounded-full"
                          />
                          <motion.span
                            animate={{ height: ["40%", "90%", "20%"] }}
                            transition={{
                              duration: 0.45,
                              repeat: Infinity,
                              repeatType: "reverse",
                              ease: "easeInOut",
                              delay: 0.2,
                            }}
                            className="w-0.5 bg-background rounded-full"
                          />
                        </div>
                      ) : (
                        <Play
                          size={14}
                          className="fill-black text-black translate-x-0.5"
                        />
                      )}
                    </button>
                  </div>
                </div>
              </motion.div>
            </ContextMenuTrigger>

            <ContextMenuContent className="w-52 bg-muted/95 border-white/10 backdrop-blur-xl">
              <ContextMenuItem
                onClick={handlePlayClick}
                className="gap-2.5 text-xs text-zinc-200 focus:bg-white/10 cursor-pointer"
              >
                {isCurrentActive ? (
                  <Pause size={14} className="text-primary" />
                ) : (
                  <Play size={14} className="text-primary fill-primary" />
                )}
                <span>{isCurrentActive ? "Pause" : "Play"}</span>
              </ContextMenuItem>
              <ContextMenuItem
                onClick={handlePlayNext}
                className="gap-2.5 text-xs text-zinc-200 focus:bg-white/10 cursor-pointer"
              >
                <CornerDownRight size={14} className="text-primary" />
                <span>Play next</span>
              </ContextMenuItem>
              <ContextMenuItem
                onClick={handleStartRadio}
                className="gap-2.5 text-xs text-zinc-200 focus:bg-white/10 cursor-pointer"
              >
                <Radio size={14} className="text-cyan-400" />
                <span>Start song radio</span>
              </ContextMenuItem>
              <ContextMenuSeparator className="bg-white/10" />
              <ContextMenuItem
                onClick={handleAddToQueue}
                className="gap-2.5 text-xs text-zinc-200 focus:bg-white/10 cursor-pointer"
              >
                <ListPlus size={14} className="text-zinc-400" />
                <span>Add to queue</span>
              </ContextMenuItem>
            </ContextMenuContent>
          </ContextMenu>
        );
      })}
    </div>
  );
}
