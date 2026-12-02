/** Scroll screens ke neeche kitni padding chahiye taaki content tab bar / miniplayer ke peeche na chhupe. */
import { Platform } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { useSelector } from "react-redux";
import { AppState } from "@/store/hook";

const MINI_PLAYER_HEIGHT = 70;
const DEFAULT_GAP = 8;

/** Options. */
interface UseBottomBarSpacingOptions {
  /**
   * Content ke aakhir aur miniplayer / tab bar ke upar ke beech extra jagah.
   * Default 8px.
   */
  gap?: number;
  /**
   * Scroll view ke aakhri item me pehle se bottom margin ho (jaise `marginBottom: 28`),
   * to yahan batao - paddingBottom se ghata denge, double jagah nahi banegi.
   */
  hasMarginBottom?: number;
}

/** Output: { bottomSpace, tabHeight, hasMiniPlayer, insets } - bottomSpace me miniplayer (dikh raha ho to) ki height bhi judi hai. */
export function useBottomBarSpacing(options?: UseBottomBarSpacingOptions) {
  const insets = useSafeAreaInsets();
  const currentSong = useSelector((state: AppState) => state.player.currentSong);

  // NativeTabs ki height - (tabs)/_layout.tsx ke TabLayout jaisi hi
  const tabHeight = Platform.OS === "ios" ? 49 + insets.bottom : 80 + insets.bottom;
  const hasMiniPlayer = Boolean(currentSong);
  const miniPlayerHeight = hasMiniPlayer ? MINI_PLAYER_HEIGHT : 0;

  const gap = options?.gap ?? DEFAULT_GAP;
  const existingMargin = options?.hasMarginBottom ?? 0;

  // Kitni padding chahiye taaki neeche tak scroll karne par:
  // (existingMargin + paddingBottom) = tabHeight + miniPlayerHeight + gap
  const bottomSpace = Math.max(
    insets.bottom,
    tabHeight + miniPlayerHeight + gap - existingMargin
  );

  return {
    bottomSpace,
    tabHeight,
    hasMiniPlayer,
    insets,
  };
}

