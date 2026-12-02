/** Redux / store aur <audio> element ko sync rakhne wala hook: play / pause fade, events, listen record, progress, crossfade. */
import { useEffect, useRef, useCallback, MutableRefObject } from "react";
import { playerActions, playerStore } from "../../../store/player.store";
import { useAppSelector } from "@/store/hooks";
import { toast } from "sonner";
import { progressApi } from "@/lib/api/progress";
import { beginWebListen, finishWebListen, tickWebListen } from "@/lib/web-listen";

/** useAudioSync hook. */
export function useAudioSync(
  audioElement: HTMLAudioElement | null,
  isInternalChange: MutableRefObject<boolean>,
  currentSong: any,
  isPlaying: boolean,
  volume: number,
  isMuted: boolean,
  duration: number,
  isVideoActive: boolean,
  setLocalTime: (t: number) => void,
  setBuffered: (t: number) => void,
  fadeIn?: (dur?: number) => void,
  fadeOut?: (dur?: number) => void,
  crossfadeDuration: number = 3.0,
  fadeTo?: (targetGain: number, dur?: number) => void,
  setGainImmediate?: (val: number) => void,
) {
  const isPreviewPlaying = useAppSelector((s) => s.preview.status === "playing");
  const playbackRate = useAppSelector((s) => s.player.playbackRate || 1);
  const animFrameRef = useRef<number>(0);
  const volumeAnimRef = useRef<number | null>(null);
  const hasFadedOutRef = useRef<boolean>(false);
  const lastSavedTimeRef = useRef<number>(0);
  const pauseTimeoutRef = useRef<NodeJS.Timeout | null>(null);
  const isMicroFadingRef = useRef<boolean>(false);

  const lastStateRef = useRef<{ id: string; time: number; duration: number }>({
    id: "",
    time: 0,
    duration: 0,
  });

  // Handlers ko chahiye values ref me - purane closure se bachne ke liye
  const currentSongRef = useRef(currentSong);
  currentSongRef.current = currentSong;

  const isPlayingRef = useRef(isPlaying);
  isPlayingRef.current = isPlaying;

  const fadeInRef = useRef(fadeIn);
  fadeInRef.current = fadeIn;

  const fadeOutRef = useRef(fadeOut);
  fadeOutRef.current = fadeOut;

  // Speed sync
  useEffect(() => {
    if (!audioElement) return;
    try {
      audioElement.playbackRate = playbackRate;
      audioElement.preservesPitch = true;
      (audioElement as any).mozPreservesPitch = true;
      (audioElement as any).webkitPreservesPitch = true;
    } catch (e) {
      console.warn("[useAudioSync] Failed to set playbackRate:", e);
    }
  }, [audioElement, playbackRate]);

  // 1. Volume sync, aur preview baje to main gaane ki awaaz dheemi (ducking)
  useEffect(() => {
    if (!audioElement) return;

    const targetBase = isVideoActive || isMuted ? 0 : Math.max(0, Math.min(1, volume));
    // Hover preview chal raha ho to main gaana 20% volume pe
    const target = isPreviewPlaying ? targetBase * 0.2 : targetBase;

    audioElement.muted = isVideoActive || isMuted || target === 0;

    if (volumeAnimRef.current) {
      cancelAnimationFrame(volumeAnimRef.current);
      volumeAnimRef.current = null;
    }

    const startVol = audioElement.volume;
    if (Math.abs(startVol - target) < 0.01) {
      audioElement.volume = target;
      return;
    }

    const startTime = performance.now();
    const durationMs = isPreviewPlaying ? 300 : 380; // 300ms me dheema, 380ms me wapas

    /** Volume ko dheere dheere target tak le jao (har frame). */
    const animateVolume = (now: number) => {
      const elapsed = now - startTime;
      const progress = Math.min(1, elapsed / durationMs);
      // Cubic ease-out
      const ease = 1 - Math.pow(1 - progress, 3);
      const current = startVol + (target - startVol) * ease;

      if (audioElement) {
        audioElement.volume = Math.max(0, Math.min(1, current));
      }

      if (progress < 1) {
        volumeAnimRef.current = requestAnimationFrame(animateVolume);
      } else {
        if (audioElement) audioElement.volume = target;
        volumeAnimRef.current = null;
      }
    };

    volumeAnimRef.current = requestAnimationFrame(animateVolume);

    return () => {
      if (volumeAnimRef.current) {
        cancelAnimationFrame(volumeAnimRef.current);
        volumeAnimRef.current = null;
      }
    };
  }, [audioElement, volume, isMuted, isVideoActive, isPreviewPlaying]);

  const prevIsVideoActiveRef = useRef(isVideoActive);
  const prevIsPlayingRef = useRef(isPlaying);

  // 2. Play / pause - dheere se tez / dheema
  useEffect(() => {
    if (!audioElement) return;

    const wasVideoActive = prevIsVideoActiveRef.current;
    prevIsVideoActiveRef.current = isVideoActive;

    const wasPlaying = prevIsPlayingRef.current;
    prevIsPlayingRef.current = isPlaying;

    if (isVideoActive) {
      if (!audioElement.paused) {
        audioElement.pause();
      }
      audioElement.muted = true;
      return;
    }

    // Video band ho to unmute
    audioElement.muted = isMuted || volume === 0;

    // Video se audio pe aate waqt time turant milao
    if (wasVideoActive) {
      const targetTime = playerStore.state.seekTarget ?? playerStore.state.currentTime;
      if (typeof targetTime === "number" && isFinite(targetTime) && targetTime >= 0) {
        try {
          audioElement.currentTime = targetTime;
          setLocalTime(targetTime);
        } catch (err) {
          console.warn("[useAudioSync] Failed to set audio currentTime on video handoff:", err);
        }
      }
    }

    // Speed aur pitch (awaaz ka sur) dobara lagao
    if (audioElement.playbackRate !== playbackRate) {
      audioElement.playbackRate = playbackRate;
    }
    audioElement.preservesPitch = true;

    if (isPlaying) {
      // Baaki pause timer hatao (user ne jaldi phir play daba diya)
      if (pauseTimeoutRef.current) {
        clearTimeout(pauseTimeoutRef.current);
        pauseTimeoutRef.current = null;
      }

      const fadeDuration = crossfadeDuration > 0 ? Math.min(0.4, crossfadeDuration) : 0.32;
      if (fadeInRef.current) {
        fadeInRef.current(fadeDuration);
      }

      if (audioElement.paused) {
        audioElement.play().catch((err) => {
          if (err.name !== "AbortError") {
            console.warn("[Player] Play failed:", err);
          }
        });
      }
    } else {
      // PAUSE: rukne se pehle dheere se dheema
      if (!audioElement.paused && !isInternalChange.current) {
        const fadeOutDuration = 0.26; // 260ms me dheere se dheema
        if (fadeOutRef.current) {
          fadeOutRef.current(fadeOutDuration);
        }

        if (pauseTimeoutRef.current) {
          clearTimeout(pauseTimeoutRef.current);
        }

        pauseTimeoutRef.current = setTimeout(() => {
          if (!isPlayingRef.current && audioElement && !audioElement.paused) {
            audioElement.pause();
          }
          pauseTimeoutRef.current = null;
        }, Math.round(fadeOutDuration * 1000));
      } else if (audioElement.paused && pauseTimeoutRef.current) {
        clearTimeout(pauseTimeoutRef.current);
        pauseTimeoutRef.current = null;
      }
    }
  }, [audioElement, isPlaying, isInternalChange, isVideoActive, isMuted, volume, playbackRate, setLocalTime, crossfadeDuration]);

  // Unmount pe pause timer saaf
  useEffect(() => {
    return () => {
      if (pauseTimeoutRef.current) {
        clearTimeout(pauseTimeoutRef.current);
        pauseTimeoutRef.current = null;
      }
    };
  }, []);

  // 3. Audio element ke events
  useEffect(() => {
    if (!audioElement) return;

    /** Event: bajna shuru. */
    const onPlay = () => {
      if (
        isInternalChange.current ||
        audioElement.readyState === 0 ||
        isVideoActive ||
        playerStore.state.isVideoActive
      )
        return;
      playerActions.setIsPlaying(true);
    };

    /** Event: sach me bajna shuru - dheere se tez. */
    const onPlaying = () => {
      if (
        isInternalChange.current ||
        isVideoActive ||
        playerStore.state.isVideoActive
      )
        return;
      playerActions.setIsLoading(false);
      playerActions.setIsPlaying(true);
      // Awaaz sach me shuru ho tab dheere se tez
      if (fadeInRef.current) {
        fadeInRef.current(crossfadeDuration > 0 ? Math.min(0.4, crossfadeDuration) : 0.32);
      }
    };

    /** Event: buffer ke liye ruka. */
    const onWaiting = () => {
      if (isPlayingRef.current && !isVideoActive && !playerStore.state.isVideoActive) {
        playerActions.setIsLoading(true);
      }
    };

    /** Event: load shuru hua. */
    const onLoadStart = () => {
      if (isPlayingRef.current && !isVideoActive && !playerStore.state.isVideoActive) {
        playerActions.setIsLoading(true);
      }
    };

    /** Event: seek shuru. */
    const onSeeking = () => {
      if (isPlayingRef.current && !isVideoActive && !playerStore.state.isVideoActive) {
        playerActions.setIsLoading(true);
      }
    };

    /** Event: seek khatam - dheere se tez. */
    const onSeeked = () => {
      if (audioElement.readyState >= 3) {
        playerActions.setIsLoading(false);
      }
      // Seek ke baad dheere se tez
      if (isPlayingRef.current && fadeInRef.current) {
        fadeInRef.current(0.15);
      }
    };

    /** Event: error aaya. */
    const onError = () => {
      playerActions.setIsLoading(false);
    };

    /** Event: ruka. */
    const onPause = () => {
      playerActions.setIsLoading(false);
      if (
        isInternalChange.current ||
        audioElement.readyState === 0 ||
        isVideoActive ||
        playerStore.state.isVideoActive
      )
        return;
      playerActions.setIsPlaying(false);
      if (typeof window !== "undefined" && isFinite(audioElement.currentTime)) {
        localStorage.setItem(
          "last_current_time",
          audioElement.currentTime.toFixed(2),
        );
      }

      // Progress backend pe - doosre device pe resume ke liye
      const curSong = currentSongRef.current;
      if (curSong?.id && isFinite(audioElement.currentTime) && audioElement.currentTime > 2) {
        progressApi.saveProgress({
          songId: curSong.id,
          currentTime: Math.round(audioElement.currentTime * 10) / 10,
          duration: isFinite(audioElement.duration) && audioElement.duration > 0 ? audioElement.duration : curSong.duration || 0,
        }).catch(() => {});
      }
    };

    /** Event: khatam. */
    const handleEnded = () => {
      playerActions.setIsLoading(false);
      if (isVideoActive || playerStore.state.isVideoActive) return;

      // Pakka check: 'next' SIRF tab jab sach me gaane ke aakhir pe hon.
      if (audioElement.duration && isFinite(audioElement.duration)) {
        const isNearEnd =
          Math.abs(audioElement.currentTime - audioElement.duration) < 1.5;
        if (!isNearEnd) {
          console.debug(
            "[Player] Ignoring 'ended' event (not at end of duration)",
          );
          return;
        }
      }

      const last = lastStateRef.current;
      const curId = last.id || currentSongRef.current?.id;
      if (curId) {
        const dur = isFinite(audioElement.duration) ? audioElement.duration : undefined;
        playerActions.recordListen(curId, 1.0, finishWebListen(dur ?? audioElement.currentTime), dur);
        lastStateRef.current = { id: "", time: 0, duration: 0 };
      }

      // Repeat "one" ho to wahi gaana shuru se (smooth)
      const { repeatMode, sleepTimer } = playerStore.state;

      // Sleep timer 'gaana khatam' mode me hai?
      if (sleepTimer?.mode === "end_of_track") {
        console.log(
          "[Player] Sleep Timer 'end_of_track' triggered. Stopping playback with fade.",
        );
        if (fadeOutRef.current) fadeOutRef.current(0.3);
        playerActions.setIsPlaying(false);
        playerActions.clearSleepTimer();
        toast("Sleep timer finished", {
          description: "Playback stopped at end of track. Sweet dreams!",
          icon: "🌙",
        });
        return;
      }

      if (repeatMode === "one") {
        console.log(
          "[Player] Repeat Mode 'one' active. Looping current track with fade.",
        );

        // Dobara sunna sabse achha signal hai - poora listen bhejo
        const replayId = curId || currentSongRef.current?.id;
        if (replayId) {
          playerActions.recordListen(replayId, 1.0);
        }
        beginWebListen(playerStore.state.selectedQuality);

        hasFadedOutRef.current = false;
        audioElement.currentTime = 0;
        setLocalTime(0);
        playerActions.setCurrentTime(0);
        if (typeof window !== "undefined") {
          localStorage.setItem("last_current_time", "0");
        }
        if (fadeInRef.current) {
          fadeInRef.current(crossfadeDuration > 0 ? crossfadeDuration : 0.35);
        }
        audioElement.play().catch((err) => {
          if (err.name !== "AbortError")
            console.warn("[Player] Loop play failed:", err);
        });
        playerActions.setIsPlaying(true);
        return;
      }

      playerActions.next(false);
    };

    // Pause -> play ke baad audio chal sakta ho tab
    const onCanPlay = () => {
      if (isVideoActive || playerStore.state.isVideoActive) return;
      const target = playerStore.state.seekTarget ?? playerStore.state.currentTime;
      if (
        typeof target === "number" &&
        isFinite(target) &&
        target > 0 &&
        Math.abs(audioElement.currentTime - target) > 0.5
      ) {
        try {
          audioElement.currentTime = target;
        } catch {}
      }
      const rate = playerStore.state.playbackRate || 1;
      if (audioElement.playbackRate !== rate) {
        audioElement.playbackRate = rate;
      }
      audioElement.preservesPitch = true;
      if (!audioElement.paused) {
        playerActions.setIsLoading(false);
      }
      if (isPlayingRef.current && audioElement.paused) {
        if (fadeInRef.current) {
          fadeInRef.current(crossfadeDuration > 0 ? Math.min(0.4, crossfadeDuration) : 0.32);
        }
        audioElement.play().catch((err) => {
          if (err.name !== "AbortError")
            console.warn("[Player] Play on canplay failed:", err);
        });
      }
    };

    audioElement.addEventListener("play", onPlay);
    audioElement.addEventListener("playing", onPlaying);
    audioElement.addEventListener("waiting", onWaiting);
    audioElement.addEventListener("loadstart", onLoadStart);
    audioElement.addEventListener("seeking", onSeeking);
    audioElement.addEventListener("seeked", onSeeked);
    audioElement.addEventListener("canplay", onCanPlay);
    audioElement.addEventListener("canplaythrough", onCanPlay);
    audioElement.addEventListener("pause", onPause);
    audioElement.addEventListener("ended", handleEnded);
    audioElement.addEventListener("error", onError);

    return () => {
      audioElement.removeEventListener("play", onPlay);
      audioElement.removeEventListener("playing", onPlaying);
      audioElement.removeEventListener("waiting", onWaiting);
      audioElement.removeEventListener("loadstart", onLoadStart);
      audioElement.removeEventListener("seeking", onSeeking);
      audioElement.removeEventListener("seeked", onSeeked);
      audioElement.removeEventListener("canplay", onCanPlay);
      audioElement.removeEventListener("canplaythrough", onCanPlay);
      audioElement.removeEventListener("pause", onPause);
      audioElement.removeEventListener("ended", handleEnded);
      audioElement.removeEventListener("error", onError);
    };
  }, [audioElement, isInternalChange, isVideoActive, crossfadeDuration]);

  // Listening detail (suni ranges, seeks, stalls) - song analytics ke liye.
  useEffect(() => {
    if (!audioElement) return;
    /** Har frame: time sync, search dwell, aakhir me fade. */
    const tick = () => {
      if (!playerStore.state.isVideoActive) tickWebListen(audioElement);
    };
    const events = ["timeupdate", "playing", "waiting", "pause", "seeked", "stalled"] as const;
    events.forEach((e) => audioElement.addEventListener(e, tick));
    return () => events.forEach((e) => audioElement.removeEventListener(e, tick));
  }, [audioElement]);

  // 4. Listen record aur gaana badalne pe fade-in
  useEffect(() => {
    const last = lastStateRef.current;
    if (currentSong?.id !== last.id) {
      hasFadedOutRef.current = false;
      playerActions.cancelSearchPlay();
      if (last.id) {
        setLocalTime(0);
        setBuffered(0);
        playerActions.setCurrentTime(0);
        if (typeof window !== "undefined") {
          localStorage.setItem("last_current_time", "0");
        }
      }

      // Gaana badle to dheere se tez
      if (fadeInRef.current && isPlayingRef.current) {
        fadeInRef.current(crossfadeDuration > 0 ? crossfadeDuration : 0.35);
      }

      if (last.id) {
        const rawDuration = last.duration > 0 ? last.duration : (audioElement?.duration || 0);
        const ratio = rawDuration > 0 ? Math.min(1.0, Math.max(0.01, last.time / rawDuration)) : 0.5;
        playerActions.recordListen(
          last.id,
          Number(ratio.toFixed(2)),
          finishWebListen(last.time),
          rawDuration > 0 ? rawDuration : undefined,
        );
      }
      lastStateRef.current = {
        id: currentSong?.id || "",
        time: 0,
        duration: currentSong?.duration || 0,
      };
      if (currentSong?.id) beginWebListen(playerStore.state.selectedQuality);
    }
  }, [currentSong?.id, crossfadeDuration, setLocalTime, setBuffered, audioElement]);

  // Unmount pe record
  useEffect(() => {
    return () => {
      const last = lastStateRef.current;
      if (last.id) {
        const rawDuration = last.duration > 0 ? last.duration : 0;
        const ratio = rawDuration > 0 ? Math.min(1.0, Math.max(0.01, last.time / rawDuration)) : 0.5;
        playerActions.recordListen(
          last.id,
          Number(ratio.toFixed(2)),
          finishWebListen(last.time),
          rawDuration > 0 ? rawDuration : undefined,
        );
      }
      if (typeof window !== "undefined" && last.time > 0) {
        localStorage.setItem("last_current_time", last.time.toFixed(2));
      }
    };
  }, []);

  const isInitialMountRef = useRef<boolean>(true);

  // 5. Har frame (RAF) sync aur aakhir me crossfade
  const syncTime = useCallback(() => {
    if (!audioElement || playerStore.state.isVideoActive) {
      animFrameRef.current = requestAnimationFrame(syncTime);
      return;
    }

    // Shuru me audio ki info aane tak saved time ko bachao
    if (isInitialMountRef.current) {
      if (audioElement.readyState >= 1) {
        isInitialMountRef.current = false;
      } else {
        animFrameRef.current = requestAnimationFrame(syncTime);
        return;
      }
    }

    // seekTarget chal raha ho tab store ka currentTime mat badlo
    if (playerStore.state.seekTarget !== null) {
      animFrameRef.current = requestAnimationFrame(syncTime);
      return;
    }

    const t = audioElement.currentTime;
    setLocalTime(t);
    playerActions.setCurrentTime(t);

    // Search se play ko pakka maano jab >= 15 second ya >= 15% suna
    const pendingSearch = playerStore.state.pendingSearchConfirmation;
    if (pendingSearch && currentSong?.id === pendingSearch.songId) {
      const dur = audioElement.duration || currentSong.duration || 0;
      if (t >= 15 || (dur > 0 && t / dur >= 0.15)) {
        playerActions.confirmSearchPlay(pendingSearch.songId);
      }
    }

    if (playerStore.state.isLoading && !audioElement.paused && audioElement.readyState >= 3) {
      playerActions.setIsLoading(false);
    }

    const now = Date.now();
    if (now - lastSavedTimeRef.current > 1000) {
      lastSavedTimeRef.current = now;
      if (typeof window !== "undefined" && isFinite(t) && t > 0) {
        localStorage.setItem("last_current_time", t.toFixed(2));
      }
    }

    if (audioElement.buffered.length) {
      setBuffered(audioElement.buffered.end(audioElement.buffered.length - 1));
    }

    if (
      audioElement.duration &&
      isFinite(audioElement.duration) &&
      audioElement.duration !== duration
    ) {
      playerActions.setDuration(audioElement.duration);
    }

    // Gaana khatam hone se pehle dheere se dheema
    const activeFadeDuration = crossfadeDuration > 0 ? crossfadeDuration : 0.5;
    if (
      activeFadeDuration > 0 &&
      fadeOutRef.current &&
      !hasFadedOutRef.current &&
      audioElement.duration &&
      isFinite(audioElement.duration) &&
      audioElement.duration > activeFadeDuration * 2
    ) {
      const remaining = audioElement.duration - t;
      if (remaining <= activeFadeDuration && remaining > 0) {
        hasFadedOutRef.current = true;
        fadeOutRef.current(remaining);
      }
    } else if (
      hasFadedOutRef.current &&
      audioElement.duration &&
      audioElement.duration - t > activeFadeDuration * 2
    ) {
      // User peeche seek kare ya replay ho to volume wapas (fade-in)
      hasFadedOutRef.current = false;
      if (fadeInRef.current) {
        fadeInRef.current(0.25);
      }
    }

    if (
      currentSongRef.current &&
      lastStateRef.current.id === currentSongRef.current.id
    ) {
      lastStateRef.current.time = t;
      lastStateRef.current.duration =
        audioElement.duration || duration || lastStateRef.current.duration;
    }

    animFrameRef.current = requestAnimationFrame(syncTime);
  }, [audioElement, duration, setLocalTime, setBuffered, crossfadeDuration]);

  useEffect(() => {
    animFrameRef.current = requestAnimationFrame(syncTime);
    return () => cancelAnimationFrame(animFrameRef.current);
  }, [syncTime]);
}
