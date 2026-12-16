/** List me gaane ki ek row (cover, naam, artist, menu). */
import React from "react";
import { View, Text, StyleSheet, TouchableOpacity } from "react-native";
import { Image } from "expo-image";
import { Ionicons } from "@expo/vector-icons";
import { Song } from "@/types";
import { getImageUrl } from "@/utils/imageUtils";
import { formatDuration, formatSongSubtitle } from "@/utils/formatUtils";
import { hapticFeedback } from "@/utils/haptics";
import { splitHighlight } from "@/utils/lyricsMatch";
import { colors, radius, spacing, fonts } from "@/theme";

/** Props. */
interface SongRowItemProps {
  song: Song;
  index?: number;
  isActive?: boolean;
  isPlaying?: boolean;
  onPress: () => void;
  /** Algolia ka lyrics snippet (<em> tags ke saath); ho to teesri line me dikhta hai. */
  lyricsMatch?: string;
}

/** Song row component. */
export function SongRowItem({
  song,
  index,
  isActive = false,
  isPlaying = false,
  onPress,
  lyricsMatch,
}: SongRowItemProps) {
  const imageUrl = getImageUrl(song.imageKey, {
    width: 160,
    height: 160,
    focus: "auto",
    aspectRatio: "1-1",
  });

  /** Dabane par light haptic, phir onPress. */

  const handlePress = () => {
    hapticFeedback.light();
    onPress();
  };

  return (
    <TouchableOpacity
      style={[styles.container, isActive && styles.containerActive]}
      onPress={handlePress}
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
            <Ionicons name="musical-note" size={18} color={colors.textMuted} />
          </View>
        )}
        {isActive ? (
          <View style={styles.activeOverlay}>
            <Ionicons
              name={isPlaying ? "volume-high" : "pause"}
              size={18}
              color="#FFFFFF"
            />
          </View>
        ) : null}
      </View>

      <View style={styles.info}>
        <Text
          style={[styles.title, isActive && styles.titleActive]}
          numberOfLines={1}
        >
          {song.title}
        </Text>
        <Text style={styles.subtitle} numberOfLines={1}>
          {formatSongSubtitle(song.artistName, song.album)}
        </Text>
        {lyricsMatch ? (
          <View
            style={styles.lyricsRow}
            accessibilityLabel={`Matched lyrics: ${splitHighlight(lyricsMatch).map((p) => p.text).join("")}`}
          >
            <Ionicons name="musical-notes-outline" size={11} color="#B4AEC4" style={styles.lyricsIcon} />
            <Text style={styles.lyricsText} numberOfLines={1}>
              {splitHighlight(lyricsMatch).map((part, i) => (
                <Text key={i} style={part.highlighted ? styles.lyricsHighlight : undefined}>
                  {part.text}
                </Text>
              ))}
            </Text>
          </View>
        ) : null}
      </View>

      <Text style={[styles.duration, isActive && styles.durationActive]}>
        {formatDuration(song.duration)}
      </Text>
    </TouchableOpacity>
  );
}

const styles = StyleSheet.create({
  container: {
    flexDirection: "row",
    alignItems: "center",
    paddingHorizontal: spacing.side,
    paddingVertical: 9,
    borderRadius: radius.md,
  },
  containerActive: {
    backgroundColor: "rgba(255, 255, 255, 0.08)",
  },
  thumbnailContainer: {
    width: 48,
    height: 48,
    borderRadius: 10,
    overflow: "hidden",
    backgroundColor: "#1E1B28",
    marginRight: 12,
    position: "relative",
    borderWidth: 1,
    borderColor: "rgba(255, 255, 255, 0.06)",
  },
  thumbnail: {
    width: "100%",
    height: "100%",
  },
  fallback: {
    width: "100%",
    height: "100%",
    alignItems: "center",
    justifyContent: "center",
    backgroundColor: "#1E1B28",
  },
  activeOverlay: {
    ...StyleSheet.absoluteFill,
    backgroundColor: "rgba(0, 0, 0, 0.6)",
    alignItems: "center",
    justifyContent: "center",
  },
  info: {
    flex: 1,
    paddingRight: 12,
    justifyContent: "center",
  },
  title: {
    fontSize: 14.5,
    fontFamily: fonts.bold,
    letterSpacing: -0.2,
    color: "#FFFFFF",
    marginBottom: 2,
  },
  titleActive: {
    color: "#FFFFFF",
    fontFamily: fonts.extrabold,
  },
  subtitle: {
    fontSize: 12.5,
    color: "#B4AEC4",
    fontFamily: fonts.medium,
  },
  lyricsRow: {
    flexDirection: "row",
    alignItems: "center",
    marginTop: 3,
  },
  lyricsIcon: {
    marginRight: 4,
  },
  lyricsText: {
    flex: 1,
    fontSize: 12,
    fontFamily: fonts.regular,
    fontStyle: "italic",
    color: "#B4AEC4",
  },
  lyricsHighlight: {
    color: "#FFFFFF",
    fontFamily: fonts.bold,
    fontStyle: "normal",
  },
  duration: {
    fontSize: 12.5,
    color: "#B4AEC4",
    fontVariant: ["tabular-nums"],
    fontFamily: fonts.medium,
  },
  durationActive: {
    color: "#FFFFFF",
    fontFamily: fonts.semibold,
  },
});
