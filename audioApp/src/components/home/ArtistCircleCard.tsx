/** Artist ka gol photo wala card. */
import React from "react";
import { View, Text, StyleSheet, TouchableOpacity } from "react-native";
import { Image } from "expo-image";
import { Ionicons } from "@expo/vector-icons";
import { Artist } from "@/types";
import { getImageUrl } from "@/utils/imageUtils";
import { formatFollowerCount } from "@/utils/formatUtils";
import { hapticFeedback } from "@/utils/haptics";
import { colors, shadows, fonts } from "@/theme";

/** Props. */
interface ArtistCircleCardProps {
  artist: Artist;
  onPress: () => void;
}

/** Artist card component. */
export function ArtistCircleCard({ artist, onPress }: ArtistCircleCardProps) {
  const imageUrl = getImageUrl(artist.coverImageKey, {
    width: 300,
    height: 300,
    focus: "auto",
    aspectRatio: "1-1",
  });

  /** Dabane par light haptic, phir onPress. */

  const handlePress = () => {
    hapticFeedback.light();
    onPress();
  };

  const subtitle =
    artist.followersCount && artist.followersCount > 0
      ? formatFollowerCount(artist.followersCount, true)
      : "Artist";

  return (
    <TouchableOpacity
      style={styles.container}
      onPress={handlePress}
      activeOpacity={0.78}
    >
      <View style={styles.avatarWrapper}>
        {imageUrl ? (
          <Image
            source={{ uri: imageUrl }}
            style={styles.avatar}
            contentFit="cover"
            transition={150}
            cachePolicy="memory"
          />
        ) : (
          <View style={[styles.avatar, styles.fallback]}>
            <Ionicons name="person" size={40} color={colors.textMuted} />
          </View>
        )}
      </View>
      <Text style={styles.name} numberOfLines={1}>
        {artist.name}
      </Text>
      <Text style={styles.followersText} numberOfLines={1}>
        {subtitle}
      </Text>
    </TouchableOpacity>
  );
}

const styles = StyleSheet.create({
  container: {
    width: 106,
    marginRight: 15,
    alignItems: "center",
  },
  avatarWrapper: {
    width: 102,
    height: 102,
    borderRadius: 51,
    backgroundColor: "#1E1B28",
    overflow: "hidden",
    marginBottom: 8,
    borderWidth: 1,
    borderColor: "rgba(255, 255, 255, 0.08)",
    ...shadows.sm,
  },
  avatar: {
    width: "100%",
    height: "100%",
  },
  fallback: {
    alignItems: "center",
    justifyContent: "center",
    backgroundColor: "#1E1B28",
  },
  name: {
    color: "#FFFFFF",
    fontSize: 13.5,
    fontFamily: fonts.bold,
    letterSpacing: -0.2,
    textAlign: "center",
    width: "100%",
    marginBottom: 2,
  },
  followersText: {
    color: "#B4AEC4",
    fontSize: 11.5,
    fontFamily: fonts.medium,
    textAlign: "center",
  },
});
