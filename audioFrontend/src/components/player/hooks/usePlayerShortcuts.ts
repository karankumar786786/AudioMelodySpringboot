/** Player ke keyboard shortcuts ka hook. */
"use client";

import { useEffect } from "react";
import { toast } from "sonner";
import { playerActions, playerStore } from "@/store/player.store";
import { useAppDispatch } from "@/store/hooks";
import { openModal, toggleModal } from "@/store/slices/uiSlice";
import { type PlayerSong } from "@/lib/player-utils";
import { showPlayerHud } from "../PlayerHudOverlay";

/** UsePlayerShortcuts ke props. */
interface UsePlayerShortcutsProps {
  audioElement: HTMLAudioElement | null;
  currentSong: PlayerSong | null;
  isPlaying: boolean;
  isVideoActive: boolean;
  isMuted: boolean;
  isLyricsOpen: boolean;
  duration: number;
  volume: number;
  setLocalTime: (t: number) => void;
  setShowQueuePanel?: React.Dispatch<React.SetStateAction<boolean>>;
  setShowEqualizerModal?: React.Dispatch<React.SetStateAction<boolean>>;
  setShowShortcutsModal?: React.Dispatch<React.SetStateAction<boolean>>;
  setShowCommandPalette?: React.Dispatch<React.SetStateAction<boolean>>;
}

/** usePlayerShortcuts hook. */
export function usePlayerShortcuts({
  audioElement,
  currentSong,
  isPlaying,
  isVideoActive,
  isMuted,
  isLyricsOpen,
  duration,
  volume,
  setLocalTime,
  setShowQueuePanel,
  setShowEqualizerModal,
  setShowShortcutsModal,
  setShowCommandPalette,
}: UsePlayerShortcutsProps) {
  const dispatch = useAppDispatch();

  useEffect(() => {
    /** Event: key dabayi. */
    const handleKeyDown = (e: KeyboardEvent) => {
      const activeEl = document.activeElement;
      const isInput =
        activeEl instanceof HTMLInputElement ||
        activeEl instanceof HTMLTextAreaElement ||
        (activeEl as HTMLElement)?.isContentEditable;

      // Cmd+K / Ctrl+K / Cmd+/ / Ctrl+/: command palette
      if ((e.metaKey || e.ctrlKey) && (e.key === "k" || e.key === "K" || e.key === "/")) {
        e.preventDefault();
        dispatch(toggleModal("commandPalette"));
        setShowCommandPalette?.((v) => !v);
        return;
      }

      if (isInput || playerStore.state.isFullVideoOpen) return;

      // /: jaldi search (jab kisi input me type nahi kar rahe)
      if (e.key === "/" && !e.shiftKey) {
        e.preventDefault();
        dispatch(openModal("commandPalette"));
        setShowCommandPalette?.(true);
        return;
      }

      // ? ya Shift + /: shortcuts ki list
      if (e.key === "?" || (e.key === "/" && e.shiftKey)) {
        e.preventDefault();
        dispatch(toggleModal("shortcuts"));
        setShowShortcutsModal?.((v) => !v);
      }

      // Space ya K (Cmd / Ctrl ke bina): play / pause
      if (e.code === "Space" || (!e.metaKey && !e.ctrlKey && (e.key === "k" || e.key === "K"))) {
        e.preventDefault();
        if (!currentSong) return;
        playerActions.setIsPlaying(!isPlaying);
      }

      // M: mute
      if (e.key === "m" || e.key === "M") {
        e.preventDefault();
        const nextMuted = !isMuted;
        playerActions.setIsMuted(nextMuted);
        showPlayerHud({
          type: "volume",
          value: volume,
          isMuted: nextMuted,
        });
      }

      // L: lyrics
      if (e.key === "l" || e.key === "L") {
        e.preventDefault();
        playerActions.toggleLyrics();
      }

      // Q: queue
      if (e.key === "q" || e.key === "Q") {
        e.preventDefault();
        dispatch(toggleModal("queue"));
        setShowQueuePanel?.((v) => !v);
      }

      // E: equalizer
      if (e.key === "e" || e.key === "E") {
        e.preventDefault();
        dispatch(toggleModal("equalizer"));
        setShowEqualizerModal?.((v) => !v);
      }

      // R: lyrics dobara sync
      if (e.key === "r" || e.key === "R") {
        e.preventDefault();
        window.dispatchEvent(new CustomEvent("lyrics-resync"));
        const el = document.getElementById("active-lyric-line");
        if (!el && isLyricsOpen) {
          toast.info("No active lyric line at this timestamp");
        }
      }

      // V: poora video
      if (e.key === "v" || e.key === "V") {
        e.preventDefault();
        playerActions.openFullVideo();
      }

      // Z: zen mode
      if (e.key === "z" || e.key === "Z") {
        e.preventDefault();
        playerActions.toggleZenMode();
      }

      // ArrowRight (Ctrl / Cmd ke saath): agla gaana
      if (e.key === "ArrowRight" && (e.ctrlKey || e.metaKey)) {
        e.preventDefault();
        playerActions.next();
      }

      // ArrowLeft (Ctrl / Cmd ke saath): pichhla gaana
      if (e.key === "ArrowLeft" && (e.ctrlKey || e.metaKey)) {
        e.preventDefault();
        playerActions.previous();
      }

      // ArrowRight: 10 second aage
      if (e.key === "ArrowRight" && !e.ctrlKey && !e.metaKey) {
        e.preventDefault();
        if (audioElement) {
          const maxDur = duration || audioElement.duration || 0;
          const nextTime =
            maxDur > 0
              ? Math.min(maxDur, audioElement.currentTime + 10)
              : audioElement.currentTime + 10;
          audioElement.currentTime = nextTime;
          setLocalTime(nextTime);
          playerActions.setCurrentTime(nextTime);
          showPlayerHud({
            type: "seek",
            time: nextTime,
            duration: maxDur,
            delta: "+10s",
          });
          if (typeof window !== "undefined") {
            localStorage.setItem("last_current_time", nextTime.toFixed(2));
          }
        }
      }

      // ArrowLeft: 10 second peeche
      if (e.key === "ArrowLeft" && !e.ctrlKey && !e.metaKey) {
        e.preventDefault();
        if (audioElement) {
          const maxDur = duration || audioElement.duration || 0;
          const prevTime = Math.max(0, audioElement.currentTime - 10);
          audioElement.currentTime = prevTime;
          setLocalTime(prevTime);
          playerActions.setCurrentTime(prevTime);
          showPlayerHud({
            type: "seek",
            time: prevTime,
            duration: maxDur,
            delta: "-10s",
          });
          if (typeof window !== "undefined") {
            localStorage.setItem("last_current_time", prevTime.toFixed(2));
          }
        }
      }

      // ArrowUp: volume badhao
      if (e.key === "ArrowUp" && !e.ctrlKey && !e.metaKey) {
        e.preventDefault();
        const nextVol = Math.min(1, Math.round((volume + 0.05) * 100) / 100);
        playerActions.setVolume(nextVol);
        if (isMuted) playerActions.setIsMuted(false);
        showPlayerHud({
          type: "volume",
          value: nextVol,
          isMuted: false,
        });
      }

      // ArrowDown: volume ghatao
      if (e.key === "ArrowDown" && !e.ctrlKey && !e.metaKey) {
        e.preventDefault();
        const nextVol = Math.max(0, Math.round((volume - 0.05) * 100) / 100);
        playerActions.setVolume(nextVol);
        showPlayerHud({
          type: "volume",
          value: nextVol,
          isMuted: nextVol === 0,
        });
      }

      // 0-9: gaane ke 0% se 90% pe jao
      if (/^[0-9]$/.test(e.key) && !e.ctrlKey && !e.metaKey && !e.altKey) {
        e.preventDefault();
        const percent = parseInt(e.key, 10) / 10;
        if (audioElement && duration > 0) {
          const targetTime = duration * percent;
          audioElement.currentTime = targetTime;
          setLocalTime(targetTime);
          playerActions.setCurrentTime(targetTime);
          showPlayerHud({
            type: "seek",
            time: targetTime,
            duration,
            delta: `${percent * 100}%`,
          });
          if (typeof window !== "undefined") {
            localStorage.setItem("last_current_time", targetTime.toFixed(2));
          }
        }
      }
    };

    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [
    audioElement,
    currentSong,
    isPlaying,
    isVideoActive,
    isMuted,
    isLyricsOpen,
    duration,
    volume,
    setLocalTime,
    setShowQueuePanel,
    setShowEqualizerModal,
    setShowShortcutsModal,
    setShowCommandPalette,
  ]);
}
