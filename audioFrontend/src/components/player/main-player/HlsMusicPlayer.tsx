/** Web ka main music player: HLS engine, lyrics, EQ, sleep timer, preload, MediaSession, shortcuts, neeche ka bar aur modals. */
"use client";

import React, { useState, useEffect, useRef } from "react";
import { useStore } from "@tanstack/react-store";
import { playerStore, playerActions } from "@/store/player.store";
import { getImageUrl } from "@/lib/image-utils";
import { getSolidBgFromImage } from "@/lib/color-utils";
import { toast } from "sonner";
import { progressApi } from "@/lib/api/progress";

// Overlays
import { PlayerLyricsView } from "../PlayerLyricsView";
import { ZenFocusOverlay } from "../ZenFocusOverlay";

// Player ke hisse
import { PlayerAmbientGlow } from "./PlayerAmbientGlow";
import { PlayerFooterDock } from "./PlayerFooterDock";
import { PlayerModalsPortal } from "./PlayerModalsPortal";

// Hooks
import { useHlsPlayer } from "../hooks/useHlsPlayer";
import { useLyrics } from "../hooks/useLyrics";
import { useAudioSync } from "../hooks/useAudioSync";
import { useWebAudio } from "../hooks/useWebAudio";
import { useNextTrackPreloader } from "../hooks/useNextTrackPreloader";
import { usePlayerShortcuts } from "../hooks/usePlayerShortcuts";
import { useMediaSession } from "../hooks/useMediaSession";

/** HlsMusicPlayer component (kaam upar file header me). */
export function HlsMusicPlayer() {
  const audioRef = useRef<HTMLAudioElement>(null);
  const standbyAudioRef = useRef<HTMLAudioElement>(null);
  const state = useStore(playerStore, (s) => s);
  const {
    currentSong,
    isPlaying,
    volume,
    isMuted,
    duration,
    repeatMode,
    isShuffle,
    qualityTracks,
    selectedQuality,
    isLyricsOpen,
    isVideoActive,
  } = state;

  const [localTime, setLocalTime] = useState(() => state.currentTime || 0);
  const [buffered, setBuffered] = useState(0);
  const [solidBgColor, setSolidBgColor] = useState("#1e3a8a");

  // Gaane ki image se rang
  useEffect(() => {
    if (!currentSong) return;
    const rawImageKey =
      currentSong.imageKey || (currentSong as any).coverImageKey;
    const url = rawImageKey
      ? getImageUrl(rawImageKey, {
          width: 120,
          height: 120,
          aspectRatio: "1-1",
        })
      : currentSong.coverUrl || currentSong.posterUrl;
    const fallbackKey = `${currentSong.title}-${currentSong.artistName}-${currentSong.id}`;
    getSolidBgFromImage(url, fallbackKey).then((color) => {
      if (color) {
        setSolidBgColor(color);
        playerActions.setDominantColor(color);
      }
    });
  }, [
    currentSong?.id,
    currentSong?.title,
    currentSong?.artistName,
    currentSong?.imageKey,
    (currentSong as any)?.coverImageKey,
    currentSong?.posterUrl,
    currentSong?.coverUrl,
  ]);

  // Player state aur saved time
  useEffect(() => {
    playerActions.hydrate();
    playerActions.initQueue();
    if (typeof window !== "undefined") {
      const savedTime = localStorage.getItem("last_current_time");
      if (savedTime) {
        const t = parseFloat(savedTime);
        if (!isNaN(t) && t > 0) {
          setLocalTime(t);
        }
      }

      // localStorage me gaana nahi to server (Redis) se resume
      if (!playerStore.state.currentSong) {
        progressApi.getResumeState().then((state) => {
          if (state?.song && !playerStore.state.currentSong) {
            playerActions.playSong(state.song);
            playerActions.setIsPlaying(false);
            if (state.currentTime) {
              setLocalTime(state.currentTime);
              playerActions.setCurrentTime(state.currentTime);
            }
          }
        }).catch(() => {});
      }
    }
  }, []);

  // HLS audio engine
  const { isInternalChange } = useHlsPlayer(
    audioRef.current,
    currentSong?.id,
    currentSong?.streamUrl,
    isPlaying,
    selectedQuality,
  );

  // Lyrics loader
  const { currentCaption, transcriptions, plainLyrics, isLoading: isLyricsLoading } = useLyrics(
    currentSong?.lrclibId || currentSong?.captionUrl,
    localTime,
    currentSong?.id
  );

  // Lyrics hain ya nahi - store me (Zen mode on / off ke liye)
  useEffect(() => {
    if (!currentSong) {
      playerActions.setHasLyrics(false);
      return;
    }
    if (!isLyricsLoading) {
      const hasAvailableLyrics = transcriptions.length > 0 || Boolean(plainLyrics);
      playerActions.setHasLyrics(hasAvailableLyrics);
    }
  }, [currentSong?.id, isLyricsLoading, transcriptions.length, plainLyrics]);

  // Gaane ka video na ho to poora video band
  useEffect(() => {
    if (state.isFullVideoOpen && currentSong) {
      const hasVideo = Boolean(currentSong.fullVideoKey || (currentSong as any).full_video_key);
      if (!hasVideo) {
        playerActions.closeFullVideo();
        toast.info("Video closed", {
          description: "Music video is not available for this track.",
        });
      }
    }
  }, [currentSong?.id, state.isFullVideoOpen]);

  // Web Audio EQ
  const webAudio = useWebAudio(audioRef.current, isPlaying);

  // Sleep timer check, dheere se volume kam
  const isSleepFadingRef = useRef(false);
  useEffect(() => {
    if (!state.sleepTimer?.targetTimestamp || state.sleepTimer.mode !== "minutes") {
      if (isSleepFadingRef.current) {
        webAudio.setGainImmediate(1);
        isSleepFadingRef.current = false;
      }
      return;
    }

    /** Sleep timer: aakhri 15 second me volume kam, khatam pe pause. */
    const checkTimer = () => {
      const now = Date.now();
      const target = state.sleepTimer?.targetTimestamp;
      if (!target) return;

      const remainingMs = target - now;

      // Aakhri 15 second me dheere se dheema
      if (remainingMs <= 15000 && remainingMs > 0 && !isSleepFadingRef.current) {
        isSleepFadingRef.current = true;
        const remainingSec = Math.max(0.5, remainingMs / 1000);
        webAudio.fadeTo(0, remainingSec);
      }

      if (remainingMs <= 0) {
        playerActions.setIsPlaying(false);
        playerActions.clearSleepTimer();
        webAudio.setGainImmediate(1);
        isSleepFadingRef.current = false;
        toast("Sleep timer finished", {
          description: "Playback smoothly stopped. Sweet dreams!",
          icon: "🌙",
        });
      }
    };

    const interval = setInterval(checkTimer, 1000);
    checkTimer();

    return () => {
      clearInterval(interval);
      if (isSleepFadingRef.current) {
        webAudio.setGainImmediate(1);
        isSleepFadingRef.current = false;
      }
    };
  }, [state.sleepTimer?.targetTimestamp, state.sleepTimer?.mode, webAudio.fadeTo, webAudio.setGainImmediate]);

  // Agla gaana pehle se buffer (gapless)
  useNextTrackPreloader(standbyAudioRef.current);

  // MediaSession (lock screen / OS controls)
  useMediaSession({
    currentSong,
    isPlaying,
    currentTime: localTime,
    duration,
    playbackRate: state.playbackRate,
    audioElement: audioRef.current,
    setLocalTime,
  });

  // Progress aur crossfade sync
  useAudioSync(
    audioRef.current,
    isInternalChange,
    currentSong,
    isPlaying,
    volume,
    isMuted,
    duration,
    isVideoActive,
    setLocalTime,
    setBuffered,
    webAudio.fadeIn,
    webAudio.fadeOut,
    webAudio.crossfadeDuration,
    webAudio.fadeTo,
    webAudio.setGainImmediate,
  );

  // Store ka time reset ya seekTarget sync
  const storeCurrentTime = useStore(playerStore, (s) => s.currentTime);
  const seekTarget = useStore(playerStore, (s) => s.seekTarget);
  const prevIsVideoActiveRef = useRef(isVideoActive);

  useEffect(() => {
    if (isVideoActive) {
      setLocalTime(storeCurrentTime);
    }
  }, [isVideoActive, storeCurrentTime]);

  useEffect(() => {
    const wasVideoActive = prevIsVideoActiveRef.current;
    prevIsVideoActiveRef.current = isVideoActive;

    if (isVideoActive || !audioRef.current) return;

    if (wasVideoActive) {
      const targetTime = seekTarget !== null && isFinite(seekTarget) ? seekTarget : storeCurrentTime;
      if (typeof targetTime === "number" && isFinite(targetTime) && targetTime >= 0) {
        audioRef.current.currentTime = targetTime;
        setLocalTime(targetTime);
        if (seekTarget !== null) {
          playerActions.setSeekTarget(null);
        }
      }
      return;
    }

    if (seekTarget !== null && isFinite(seekTarget) && seekTarget >= 0) {
      audioRef.current.currentTime = seekTarget;
      setLocalTime(seekTarget);
      playerActions.setSeekTarget(null);
    } else if (storeCurrentTime === 0 && audioRef.current.currentTime > 1) {
      audioRef.current.currentTime = 0;
      setLocalTime(0);
    }
  }, [storeCurrentTime, seekTarget, isVideoActive]);

  // Keyboard shortcuts
  usePlayerShortcuts({
    audioElement: audioRef.current,
    currentSong: currentSong || null,
    isPlaying,
    isVideoActive,
    isMuted,
    isLyricsOpen,
    duration,
    volume,
    setLocalTime,
  });

  /** Slider se seek badla. */
  const handleSeekChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const val = parseFloat(e.currentTarget.value);
    setLocalTime(val);
    if (!audioRef.current || !duration) return;
    audioRef.current.currentTime = val;
    playerActions.setCurrentTime(val);
    if (typeof window !== "undefined") {
      localStorage.setItem("last_current_time", val.toFixed(2));
    }
  };

  if (!currentSong) return null;

  const posterUrl = currentSong.imageKey
    ? getImageUrl(currentSong.imageKey, { width: 140, height: 140, aspectRatio: "1-1" })
    : (currentSong as any).posterUrl || "";

  return (
    <>
      <audio ref={audioRef} crossOrigin="anonymous" preload="auto" className="hidden" />
      <audio
        ref={standbyAudioRef}
        crossOrigin="anonymous"
        preload="auto"
        className="hidden"
        aria-hidden="true"
      />

      {/* Synced lyrics view */}
      {isLyricsOpen && (
        <PlayerLyricsView
          currentSong={currentSong}
          solidBgColor={solidBgColor}
          currentCaption={currentCaption}
          displayTranscriptions={transcriptions || []}
          displayPlainLyrics={plainLyrics}
          localTime={localTime}
          analyser={webAudio.analyser}
          isLyricsLoading={isLyricsLoading}
          onSeek={(time) => {
            if (audioRef.current) {
              audioRef.current.currentTime = time;
              setLocalTime(time);
            }
          }}
        />
      )}

      {/* Poori screen Zen mode */}
      {state.isZenMode && (
        <ZenFocusOverlay
          analyser={webAudio.analyser}
          currentTime={localTime}
          duration={duration}
          solidBgColor={solidBgColor}
          transcriptions={transcriptions}
          plainLyrics={plainLyrics}
          isLoading={isLyricsLoading}
          buffered={buffered}
          onSeek={(time) => {
            if (audioRef.current) {
              audioRef.current.currentTime = time;
              setLocalTime(time);
            }
          }}
        />
      )}

      {/* Peeche ki rangeen chamak */}
      <PlayerAmbientGlow solidBgColor={solidBgColor} isPlaying={isPlaying} />

      {/* Neeche ka player bar */}
      <PlayerFooterDock
        currentSong={currentSong}
        posterUrl={posterUrl}
        isPlaying={isPlaying}
        isShuffle={isShuffle}
        repeatMode={repeatMode}
        isVideoActive={isVideoActive}
        audioElement={audioRef.current}
        localTime={localTime}
        duration={duration}
        buffered={buffered}
        onSeekChange={handleSeekChange}
        isLyricsOpen={isLyricsOpen}
        sleepTimerMode={state.sleepTimer?.mode}
        selectedQuality={selectedQuality}
        qualityTracks={qualityTracks}
        volume={volume}
        isMuted={isMuted}
        webAudio={webAudio}
      />

      {/* Baaki modals aur drawers */}
      <PlayerModalsPortal
        currentSong={currentSong}
        isPlaying={isPlaying}
        isFullVideoOpen={state.isFullVideoOpen}
        webAudio={webAudio}
      />
    </>
  );
}
