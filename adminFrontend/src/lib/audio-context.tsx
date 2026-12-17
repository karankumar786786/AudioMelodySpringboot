/** Admin UI ka audio preview context (ek <audio> element). */
"use client";

import type React from "react";
import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useRef,
  useState,
} from "react";

const S3_BASE_URL =
  process.env.NEXT_PUBLIC_S3_BASE_URL ||
  "https://br-fancy-forest-bixci2t8.storage.c-5.ap-southeast-1.aws.neon.tech/one-melody-production";

/** ActiveTrack ka shape. */
export interface ActiveTrack {
  id: string;
  title: string;
  artistName?: string;
  songKey?: string;
  imageKey?: string;
  videoKey?: string;
  duration?: number;
  audioUrl?: string;
}

/** AudioContextType ka shape. */
interface AudioContextType {
  currentTrack: ActiveTrack | null;
  isPlaying: boolean;
  currentTime: number;
  duration: number;
  volume: number;
  isCanvasOpen: boolean;
  playTrack: (track: ActiveTrack) => void;
  pauseTrack: () => void;
  resumeTrack: () => void;
  togglePlay: () => void;
  seekTo: (timeSeconds: number) => void;
  setVolume: (vol: number) => void;
  setIsCanvasOpen: (open: boolean) => void;
  stopTrack: () => void;
}

const AudioContext = createContext<AudioContextType | undefined>(undefined);

/** AudioProvider component (kaam upar file header me). */
export function AudioProvider({ children }: { children: React.ReactNode }) {
  const [currentTrack, setCurrentTrack] = useState<ActiveTrack | null>(null);
  const [isPlaying, setIsPlaying] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [volume, setVolumeState] = useState(0.8);
  const [isCanvasOpen, setIsCanvasOpen] = useState(false);

  const audioRef = useRef<HTMLAudioElement | null>(null);

  // Audio element banao
  // biome-ignore lint/correctness/useExhaustiveDependencies: element ek hi baar banta hai; volume apne effect se lagta hai
  useEffect(() => {
    if (typeof window === "undefined") return;
    const audio = new Audio();
    audio.volume = volume;
    audioRef.current = audio;

    /** Event: time badla. */
    const handleTimeUpdate = () => {
      setCurrentTime(audio.currentTime);
    };

    /** Event: duration aayi. */
    const handleLoadedMetadata = () => {
      if (audio.duration && !Number.isNaN(audio.duration)) {
        setDuration(audio.duration);
      }
    };

    /** Event: khatam. */
    const handleEnded = () => {
      setIsPlaying(false);
      setCurrentTime(0);
    };

    /** Event: bajna shuru. */
    const handlePlay = () => setIsPlaying(true);
    /** Event: ruka. */
    const handlePause = () => setIsPlaying(false);

    audio.addEventListener("timeupdate", handleTimeUpdate);
    audio.addEventListener("loadedmetadata", handleLoadedMetadata);
    audio.addEventListener("ended", handleEnded);
    audio.addEventListener("play", handlePlay);
    audio.addEventListener("pause", handlePause);

    return () => {
      audio.pause();
      audio.removeEventListener("timeupdate", handleTimeUpdate);
      audio.removeEventListener("loadedmetadata", handleLoadedMetadata);
      audio.removeEventListener("ended", handleEnded);
      audio.removeEventListener("play", handlePlay);
      audio.removeEventListener("pause", handlePause);
    };
  }, []);

  /** Track ka chalne layak URL (key ho to S3 ka master.m3u8). */
  const resolveStreamUrl = (track: ActiveTrack): string => {
    if (track.audioUrl) return track.audioUrl;
    if (track.songKey) {
      // Agar .mp3 se khatam ya poora URL ho
      if (track.songKey.startsWith("http")) return track.songKey;
      return `${S3_BASE_URL}/${track.songKey}/master.m3u8`;
    }
    return "";
  };

  // biome-ignore lint/correctness/useExhaustiveDependencies: resolveStreamUrl sirf apna argument aur ek constant padhta hai
  const playTrack = useCallback((track: ActiveTrack) => {
    setCurrentTrack(track);
    const url = resolveStreamUrl(track);
    if (!url || !audioRef.current) return;

    audioRef.current.src = url;
    audioRef.current.load();
    audioRef.current
      .play()
      .then(() => setIsPlaying(true))
      .catch((err) => {
        console.warn(
          "Autoplay was prevented or audio format requires HLS",
          err,
        );
        // Track active rakho - admin info dekh sake aur khud play daba sake
      });

    if (track.duration) {
      setDuration(
        track.duration > 10000 ? track.duration / 1000 : track.duration,
      );
    }
  }, []);

  const pauseTrack = useCallback(() => {
    if (audioRef.current) {
      audioRef.current.pause();
      setIsPlaying(false);
    }
  }, []);

  const resumeTrack = useCallback(() => {
    if (audioRef.current) {
      audioRef.current.play().catch(() => {});
      setIsPlaying(true);
    }
  }, []);

  const togglePlay = useCallback(() => {
    if (isPlaying) {
      pauseTrack();
    } else {
      resumeTrack();
    }
  }, [isPlaying, pauseTrack, resumeTrack]);

  const seekTo = useCallback((timeSeconds: number) => {
    if (audioRef.current) {
      audioRef.current.currentTime = timeSeconds;
      setCurrentTime(timeSeconds);
    }
  }, []);

  const setVolume = useCallback((vol: number) => {
    const clamped = Math.max(0, Math.min(1, vol));
    setVolumeState(clamped);
    if (audioRef.current) {
      audioRef.current.volume = clamped;
    }
  }, []);

  const stopTrack = useCallback(() => {
    if (audioRef.current) {
      audioRef.current.pause();
      audioRef.current.src = "";
    }
    setCurrentTrack(null);
    setIsPlaying(false);
    setCurrentTime(0);
    setIsCanvasOpen(false);
  }, []);

  return (
    <AudioContext.Provider
      value={{
        currentTrack,
        isPlaying,
        currentTime,
        duration,
        volume,
        isCanvasOpen,
        playTrack,
        pauseTrack,
        resumeTrack,
        togglePlay,
        seekTo,
        setVolume,
        setIsCanvasOpen,
        stopTrack,
      }}
    >
      {children}
    </AudioContext.Provider>
  );
}

/** useAudio hook. */
export function useAudio() {
  const context = useContext(AudioContext);
  if (!context) {
    throw new Error("useAudio must be used within an AudioProvider");
  }
  return context;
}
