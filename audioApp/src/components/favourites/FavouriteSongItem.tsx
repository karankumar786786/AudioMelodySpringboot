/** Liked songs list ki ek row. */
import React from "react";
import { View, Text, StyleSheet, TouchableOpacity } from "react-native";
import { Image } from "expo-image";
import { Ionicons } from "@expo/vector-icons";
import { Song } from "@/types";
import { getImageUrl } from "@/utils/imageUtils";
import { formatDuration, formatSongSubtitle } from "@/utils/formatUtils";
import { ShareSongButton } from "@/components/common/ShareSongButton";
import { fonts } from "@/theme";

/** Props. */
interface FavouriteSongItemProps {
  song: Song;
  index?: number;
  isActive?: boolean;
  isPlaying?: boolean;
  onPress: () => void;
  onRemove: () => void;
}

/** Row component. */
export function FavouriteSongItem({
  song,
  isActive = false,
  isPlaying = false,
  onPress,
  onRemove,
}: FavouriteSongItemProps) {
  const imageUrl = getImageUrl(song.imageKey, {
    width: 160,
    height: 160,
    focus: "auto",
    aspectRatio: "1-1",
  });

  return (
    <TouchableOpacity
      style={[styles.container, isActive && styles.containerActive]}
      onPress={onPress}
      activeOpacity={0.72}
    >
      <View style={styles.thumbnailContainer}>
        {imageUrl ? (
          <Image
            source={{ uri: imageUrl }}
            style={styles.thumbnail}
            contentFit="cover"
            transition={150}
            cachePolicy="memory"
          />
        ) : (
          <View style={styles.fallback}>
            <Ionicons name="musical-note" size={20} color="#7D7790" />
          </View>
        )}
        {isActive ? (
          <View style={styles.activeOverlay}>
            <Ionicons name={isPlaying ? "volume-high" : "pause"} size={18} color="#FFFFFF" />
          </View>
        ) : null}
      </View>

      <View style={styles.info}>
        <Text style={styles.title} numberOfLines={1}>
          {song.title}
        </Text>
        <Text style={styles.subtitle} numberOfLines={1}>
          {formatSongSubtitle(song.artistName, song.album, song.genre)}
        </Text>
      </View>

      <Text style={styles.duration}>{formatDuration(song.duration)}</Text>

      <ShareSongButton song={song} size={18} color="#B4AEC4" style={styles.shareButton} />

      {/* Unlike */}
      <TouchableOpacity
        accessibilityRole="button"
        style={styles.heartButton}
        onPress={(e) => {
          e.stopPropagation?.();
          onRemove();
        }}
        hitSlop={{ top: 12, bottom: 12, left: 12, right: 12 }}
        accessibilityLabel="Remove from liked songs"
      >
        <Ionicons name="heart" size={22} color="#FFFFFF" />
      </TouchableOpacity>
    </TouchableOpacity>
  );
}

const styles = StyleSheet.create({
  shareButton: {
    paddingHorizontal: 8,
    paddingVertical: 4,
  },
  container: {
    flexDirection: "row",
    alignItems: "center",
    paddingHorizontal: 18,
    paddingVertical: 8,
  },
  containerActive: { backgroundColor: "#15131C" },
  thumbnailContainer: {
    width: 52,
    height: 52,
    borderRadius: 10,
    overflow: "hidden",
    backgroundColor: "#1E1B28",
    marginRight: 12,
  },
  thumbnail: { width: "100%", height: "100%" },
  fallback: {
    width: "100%",
    height: "100%",
    alignItems: "center",
    justifyContent: "center",
  },
  activeOverlay: {
    ...StyleSheet.absoluteFill,
    backgroundColor: "rgba(0, 0, 0, 0.55)",
    alignItems: "center",
    justifyContent: "center",
  },
  info: { flex: 1, paddingRight: 10 },
  title: { fontSize: 15, fontFamily: fonts.semibold, color: "#FFFFFF", marginBottom: 3 },
  subtitle: { fontSize: 12.5, color: "#B4AEC4" },
  duration: { fontSize: 12, color: "#B4AEC4", marginRight: 10 },
  heartButton: { padding: 6 },
});