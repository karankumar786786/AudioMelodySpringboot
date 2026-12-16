/** Lyrics screen ke StyleSheet styles. */
import { StyleSheet, Dimensions } from "react-native";
import { fonts } from "@/theme";

const { width: SCREEN_WIDTH } = Dimensions.get("window");
const SIDE = 18;

export const lyricsStyles = StyleSheet.create({
  root: { flex: 1, backgroundColor: "#0B0A10" },
  ambientImage: {
    ...StyleSheet.absoluteFill,
    opacity: 0.65,
    transform: [{ scale: 1.2 }],
  },
  container: { flex: 1, justifyContent: "space-between" },

  header: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingHorizontal: SIDE,
    paddingTop: 12,
    paddingBottom: 8,
  },
  headerBtn: {
    width: 40,
    height: 40,
    borderRadius: 20,
    backgroundColor: "rgba(0, 0, 0, 0.45)",
    borderWidth: 1,
    borderColor: "rgba(255, 255, 255, 0.15)",
    justifyContent: "center",
    alignItems: "center",
  },
  headerTitleGroup: { flex: 1, alignItems: "center", paddingHorizontal: 12 },
  headerSubtitleLabel: {
    color: "rgba(255, 255, 255, 0.45)",
    fontSize: 10,
    fontFamily: fonts.bold,
    letterSpacing: 1,
    textTransform: "uppercase",
    marginBottom: 2,
  },
  headerTrackTitle: {
    color: "#FFFFFF",
    fontSize: 16,
    fontFamily: fonts.extrabold,
    letterSpacing: -0.3,
  },
  headerArtist: { color: "rgba(255, 255, 255, 0.65)", fontSize: 13, marginTop: 2 },

  lyricsBody: { flex: 1, position: "relative" },
  scrollList: { paddingHorizontal: SIDE + 6 },
  lyricLineContainer: {
    paddingVertical: 14,
    paddingHorizontal: 0,
  },
  // Baaki lines dheemi; abhi wali line saaf safed aur bold
  lyricLineText: {
    color: "rgba(255, 255, 255, 0.32)",
    fontSize: 27,
    fontFamily: fonts.extrabold,
    letterSpacing: -0.5,
    lineHeight: 38,
  },
  lyricLineTextPast: {
    color: "rgba(255, 255, 255, 0.52)",
  },
  lyricLineTextActive: {
    color: "#FFFFFF",
    fontSize: 29,
    fontFamily: fonts.regular,
    lineHeight: 40,
  },
  plainLyricsText: {
    color: "rgba(255, 255, 255, 0.88)",
    fontSize: 21,
    lineHeight: 34,
    fontFamily: fonts.semibold,
    letterSpacing: -0.2,
    textAlign: "left",
  },

  centerState: {
    flex: 1,
    justifyContent: "center",
    alignItems: "center",
    paddingHorizontal: 32,
  },
  loadingText: { color: "#B4AEC4", fontSize: 15, marginTop: 16, fontFamily: fonts.medium },
  emptyTitle: {
    color: "#FFFFFF",
    fontSize: 20,
    fontFamily: fonts.extrabold,
    letterSpacing: -0.4,
    marginTop: 16,
  },
  emptySubtitle: {
    color: "#B4AEC4",
    fontSize: 14,
    fontFamily: fonts.regular,
    marginTop: 6,
    textAlign: "center",
  },

  // Tairta 'sync' button
  floatingSyncBtn: {
    position: "absolute",
    bottom: 20,
    alignSelf: "center",
    flexDirection: "row",
    alignItems: "center",
    gap: 6,
    backgroundColor: "#FFFFFF",
    paddingHorizontal: 18,
    paddingVertical: 10,
    borderRadius: 999,
    elevation: 8,
  },
  floatingSyncText: { color: "#0B0A10", fontSize: 13, fontFamily: fonts.extrabold },

  // Neeche poori chaudai ka playback dock
  playbackDock: {
    width: "100%",
    paddingTop: 14,
    paddingHorizontal: 20,
    borderWidth: 0,
    borderColor: "transparent",
    backgroundColor: "transparent",
  },
  progressRow: {
    flexDirection: "row",
    alignItems: "center",
    marginBottom: 10,
    gap: 10,
  },
  dockTimeText: {
    color: "rgba(255, 255, 255, 0.6)",
    fontSize: 11,
    fontFamily: fonts.regular,
    fontVariant: ["tabular-nums"],
    width: 38,
    textAlign: "center",
  },
  dockTrackTouchArea: {
    flex: 1,
    paddingVertical: 8,
    justifyContent: "center",
  },
  dockTrack: {
    height: 4,
    backgroundColor: "rgba(255, 255, 255, 0.16)",
    borderRadius: 2,
    overflow: "hidden",
  },
  dockTrackActive: {
    height: 6,
    borderRadius: 3,
  },
  dockFill: {
    height: "100%",
    backgroundColor: "#FFFFFF",
    borderRadius: 2,
  },
  controlsRow: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "center",
    gap: 38,
  },
  dockIconBtn: {
    width: 44,
    height: 44,
    borderRadius: 22,
    backgroundColor: "rgba(255, 255, 255, 0.08)",
    justifyContent: "center",
    alignItems: "center",
  },
  dockPlayBtn: {
    width: 56,
    height: 56,
    borderRadius: 28,
    backgroundColor: "#FFFFFF",
    justifyContent: "center",
    alignItems: "center",
    elevation: 4,
  },
});
