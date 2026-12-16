/** Search page pe genre ka rangeen card ("Browse all"). */
import React from "react";
import {
  Text,
  StyleSheet,
  TouchableOpacity,
  useWindowDimensions,
  StyleProp,
  ViewStyle,
} from "react-native";
import { Ionicons } from "@expo/vector-icons";
import { fonts } from "@/theme";

/** Genre card ka data (naam, rang, image). */
export interface GenreCategory {
  id: string;
  name: string;
  color: string;
  icon: keyof typeof Ionicons.glyphMap;
}

// Catalog ke asli genres, saade dabe hue rang (redesign: genre tiles bina images)
export const POPULAR_GENRES: GenreCategory[] = [
  { id: "bollywood", name: "Bollywood", color: "#3D5A8A", icon: "film" },
  { id: "romantic", name: "Romantic", color: "#7A3552", icon: "heart" },
  { id: "indian-pop", name: "Indian Pop", color: "#6B5530", icon: "sparkles" },
  { id: "hip-hop", name: "Hip-Hop", color: "#2E6E57", icon: "mic" },
  { id: "punjabi", name: "Punjabi", color: "#8A4B2E", icon: "musical-notes" },
  { id: "indian-classical", name: "Indian Classical", color: "#4B3F86", icon: "library" },
  { id: "indie", name: "Indie", color: "#2F5F73", icon: "planet" },
  { id: "electronic", name: "Electronic", color: "#5B3A6E", icon: "pulse" },
];

/** Props. */
interface CategoryGenreCardProps {
  category: GenreCategory;
  onPress: () => void;
  style?: StyleProp<ViewStyle>;
}

/** Genre card component. */
export function CategoryGenreCard({
  category,
  onPress,
  style,
}: CategoryGenreCardProps) {
  const { width } = useWindowDimensions();
  // 2 column grid: left + right 18px padding (36px) + beech me 12px gap = 48px
  const cardWidth = Math.floor((width - 48) / 2);

  return (
    <TouchableOpacity
      style={[
        styles.card,
        { width: cardWidth, backgroundColor: category.color },
        style,
      ]}
      onPress={onPress}
      activeOpacity={0.82}
    >
      <Text style={styles.name} numberOfLines={2}>
        {category.name}
      </Text>
      <Ionicons
        name={category.icon}
        size={42}
        color="rgba(255, 255, 255, 0.32)"
        style={styles.icon}
      />
    </TouchableOpacity>
  );
}

const styles = StyleSheet.create({
  card: {
    height: 94,
    borderRadius: 12,
    padding: 14,
    justifyContent: "space-between",
    position: "relative",
    overflow: "hidden",
    elevation: 3,
  },
  name: {
    fontSize: 16,
    fontFamily: fonts.bold,
    color: "#FFFFFF",
    maxWidth: "75%",
  },
  icon: {
    position: "absolute",
    right: 8,
    bottom: 6,
    transform: [{ rotate: "15deg" }],
  },
});

