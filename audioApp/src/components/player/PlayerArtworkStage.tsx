/** Song screen ka artwork wala hissa. */
import { View, Animated } from "react-native";
import { Image } from "expo-image";
import { songStyles as styles } from "@/styles";

/** Props. */
export interface PlayerArtworkStageProps {
  visible: boolean;
  posterUrl?: string;
  scale: Animated.Value;
}

/** Beech me 1:1 artwork, pause pe thoda chhota. Chhupa ho tab bhi jagah rakhta hai. */
export function PlayerArtworkStage({ visible, posterUrl, scale }: PlayerArtworkStageProps) {
  return (
    <View style={styles.artworkStageBox} pointerEvents={visible ? "auto" : "none"}>
      {visible ? (
        <View style={styles.artworkShadowContainer}>
          <Animated.View style={[styles.artworkWrapper, { transform: [{ scale }] }]}>
            <Image
              source={{ uri: posterUrl }}
              style={styles.artworkImage}
              contentFit="cover"
              transition={200}
              cachePolicy="memory"
            />
          </Animated.View>
        </View>
      ) : null}
    </View>
  );
}
