/** Poora video modal (Shaka player), audio player ke saath sync. */
"use client";

import React, {
  useCallback,
  useEffect,
  useRef,
  useState,
  type FC,
} from "react";
import { useStore } from "@tanstack/react-store";
import { toast } from "sonner";
import { playerActions, playerStore } from "@/store/player.store";
import { loadShaka } from "./shaka-loader";
import type { FullVideoModalProps, QualityLevel } from "./types";
import { type UpNextSong, VideoControlsOverlay } from "./VideoControlsOverlay";
import { VideoPipPlayer } from "./VideoPipPlayer";

/** Video ke beech ka chhota glass spinner (load / buffer dono me). */
const BufferSpinner = () => (
  <div className="relative size-16 rounded-full bg-black/40 backdrop-blur-md border border-white/10 flex items-center justify-center">
    <div className="size-8 rounded-full border-[3px] border-white/15 border-t-white animate-spin" />
  </div>
);

export const FullVideoModal: FC<FullVideoModalProps> = ({
  hlsUrl,
  dashUrl,
  title,
  artistName,
  posterUrl,
  songId,
  initialTime,
  onClose,
}) => {
  const videoRef = useRef<HTMLVideoElement>(null);
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const playerRef = useRef<any>(null);
  const containerRef = useRef<HTMLDivElement>(null);

  // Store suno - dono taraf sync ke liye
  const storeIsPlaying = useStore(playerStore, (s) => s.isPlaying);
  const storeVolume = useStore(playerStore, (s) => s.volume);
  const storeIsMuted = useStore(playerStore, (s) => s.isMuted);
  const storeSeekTarget = useStore(playerStore, (s) => s.seekTarget);
  const storeRate = useStore(playerStore, (s) => s.playbackRate || 1);
  const currentSong = useStore(playerStore, (s) => s.currentSong);
  const systemUser = useStore(playerStore, (s) => s.systemUser);
  const favourites = useStore(playerStore, (s) => s.favourites);
  // Queue me agla gaana - "Up next" card
  const upNextSong = useStore(playerStore, (s) => s.queue[s.lastQueueIndex + 1] ?? null);

  // Ye video audio player ke abhi wale gaane ka hai?
  const isCurrentSong = songId
    ? playerStore.state.currentSong?.id === songId
    : true;

  // Mount pe shuru ka time pakad lo - Shaka ko sthir value mile.
  const startTimeRef = useRef<number>(
    typeof initialTime === "number" && initialTime >= 0
      ? initialTime
      : isCurrentSong
        ? playerStore.state.currentTime || 0
        : 0,
  );

  // Taaza currentTime ref me - unmount pe sahi time mile
  const currentTimeRef = useRef<number>(startTimeRef.current);

  // Mount pe store me video mode on, unmount pe reset
  useEffect(() => {
    playerActions.setIsVideoActive(true);
    return () => {
      const v = videoRef.current;
      const finalTime = v && isFinite(v.currentTime) ? v.currentTime : currentTimeRef.current;
      if (isCurrentSong && typeof finalTime === "number" && isFinite(finalTime) && finalTime >= 0) {
        playerActions.seek(finalTime);
        playerActions.setCurrentTime(finalTime);
      }
      playerActions.setIsVideoActive(false);
    };
  }, [isCurrentSong]);

  const [isPlaying, setIsPlaying] = useState(false);
  const [isMuted, setIsMuted] = useState(false);
  const [currentTime, setCurrentTime] = useState(startTimeRef.current);
  const [duration, setDuration] = useState(0);
  const [bufferedTime, setBufferedTime] = useState(0);
  const [qualityLevels, setQualityLevels] = useState<QualityLevel[]>([]);
  const [selectedQuality, setSelectedQuality] = useState<number>(-1);
  // Auto me abhi kaunsi height chal rahi hai (menu me "Auto 720p")
  const [activeHeight, setActiveHeight] = useState(0);
  const [showQualityMenu, setShowQualityMenu] = useState(false);
  const [isLoading, setIsLoading] = useState(false);
  const [isInitializing, setIsInitializing] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [isPipMode, setIsPipMode] = useState(false);
  const [showControls, setShowControls] = useState(true);
  const controlsTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  // Fullscreen haalat sync
  useEffect(() => {
    /** Fullscreen hua / hata - state update. */
    const handleFullscreenChange = () => {
      setIsFullscreen(Boolean(document.fullscreenElement || (document as any).webkitFullscreenElement));
    };
    document.addEventListener("fullscreenchange", handleFullscreenChange);
    document.addEventListener("webkitfullscreenchange", handleFullscreenChange);
    return () => {
      document.removeEventListener("fullscreenchange", handleFullscreenChange);
      document.removeEventListener("webkitfullscreenchange", handleFullscreenChange);
    };
  }, []);

  const resetControlsTimer = useCallback(() => {
    setShowControls(true);
    if (controlsTimerRef.current) clearTimeout(controlsTimerRef.current);
    controlsTimerRef.current = setTimeout(() => setShowControls(false), 3000);
  }, []);

  const manifestUrl = dashUrl || hlsUrl;
  const isBufferingRef = useRef<boolean>(false);
  const loadedManifestRef = useRef<string | null>(null);

  /* ─── Shaka Player setup ─── */
  useEffect(() => {
    const video = videoRef.current;
    if (!video || !manifestUrl) {
      return;
    }
    let destroyed = false;
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    let player: any;
    // Pehla manifest kholte waqt ka time; next/prev ke baad naya gaana shuru se
    if (loadedManifestRef.current && loadedManifestRef.current !== manifestUrl) {
      startTimeRef.current = 0;
      currentTimeRef.current = 0;
      setCurrentTime(0);
    }
    loadedManifestRef.current = manifestUrl;

    // Naye manifest ke liye UI reset
    setIsInitializing(true);
    setIsLoading(false);
    setError(null);
    setDuration(0);
    setBufferedTime(0);
    setQualityLevels([]);
    setSelectedQuality(-1);

    (async () => {
      try {
        const shaka = await loadShaka();
        if (shaka.polyfill?.installAll) shaka.polyfill.installAll();

        if (destroyed) return;

        if (shaka.Player?.isBrowserSupported && !shaka.Player.isBrowserSupported()) {
          setError("Your browser does not support adaptive streaming.");
          setIsInitializing(false);
          return;
        }

        // Pichhla Shaka instance hatao (gaana badalne par)
        if (playerRef.current) {
          try {
            await playerRef.current.destroy();
          } catch {}
          playerRef.current = null;
        }

        player = new shaka.Player();
        await player.attach(video);
        playerRef.current = player;

        if (destroyed) return;

        player.configure({ streaming: { bufferingGoal: 30, rebufferingGoal: 2 } });

        player.addEventListener("error", (e: Event) => {
          // eslint-disable-next-line @typescript-eslint/no-explicit-any
          const detail = (e as any).detail;
          if (!destroyed) setError(`Playback error: ${detail?.message ?? "Unknown"}`);
        });

        player.addEventListener("buffering", (e: Event) => {
          // eslint-disable-next-line @typescript-eslint/no-explicit-any
          const isBuffering = Boolean((e as any).buffering);
          isBufferingRef.current = isBuffering;
          if (!destroyed) setIsLoading(isBuffering);
        });

        /** ABR ne track badla - active height pakdo. */
        const syncActive = () => {
          // eslint-disable-next-line @typescript-eslint/no-explicit-any
          const active = (player.getVariantTracks?.() ?? []).find((t: any) => t.active);
          if (!destroyed && active?.height) setActiveHeight(active.height);
        };
        player.addEventListener("adaptation", syncActive);
        player.addEventListener("variantchanged", syncActive);

        const startTime = startTimeRef.current;
        await player.load(manifestUrl, startTime > 0 ? startTime : 0);

        if (destroyed) return;

        if (startTime > 0) {
          video.currentTime = startTime;
          setCurrentTime(startTime);
        }

        // Variant tracks se qualities nikalo
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        const tracks: any[] = player.getVariantTracks?.() ?? [];
        const seen = new Set<number>();
        const levels: QualityLevel[] = [];
        tracks.forEach((t) => {
          const h: number = t.height ?? 0;
          if (h > 0 && !seen.has(h)) {
            seen.add(h);
            levels.push({ label: `${h}p`, bandwidth: t.bandwidth, height: h });
          }
        });
        levels.sort((a, b) => b.height - a.height);
        setQualityLevels(levels);
        syncActive();
        setIsInitializing(false);

        try {
          await video.play();
          setIsPlaying(true);
          playerActions.setIsPlaying(true);
        } catch {
          // Browser autoplay rok sakta hai
        }
      } catch (err: unknown) {
        if (!destroyed) {
          setError((err as Error)?.message ?? "Failed to load video");
          setIsInitializing(false);
        }
      }
    })();

    return () => {
      destroyed = true;
      if (player) {
        try { player.destroy(); } catch {}
      }
      if (playerRef.current === player) playerRef.current = null;
    };
  }, [manifestUrl]);

  /* ─── Website player ke saath dono taraf sync ─── */
  useEffect(() => {
    const v = videoRef.current;
    if (!v) return;
    if (storeIsPlaying && v.paused) {
      v.play().catch(() => {});
    } else if (!storeIsPlaying && !v.paused) {
      v.pause();
    }
  }, [storeIsPlaying]);

  useEffect(() => {
    if (typeof storeSeekTarget === "number" && isFinite(storeSeekTarget)) {
      const v = videoRef.current;
      if (v && Math.abs(v.currentTime - storeSeekTarget) > 0.5) {
        v.currentTime = storeSeekTarget;
        setCurrentTime(storeSeekTarget);
      }
    }
  }, [storeSeekTarget]);

  // Speed - main player ke saath ek hi setting
  useEffect(() => {
    const v = videoRef.current;
    if (v) v.playbackRate = storeRate;
  }, [storeRate]);

  useEffect(() => {
    const v = videoRef.current;
    if (!v) return;
    const targetVol = Math.max(0, Math.min(1, storeVolume));
    v.volume = targetVol;
    v.muted = storeIsMuted || targetVol === 0;
    setIsMuted(v.muted);
  }, [storeVolume, storeIsMuted]);

  /* ─── Video ke events ─── */
  useEffect(() => {
    const video = videoRef.current;
    if (!video) return;

    /** Kitna buffer hua - update. */
    const updateBuffer = () => {
      if (!video) return;
      if (video.buffered && video.buffered.length > 0) {
        for (let i = 0; i < video.buffered.length; i++) {
          if (video.buffered.start(i) <= video.currentTime && video.currentTime <= video.buffered.end(i)) {
            setBufferedTime(video.buffered.end(i));
            return;
          }
        }
        setBufferedTime(video.buffered.end(video.buffered.length - 1));
      }
    };

    /** Video ka time - store me bhi. */
    const onTimeUpdate = () => {
      const t = video.currentTime;
      currentTimeRef.current = t;
      setCurrentTime(t);
      if (isCurrentSong) {
        playerActions.setCurrentTime(t);
      }
      updateBuffer();
    };

    /** Duration aayi. */
    const onDurationChange = () => {
      const dur = video.duration || 0;
      setDuration(dur);
      if (isCurrentSong && dur > 0) {
        playerActions.setDuration(dur);
      }
      updateBuffer();
    };

    /** Event: bajna shuru. */
    const onPlay = () => {
      if (isBufferingRef.current) return;
      setIsPlaying(true);
      playerActions.setIsPlaying(true);
    };

    /** Event: ruka. */
    const onPause = () => {
      if (video.seeking || video.ended || isBufferingRef.current) return;
      setIsPlaying(false);
      playerActions.setIsPlaying(false);
    };

    /** Event: khatam. */
    const onEnded = () => {
      if (isCurrentSong) {
        const v = videoRef.current;
        if (v) { try { v.pause(); } catch {} }
        playerActions.setCurrentTime(0);
        playerActions.setSeekTarget(null);
        if (typeof window !== "undefined") {
          localStorage.setItem("last_current_time", "0");
        }
        playerActions.setIsVideoActive(false);
        onClose(0);
        playerActions.next();
      }
    };

    video.addEventListener("timeupdate", onTimeUpdate);
    video.addEventListener("progress", updateBuffer);
    video.addEventListener("seeking", updateBuffer);
    video.addEventListener("seeked", updateBuffer);
    video.addEventListener("durationchange", onDurationChange);
    video.addEventListener("loadedmetadata", updateBuffer);
    video.addEventListener("play", onPlay);
    video.addEventListener("pause", onPause);
    video.addEventListener("ended", onEnded);

    return () => {
      video.removeEventListener("timeupdate", onTimeUpdate);
      video.removeEventListener("progress", updateBuffer);
      video.removeEventListener("seeking", updateBuffer);
      video.removeEventListener("seeked", updateBuffer);
      video.removeEventListener("durationchange", onDurationChange);
      video.removeEventListener("loadedmetadata", updateBuffer);
      video.removeEventListener("play", onPlay);
      video.removeEventListener("pause", onPause);
      video.removeEventListener("ended", onEnded);
    };
  }, [isCurrentSong, onClose]);

  const togglePlay = useCallback(() => {
    playerActions.setIsPlaying(!storeIsPlaying);
  }, [storeIsPlaying]);

  const toggleMute = useCallback(() => {
    const v = videoRef.current;
    if (!v) return;
    const nextMuted = !v.muted;
    v.muted = nextMuted;
    setIsMuted(nextMuted);
    playerActions.setIsMuted(nextMuted);
  }, []);

  /** Volume patti - unmute bhi karo agar upar le gaye. */
  const handleVolume = useCallback((vol: number) => {
    playerActions.setVolume(vol);
    if (vol > 0 && playerStore.state.isMuted) playerActions.setIsMuted(false);
  }, []);

  /** Aage / peeche kuch second. */
  const seekBy = useCallback((delta: number) => {
    const v = videoRef.current;
    if (!v) return;
    const max = v.duration || 0;
    const t = Math.max(0, max > 0 ? Math.min(max, v.currentTime + delta) : v.currentTime + delta);
    v.currentTime = t;
    setCurrentTime(t);
    if (isCurrentSong) playerActions.seek(t);
  }, [isCurrentSong]);

  /** Pichhla: 3s se zyada chala ho to isi video ko shuru se, warna queue me pichhla gaana. */
  const handlePrev = useCallback(() => {
    const v = videoRef.current;
    if (v && v.currentTime > 3) {
      seekBy(-v.currentTime);
      return;
    }
    playerActions.previous();
  }, [seekBy]);

  /** Agla gaana (uska video na ho to portal modal band kar deta hai). */
  const handleNext = useCallback(() => {
    playerActions.next();
  }, []);

  const isLiked = Boolean(
    currentSong && Array.from(favourites).some((id) => String(id) === String(currentSong.id)),
  );

  /** Like / unlike - login zaroori. */
  const toggleLike = useCallback(async () => {
    if (!currentSong) return;
    if (!systemUser?.id) {
      toast.error("Sign in required", { description: "Please sign in to save songs to your library." });
      return;
    }
    try {
      await playerActions.toggleFavourite(String(currentSong.id));
      toast.success(isLiked ? "Removed from Favourites" : "Added to Favourites");
    } catch {
      toast.error("Failed to update favourites");
    }
  }, [currentSong, systemUser, isLiked]);

  /** Gaane ka link share karo; share na ho sake to copy. */
  const handleShare = useCallback(async () => {
    if (!songId) return;
    const url = `${window.location.origin}/song/${encodeURIComponent(songId)}`;
    if (navigator.share) {
      try {
        await navigator.share({ title: `${title} - One Melody`, text: `Watch "${title}" on One Melody`, url });
        return;
      } catch {
        // cancel ya support nahi - copy pe aao
      }
    }
    try {
      await navigator.clipboard.writeText(url);
      toast.success("Link copied");
    } catch {
      toast.error("Could not copy the link");
    }
  }, [songId, title]);

  /** Band karo. */
  const handleClose = useCallback(() => {
    const v = videoRef.current;
    const finalTime = v && isFinite(v.currentTime) ? v.currentTime : currentTimeRef.current;
    if (v) {
      try {
        v.pause();
      } catch {}
    }
    if (isCurrentSong && typeof finalTime === "number" && isFinite(finalTime) && finalTime >= 0) {
      playerActions.seek(finalTime);
      playerActions.setCurrentTime(finalTime);
      if (typeof window !== "undefined") {
        localStorage.setItem("last_current_time", finalTime.toFixed(2));
      }
    }
    playerActions.setIsPlaying(true);
    playerActions.setIsVideoActive(false);
    onClose(finalTime);
  }, [isCurrentSong, onClose]);

  /** -1 = auto (ABR on); warna ABR band karke us height wali quality chuno. */
  const applyQuality = (height: number) => {
    const player = playerRef.current;
    if (!player) return;
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const tracks: any[] = player.getVariantTracks?.() ?? [];
    if (height === -1) {
      player.configure?.({ abr: { enabled: true } });
    } else {
      player.configure?.({ abr: { enabled: false } });
      const best = tracks
        .filter((t) => (t.height ?? 0) === height)
        .sort((a, b) => b.bandwidth - a.bandwidth)[0];
      if (best) player.selectVariantTrack?.(best, true);
    }
    setSelectedQuality(height);
    setShowQualityMenu(false);
  };

  /** Seek karo. */
  const handleSeek = (e: React.ChangeEvent<HTMLInputElement>) => {
    const v = videoRef.current;
    if (!v) return;
    const targetTime = Number(e.target.value);
    v.currentTime = targetTime;
    setCurrentTime(targetTime);
    if (isCurrentSong) {
      playerActions.seek(targetTime);
    }
  };

  const toggleFullscreen = useCallback(() => {
    const isCurrentlyFullscreen = Boolean(
      document.fullscreenElement || (document as any).webkitFullscreenElement,
    );
    if (!isCurrentlyFullscreen) {
      const el = containerRef.current as HTMLElement | null;
      if (!el) return;
      if (el.requestFullscreen) {
        el.requestFullscreen().catch(() => {});
      } else if ((el as any).webkitRequestFullscreen) {
        (el as any).webkitRequestFullscreen();
      }
    } else {
      if (document.exitFullscreen) {
        document.exitFullscreen().catch(() => {});
      } else if ((document as any).webkitExitFullscreen) {
        (document as any).webkitExitFullscreen();
      }
    }
  }, []);

  const togglePip = useCallback(async () => {
    if (document.pictureInPictureEnabled && videoRef.current) {
      if (document.pictureInPictureElement) {
        document.exitPictureInPicture().catch(() => {});
        setIsPipMode(false);
      } else {
        try {
          await videoRef.current.requestPictureInPicture();
          return;
        } catch {
          setIsPipMode((prev) => !prev);
        }
      }
    } else {
      setIsPipMode((prev) => !prev);
    }
  }, []);

  // Keyboard shortcuts
  useEffect(() => {
    /** Keyboard shortcuts (video me). */
    const handler = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement;
      if (
        target.tagName === "INPUT" ||
        target.tagName === "TEXTAREA" ||
        target.isContentEditable
      ) {
        return;
      }

      if (e.key === "Escape") {
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        const inFullscreen = Boolean(
          document.fullscreenElement || (document as any).webkitFullscreenElement,
        );
        if (!inFullscreen) {
          handleClose();
        }
      }
      if (e.key === "v" || e.key === "V") {
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        handleClose();
      }
      if (e.key === "p" || e.key === "P") {
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        togglePip();
      }
      if (e.key === " " || e.key === "k" || e.key === "K") {
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        togglePlay();
      }
      if (e.key === "m" || e.key === "M") {
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        toggleMute();
      }
      if (e.key === "f" || e.key === "F") {
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        toggleFullscreen();
      }
      if (e.key === "ArrowLeft") {
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        const v = videoRef.current;
        if (v) {
          v.currentTime = Math.max(0, v.currentTime - 10);
          setCurrentTime(v.currentTime);
        }
      }
      if (e.key === "ArrowRight") {
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        const v = videoRef.current;
        if (v) {
          const maxDur = v.duration || duration || 0;
          v.currentTime = maxDur > 0 ? Math.min(maxDur, v.currentTime + 10) : v.currentTime + 10;
          setCurrentTime(v.currentTime);
        }
      }
    };
    window.addEventListener("keydown", handler, { capture: true });
    return () => window.removeEventListener("keydown", handler, { capture: true });
  }, [handleClose, togglePlay, toggleMute, toggleFullscreen, togglePip, duration]);

  /** Second ko "m:ss" me badlo. */
  const fmt = (s: number) => {
    if (!s || isNaN(s) || !isFinite(s) || s < 0) return "0:00";
    const m = Math.floor(s / 60);
    const sec = Math.floor(s % 60);
    return `${m}:${sec.toString().padStart(2, "0")}`;
  };

  const safeCurrentTime = Math.max(0, isFinite(currentTime) ? currentTime : 0);
  const safeDuration = Math.max(0, isFinite(duration) ? duration : 0);
  const progressPct =
    safeDuration > 0
      ? Math.min(100, Math.max(0, (safeCurrentTime / safeDuration) * 100))
      : 0;
  const bufferedPct =
    safeDuration > 0
      ? Math.min(100, Math.max(0, (bufferedTime / safeDuration) * 100))
      : 0;

  const bufferAhead = Math.max(0, bufferedTime - safeCurrentTime);
  const album = currentSong && String(currentSong.id) === String(songId) ? currentSong.album : null;
  const upNext: UpNextSong | null = upNextSong
    ? { title: upNextSong.title, artistName: upNextSong.artistName, coverUrl: upNextSong.coverUrl }
    : null;

  if (isPipMode) {
    return (
      <VideoPipPlayer
        containerRef={containerRef}
        videoRef={videoRef}
        title={title}
        artistName={artistName}
        isPlaying={isPlaying}
        bufferedPct={bufferedPct}
        progressPct={progressPct}
        safeCurrentTime={safeCurrentTime}
        safeDuration={safeDuration}
        fmt={fmt}
        resetControlsTimer={resetControlsTimer}
        onExpand={() => setIsPipMode(false)}
        onClose={handleClose}
        onTogglePlay={togglePlay}
      />
    );
  }

  return (
    <div
      className="fixed inset-0 z-200 w-screen h-screen flex items-center justify-center bg-background overflow-hidden"
      style={{ animation: "fullVideoFadeIn 0.2s ease" }}
      onClick={(e) => { if (e.target === e.currentTarget) handleClose(); }}
    >
      <style>{`@keyframes fullVideoFadeIn { from { opacity: 0 } to { opacity: 1 } }`}</style>

      <div
        ref={containerRef}
        className="relative w-full h-full flex items-center justify-center bg-background overflow-hidden select-none"
        onMouseMove={resetControlsTimer}
        onMouseEnter={resetControlsTimer}
        onClick={() => {
          if (showQualityMenu) setShowQualityMenu(false);
          else togglePlay();
        }}
      >
        {/* 16:9 ke bahar ki kaali patti me poster ka halka rang. Apne clip wale dabbe me,
            warna -inset-16 se container scroll hone lagta hai aur click pe player khisak jaata hai */}
        {posterUrl && (
          <div className="absolute inset-0 overflow-hidden pointer-events-none">
            <div
              className="absolute -inset-16 bg-cover bg-center opacity-35 blur-[80px] saturate-150"
              style={{ backgroundImage: `url(${posterUrl})` }}
            />
          </div>
        )}
        <video
          ref={videoRef}
          className="relative w-full h-full object-contain"
          playsInline
          preload="auto"
          crossOrigin="anonymous"
        />

        {/* Shuru ka load: sirf video wali jagah (16:9) me poster + spinner.
            Poori screen nahi dhakte - upar/neeche ke controls (band, quality) chalte rahein */}
        {isInitializing && !error && (
          <div className="absolute inset-0 flex items-center justify-center pointer-events-none">
            <div className="relative w-full max-h-full aspect-video flex items-center justify-center">
              {posterUrl && (
                <div
                  className="absolute inset-0 bg-cover bg-center opacity-40"
                  style={{ backgroundImage: `url(${posterUrl})` }}
                />
              )}
              <BufferSpinner />
            </div>
          </div>
        )}

        {/* Beech me buffering: bas chhota spinner video ke beech, koi andhera parda nahi */}
        {isLoading && !isInitializing && !error && (
          <div className="absolute inset-0 flex items-center justify-center pointer-events-none">
            <BufferSpinner />
          </div>
        )}

        {error && (
          <div className="absolute inset-0 flex items-center justify-center bg-black/90 z-30">
            <div className="text-center px-8">
              <p className="text-red-400 font-bold text-lg mb-2">Playback Error</p>
              <p className="text-zinc-400 text-sm">{error}</p>
            </div>
          </div>
        )}

        <VideoControlsOverlay
          showControls={showControls}
          isInitializing={isInitializing}
          title={title}
          subtitle={album ? `${artistName} · ${album}` : artistName}
          coverUrl={currentSong?.coverUrl}
          isPlaying={isPlaying}
          isMuted={isMuted}
          volume={storeVolume}
          isFullscreen={isFullscreen}
          isLiked={isLiked}
          upNext={upNext}
          safeCurrentTime={safeCurrentTime}
          safeDuration={safeDuration}
          progressPct={progressPct}
          bufferedPct={bufferedPct}
          bufferAhead={bufferAhead}
          streamType={dashUrl ? "DASH" : "HLS"}
          qualityLevels={qualityLevels}
          selectedQuality={selectedQuality}
          activeHeight={activeHeight}
          playbackRate={storeRate}
          showQualityMenu={showQualityMenu}
          fmt={fmt}
          onTogglePlay={togglePlay}
          onToggleMute={toggleMute}
          onVolume={handleVolume}
          onSeekBy={seekBy}
          onPrev={handlePrev}
          onNext={handleNext}
          onToggleLike={toggleLike}
          onShare={handleShare}
          onTogglePip={togglePip}
          onToggleFullscreen={toggleFullscreen}
          onClose={handleClose}
          onSeek={handleSeek}
          onToggleQualityMenu={() => setShowQualityMenu((v) => !v)}
          onApplyQuality={applyQuality}
          onRate={(r) => playerActions.setPlaybackRate(r)}
        />
      </div>
    </div>
  );
};
