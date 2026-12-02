/** Ek short ka video player. */
import React, { useEffect, useMemo, useRef } from "react";
import { StyleSheet } from "react-native";
import { useVideoPlayer, VideoView } from "expo-video";
import { useEvent } from "expo";
import { Short, shortMediaUrl } from "@/service/shortsService";

/** Props. */
interface Props {
  short: Short;
  /** Ye wahi short hai jo screen pe hai: awaaz ke saath bajta hai. */
  active: boolean;
  /** Agla short: buffer hua par ruka hua - swipe karte hi turant chale. */
  preload: boolean;
  paused: boolean;
  onProgress?: (positionMs: number, durationMs: number) => void;
  /** Samne se hatne par kitni der dekha gaya wo batata hai. */
  onWatched?: (watchedMs: number) => void;
}

/**
 * Ek short ka video apne audio ke saath (HLS). Canvas background loop ke ulat ye
 * chup nahi hai; sirf active item bajta hai.
 */
export function ShortVideo({ short, active, preload, paused, onProgress, onWatched }: Props) {
  const source = useMemo(() => ({ uri: shortMediaUrl(short.hlsKey) }), [short.hlsKey]);
  const player = useVideoPlayer(source, (p) => {
    p.loop = true;
    p.muted = false;
    p.staysActiveInBackground = false;
    p.showNowPlayingNotification = false;
    p.timeUpdateEventInterval = 0.25;
  });
  const watchedSince = useRef<number | null>(null);
  const watchedMs = useRef(0);

  useEffect(() => {
    if (active && !paused) {
      player.play();
      watchedSince.current = Date.now();
    } else {
      player.pause();
      if (watchedSince.current != null) {
        watchedMs.current += Date.now() - watchedSince.current;
        watchedSince.current = null;
      }
    }
  }, [active, paused, player]);

  // Short screen se hate to dekhne ka time batao, phir 0 se shuru.
  useEffect(() => {
    if (!active && watchedMs.current > 0) {
      onWatched?.(watchedMs.current);
      watchedMs.current = 0;
      try {
        player.currentTime = 0;
      } catch {}
    }
  }, [active, onWatched, player]);

  const time = useEvent(player, "timeUpdate");
  useEffect(() => {
    if (active && time && onProgress) {
      onProgress(time.currentTime * 1000, (player.duration || (short.durationMs ?? 0) / 1000) * 1000);
    }
  }, [active, time, onProgress, player, short.durationMs]);

  if (!active && !preload) return null;
  return (
    <VideoView
      player={player}
      style={StyleSheet.absoluteFill}
      contentFit="cover"
      nativeControls={false}
      allowsPictureInPicture={false}
    />
  );
}
