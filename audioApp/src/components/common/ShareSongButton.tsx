/** Gaana share karne ka button. */
import React, { memo } from "react";
import { StyleProp, TouchableOpacity, ViewStyle } from "react-native";
import { Ionicons } from "@expo/vector-icons";
import { useSelector } from "react-redux";
import { useGlobalSearchParams } from "expo-router";
import { useQueryClient } from "@tanstack/react-query";
import type { AppState } from "@/store";
import type { Song } from "@/types";
import { shareSong } from "@/utils/shareSong";
import { hapticFeedback } from "@/utils/haptics";

/** Share ke zaroori fields. */
type ShareableSong = Pick<Song, "id" | "title" | "artistName" | "imageKey">;

/** Props. */
interface ShareSongButtonProps {
  /**
   * Share karne wala gaana. Na diya ho (player top bar) to player screen jo gaana dikha raha hai
   * wo dhoondta hai: route ka song id - abhi ke gaane, queue,
   * phir cached ["song", id] query se; na mile to abhi wala gaana.
   */
  song?: ShareableSong | null;
  size?: number;
  color?: string;
  style?: StyleProp<ViewStyle>;
}

/** Share button component. */
export const ShareSongButton = memo(function ShareSongButton({
  song,
  size = 20,
  color = "#FFFFFF",
  style,
}: ShareSongButtonProps) {
  const queryClient = useQueryClient();
  const { id: routeId } = useGlobalSearchParams<{ id?: string }>();
  const currentSong = useSelector((state: AppState) => state.player.currentSong);
  const queue = useSelector((state: AppState) => state.queue.queue);

  /** Kaunsa gaana share karna (upar ka tareeka). */
  const resolveSong = (): ShareableSong | null | undefined => {
    if (song) return song;
    const id = typeof routeId === "string" ? routeId : undefined;
    if (id) {
      if (currentSong && String(currentSong.id) === id) return currentSong;
      const queued = queue?.find((s: Song) => String(s.id) === id);
      if (queued) return queued;
      const cached = queryClient.getQueryData<Song>(["song", id]);
      if (cached?.id) return cached;
    }
    return currentSong;
  };

  if (!song?.id && !currentSong?.id && !routeId) return null;

  return (
    <TouchableOpacity
      style={style}
      hitSlop={12}
      activeOpacity={0.75}
      accessibilityRole="button"
      accessibilityLabel={song?.title ? `Share ${song.title}` : "Share song"}
      onPress={(e) => {
        e.stopPropagation?.();
        hapticFeedback.light();
        shareSong(resolveSong());
      }}
    >
      <Ionicons name="share-outline" size={size} color={color} />
    </TouchableOpacity>
  );
});
