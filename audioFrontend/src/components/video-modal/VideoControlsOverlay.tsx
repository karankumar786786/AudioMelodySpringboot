/** Poore video ke controls - design: assets/design/web/09-full-video.png aur 10-full-video-settings.png. */
"use client";

import {
  Check,
  ChevronDown,
  Heart,
  Maximize2,
  Minimize2,
  Pause,
  PictureInPicture2,
  Play,
  RotateCcw,
  RotateCw,
  Share,
  SkipBack,
  SkipForward,
  Volume1,
  Volume2,
  VolumeX,
  X,
} from "lucide-react";
import type React from "react";
import { PlayerTooltip } from "@/components/player/PlayerTooltip";
import type { QualityLevel } from "./types";

/** Speed menu ke options (main player jaise). */
const SPEEDS = [0.75, 1, 1.25, 1.5];

/** Agla gaana - "Up next" card ke liye. */
export interface UpNextSong {
  title: string;
  artistName: string;
  coverUrl?: string;
}

/** VideoControlsOverlay ke props. */
interface VideoControlsOverlayProps {
  showControls: boolean;
  isInitializing: boolean;
  title: string;
  subtitle: string;
  coverUrl?: string;
  isPlaying: boolean;
  isMuted: boolean;
  volume: number;
  isFullscreen: boolean;
  isLiked: boolean;
  upNext: UpNextSong | null;
  safeCurrentTime: number;
  safeDuration: number;
  progressPct: number;
  bufferedPct: number;
  bufferAhead: number;
  streamType: string;
  qualityLevels: QualityLevel[];
  selectedQuality: number;
  activeHeight: number;
  playbackRate: number;
  showQualityMenu: boolean;
  fmt: (s: number) => string;
  onTogglePlay: () => void;
  onToggleMute: () => void;
  onVolume: (v: number) => void;
  onSeekBy: (delta: number) => void;
  onPrev: () => void;
  onNext: () => void;
  onToggleLike: () => void;
  onShare: () => void;
  onTogglePip: () => void;
  onToggleFullscreen: () => void;
  onClose: () => void;
  onSeek: (e: React.ChangeEvent<HTMLInputElement>) => void;
  onToggleQualityMenu: () => void;
  onApplyQuality: (height: number) => void;
  onRate: (rate: number) => void;
}

/** Upar ke gol glass buttons. */
const glassBtn =
  "w-10 h-10 rounded-full flex items-center justify-center text-white bg-white/8 border border-white/8 backdrop-blur-md hover:bg-white/16 transition-colors cursor-pointer";

/** Neeche ke saade icon buttons. */
const iconBtn =
  "relative text-zinc-300 hover:text-white transition-colors p-1 cursor-pointer";

/** VideoControlsOverlay component (kaam upar file header me). */
export function VideoControlsOverlay(p: VideoControlsOverlayProps) {
  // Load ho raha ho tab bhi controls dikhao - band / quality tab bhi chalne chahiye
  const visible = p.showControls || p.isInitializing;
  const VolIcon =
    p.isMuted || p.volume === 0 ? VolumeX : p.volume < 0.5 ? Volume1 : Volume2;
  const volPct = p.isMuted ? 0 : Math.round(p.volume * 100);
  const qualityLabel =
    p.selectedQuality === -1 ? "Auto" : `${p.selectedQuality}p`;
  const rateLabel = `${p.playbackRate}x`;

  return (
    // biome-ignore lint/a11y/noStaticElementInteractions: sirf click ko video tak jaane se rokta hai
    // biome-ignore lint/a11y/useKeyWithClickEvents: keyboard shortcuts FullVideoModal me hain
    <div
      className="absolute inset-0 overflow-hidden pointer-events-none"
      style={{
        opacity: visible || p.showQualityMenu ? 1 : 0,
        transition: "opacity 0.3s ease",
      }}
      onClick={(e) => e.stopPropagation()}
    >
      {/* Upar aur neeche ka andhera - controls padhne layak rahein */}
      <div className="absolute inset-x-0 top-0 h-44 bg-linear-to-b from-[#0B0A10]/90 to-transparent" />
      <div className="absolute inset-x-0 bottom-0 h-72 bg-linear-to-t from-[#0B0A10]/95 via-[#0B0A10]/65 to-transparent" />

      {/* Upar: chhota karo, gaana, like / share / band */}
      <div className="absolute inset-x-0 top-0 flex items-center gap-3.5 px-6 sm:px-8 pt-6 pointer-events-auto">
        <PlayerTooltip
          content="Minimize"
          shortcut="V"
          side="bottom"
          align="start"
        >
          <button
            type="button"
            onClick={p.onClose}
            className={glassBtn}
            aria-label="Minimize video"
          >
            <ChevronDown size={20} />
          </button>
        </PlayerTooltip>
        {p.coverUrl && (
          // biome-ignore lint/performance/noImgElement: chhota cover, next/image ki zaroorat nahi
          <img
            src={p.coverUrl}
            alt=""
            className="w-11 h-11 rounded-lg object-cover shrink-0"
          />
        )}
        <div className="min-w-0 flex-1">
          <h2 className="text-white font-bold text-[15px] leading-snug truncate">
            {p.title}
          </h2>
          <p className="text-[13px] text-[#B4AEC4] truncate">{p.subtitle}</p>
        </div>
        <span className="hidden md:inline-flex px-3.5 py-1.5 rounded-full border border-white/16 bg-white/4 text-xs font-medium text-[#B4AEC4] whitespace-nowrap">
          Official video
        </span>
        <div className="flex items-center gap-2.5 sm:ml-2">
          <PlayerTooltip
            content={p.isLiked ? "Remove from Liked" : "Like"}
            side="bottom"
          >
            <button
              type="button"
              onClick={p.onToggleLike}
              className={glassBtn}
              aria-label="Like"
            >
              <Heart size={18} fill={p.isLiked ? "currentColor" : "none"} />
            </button>
          </PlayerTooltip>
          <PlayerTooltip content="Share" side="bottom">
            <button
              type="button"
              onClick={p.onShare}
              className={glassBtn}
              aria-label="Share"
            >
              <Share size={17} />
            </button>
          </PlayerTooltip>
          <div className="w-px h-6 bg-white/16 mx-1" />
          <PlayerTooltip
            content="Close"
            shortcut={["Esc", "V"]}
            side="bottom"
            align="end"
          >
            <button
              type="button"
              onClick={p.onClose}
              className={glassBtn}
              aria-label="Close full video"
            >
              <X size={18} />
            </button>
          </PlayerTooltip>
        </div>
      </div>

      {/* Agla gaana - menu khula ho to chhupa do, warna dono takrate hain */}
      {p.upNext && !p.showQualityMenu && (
        <button
          type="button"
          onClick={p.onNext}
          className="absolute right-6 sm:right-8 bottom-37.5 w-75 hidden sm:flex items-center gap-3 pl-2 pr-3.5 py-2 rounded-2xl bg-[#1E1B28]/72 border border-white/8 backdrop-blur-lg text-left pointer-events-auto hover:bg-[#2A2638]/80 transition-colors cursor-pointer"
        >
          {p.upNext.coverUrl && (
            // biome-ignore lint/performance/noImgElement: chhota cover
            <img
              src={p.upNext.coverUrl}
              alt=""
              className="w-11 h-11 rounded-lg object-cover shrink-0"
            />
          )}
          <span className="min-w-0 flex-1 flex flex-col">
            <span className="text-[10px] font-bold uppercase tracking-[0.08em] text-[#7D7790]">
              Up next
            </span>
            <span className="text-[13px] font-bold text-white truncate">
              {p.upNext.title}
            </span>
            <span className="text-xs text-[#B4AEC4] truncate">
              {p.upNext.artistName}
            </span>
          </span>
          <SkipForward
            size={18}
            className="text-[#B4AEC4] shrink-0"
            fill="currentColor"
          />
        </button>
      )}

      {/* Quality + speed menu */}
      {p.showQualityMenu && (
        <div className="absolute right-6 sm:right-24 bottom-32 w-58 p-2 rounded-2xl bg-[#1E1B28] border border-white/8 shadow-[0_20px_60px_rgba(0,0,0,0.55)] pointer-events-auto">
          {p.qualityLevels.length > 0 && (
            <>
              <div className="px-3 pt-2 pb-1.5 text-[11px] font-bold uppercase tracking-[0.08em] text-[#7D7790]">
                Quality
              </div>
              {[{ height: -1, label: "Auto" }, ...p.qualityLevels].map((q) => {
                const on = p.selectedQuality === q.height;
                return (
                  <button
                    type="button"
                    key={q.height}
                    onClick={() => p.onApplyQuality(q.height)}
                    className={`w-full flex items-center gap-2.5 px-3 py-2 rounded-[10px] text-sm font-semibold transition-colors cursor-pointer ${
                      on
                        ? "bg-[#2A2638] text-white"
                        : "text-[#B4AEC4] hover:bg-white/5 hover:text-white"
                    }`}
                  >
                    <span className="flex-1 text-left">
                      {q.label}
                      {q.height === -1 && p.activeHeight > 0 && (
                        <span className="ml-1.5 font-mono text-xs text-[#7D7790]">
                          {p.activeHeight}p
                        </span>
                      )}
                    </span>
                    {q.height >= 720 && !on && (
                      <span className="font-mono text-xs text-[#7D7790]">
                        HD
                      </span>
                    )}
                    {on && <Check size={16} />}
                  </button>
                );
              })}
              <div className="h-px bg-white/8 mx-1 my-1.5" />
            </>
          )}
          <div className="px-3 py-1.5 text-[11px] font-bold uppercase tracking-[0.08em] text-[#7D7790]">
            Speed
          </div>
          <div className="flex gap-1 px-1.5 pb-1.5">
            {SPEEDS.map((r) => (
              <button
                type="button"
                key={r}
                onClick={() => p.onRate(r)}
                className={`flex-1 py-1.5 rounded-lg font-mono text-xs transition-colors cursor-pointer ${
                  p.playbackRate === r
                    ? "bg-white text-[#0B0A10]"
                    : "bg-[#2A2638] text-[#B4AEC4] hover:text-white"
                }`}
              >
                {r}x
              </button>
            ))}
          </div>
          <div className="flex items-center gap-2 px-3 pt-2 pb-1 font-mono text-xs text-[#7D7790]">
            <i className="w-1.75 h-1.75 rounded-full bg-[#3DD68C]" />
            <span className="flex-1">Buffer {Math.round(p.bufferAhead)}s</span>
            <span>{p.streamType}</span>
          </div>
        </div>
      )}

      {/* Neeche: progress + controls */}
      <div className="absolute inset-x-0 bottom-0 flex flex-col gap-3.5 px-6 sm:px-8 pb-6.5 pointer-events-auto">
        <div className="flex items-center gap-3.5">
          <span className="w-10 text-right font-mono text-xs text-[#B4AEC4] select-none">
            {p.fmt(p.safeCurrentTime)}
          </span>
          <div className="relative flex-1 h-5 flex items-center group cursor-pointer select-none">
            <div className="absolute inset-x-0 h-1.25 group-hover:h-1.75 rounded-full bg-white/16 transition-all" />
            <div
              className="absolute left-0 h-1.25 group-hover:h-1.75 rounded-full bg-white/30 pointer-events-none transition-all"
              style={{ width: `${p.bufferedPct}%` }}
            />
            <div
              className="absolute left-0 h-1.25 group-hover:h-1.75 rounded-full bg-[#F5F3FA] pointer-events-none transition-all"
              style={{ width: `${p.progressPct}%` }}
            />
            <div
              className="absolute w-3.5 h-3.5 -translate-x-1/2 rounded-full bg-[#F5F3FA] shadow-[0_2px_8px_rgba(0,0,0,0.5)] pointer-events-none"
              style={{ left: `${p.progressPct}%` }}
            />
            <input
              type="range"
              min="0"
              max={Math.max(1, p.safeDuration)}
              step="0.1"
              value={Math.min(p.safeCurrentTime, Math.max(1, p.safeDuration))}
              onChange={p.onSeek}
              aria-label="Seek video"
              className="absolute inset-0 w-full h-full opacity-0 cursor-pointer z-10 m-0 p-0"
            />
          </div>
          <span className="w-10 font-mono text-xs text-[#B4AEC4] select-none">
            {p.fmt(p.safeDuration)}
          </span>
        </div>

        <div className="flex items-center gap-4 sm:gap-5.5">
          <PlayerTooltip content="Previous">
            <button
              type="button"
              onClick={p.onPrev}
              className={iconBtn}
              aria-label="Previous"
            >
              <SkipBack size={22} fill="currentColor" />
            </button>
          </PlayerTooltip>
          <PlayerTooltip content="Back 10s" shortcut="←">
            <button
              type="button"
              onClick={() => p.onSeekBy(-10)}
              className={`${iconBtn} hidden sm:block`}
              aria-label="Back 10 seconds"
            >
              <RotateCcw size={22} />
              <span className="absolute inset-0 flex items-center justify-center pt-0.5 text-[8px] font-extrabold">
                10
              </span>
            </button>
          </PlayerTooltip>
          <PlayerTooltip
            content={p.isPlaying ? "Pause" : "Play"}
            shortcut={["Space", "K"]}
          >
            <button
              type="button"
              onClick={p.onTogglePlay}
              className="w-13 h-13 rounded-full bg-[#F5F3FA] text-[#0B0A10] flex items-center justify-center hover:scale-105 active:scale-95 transition-transform cursor-pointer"
              aria-label={p.isPlaying ? "Pause" : "Play"}
            >
              {p.isPlaying ? (
                <Pause size={22} fill="currentColor" />
              ) : (
                <Play size={22} fill="currentColor" className="ml-0.5" />
              )}
            </button>
          </PlayerTooltip>
          <PlayerTooltip content="Forward 10s" shortcut="→">
            <button
              type="button"
              onClick={() => p.onSeekBy(10)}
              className={`${iconBtn} hidden sm:block`}
              aria-label="Forward 10 seconds"
            >
              <RotateCw size={22} />
              <span className="absolute inset-0 flex items-center justify-center pt-0.5 text-[8px] font-extrabold">
                10
              </span>
            </button>
          </PlayerTooltip>
          <PlayerTooltip content="Next">
            <button
              type="button"
              onClick={p.onNext}
              className={iconBtn}
              aria-label="Next"
            >
              <SkipForward size={22} fill="currentColor" />
            </button>
          </PlayerTooltip>

          {/* Volume: icon se mute, patti se level */}
          <div className="hidden md:flex items-center gap-2.5 ml-2.5 group/vol">
            <PlayerTooltip content={p.isMuted ? "Unmute" : "Mute"} shortcut="M">
              <button
                type="button"
                onClick={p.onToggleMute}
                className={iconBtn}
                aria-label={p.isMuted ? "Unmute" : "Mute"}
              >
                <VolIcon size={20} />
              </button>
            </PlayerTooltip>
            <div className="relative w-26 h-4 flex items-center">
              <div className="absolute inset-x-0 h-1 rounded-full bg-[#2A2638]" />
              <div
                className="absolute left-0 h-1 rounded-full bg-[#F5F3FA]"
                style={{ width: `${volPct}%` }}
              />
              <input
                type="range"
                min="0"
                max="100"
                value={volPct}
                onChange={(e) => p.onVolume(Number(e.target.value) / 100)}
                aria-label="Volume"
                className="absolute inset-0 w-full opacity-0 cursor-pointer"
              />
            </div>
          </div>

          <div className="flex-1" />

          <PlayerTooltip content="Quality & speed">
            <button
              type="button"
              onClick={p.onToggleQualityMenu}
              className={`flex items-center gap-1.5 px-3 py-2 rounded-[10px] border font-mono text-xs text-white transition-colors cursor-pointer ${
                p.showQualityMenu
                  ? "border-[#B4AEC4] bg-white/8"
                  : "border-white/16 hover:border-[#B4AEC4]"
              }`}
            >
              {qualityLabel} · {rateLabel}
              <ChevronDown
                size={14}
                className={
                  p.showQualityMenu
                    ? "rotate-180 transition-transform"
                    : "transition-transform"
                }
              />
            </button>
          </PlayerTooltip>
          <PlayerTooltip content="Picture-in-Picture" shortcut="P">
            <button
              type="button"
              onClick={p.onTogglePip}
              className={`${iconBtn} hidden sm:block`}
              aria-label="Picture-in-Picture"
            >
              <PictureInPicture2 size={20} />
            </button>
          </PlayerTooltip>
          <PlayerTooltip
            content={p.isFullscreen ? "Exit Fullscreen" : "Fullscreen"}
            shortcut="F"
            align="end"
          >
            <button
              type="button"
              onClick={p.onToggleFullscreen}
              className={iconBtn}
              aria-label={p.isFullscreen ? "Exit Fullscreen" : "Fullscreen"}
            >
              {p.isFullscreen ? (
                <Minimize2 size={20} />
              ) : (
                <Maximize2 size={20} />
              )}
            </button>
          </PlayerTooltip>
        </div>
      </div>
    </div>
  );
}
