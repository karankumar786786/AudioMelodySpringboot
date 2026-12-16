/** Artist screen ke StyleSheet styles. */
import { StyleSheet, Dimensions } from "react-native";
import { fonts } from "@/theme";
const SIDE = 18;

const { width: SCREEN_WIDTH } = Dimensions.get("window");
const HERO_HEIGHT = 480;

export const artistDetailStyles = StyleSheet.create({
  container: { flex: 1, backgroundColor: "#0B0A10" },
  floatingNav: {
    position: "absolute",
    left: SIDE,
    right: SIDE,
    zIndex: 20,
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
  },
  floatingButton: {
    width: 38,
    height: 38,
    borderRadius: 19,
    backgroundColor: "rgba(0, 0, 0, 0.5)",
    borderWidth: 1,
    borderColor: "rgba(255, 255, 255, 0.14)",
    justifyContent: "center",
    alignItems: "center",
  },
  loadingContainer: {
    flex: 1,
    backgroundColor: "#0B0A10",
    justifyContent: "center",
    alignItems: "center",
  },
  loadingText: { color: "#B4AEC4", fontSize: 14, marginTop: 12 },
  listContent: { paddingTop: 0, paddingBottom: 40 },
  headerContainer: { marginBottom: 8 },
  heroImageWrapper: {
    width: SCREEN_WIDTH,
    height: HERO_HEIGHT,
    position: "relative",
    backgroundColor: "#15131C",
  },
  heroImage: { width: "100%", height: "100%" },
  fallbackHero: {
    width: "100%",
    height: "100%",
    backgroundColor: "#15131C",
    justifyContent: "center",
    alignItems: "center",
  },

  heroTextContainer: {
    position: "absolute",
    bottom: 18,
    left: SIDE,
    right: SIDE,
  },
  verifiedRow: {
    flexDirection: "row",
    alignItems: "center",
    gap: 6,
    marginBottom: 6,
  },
  verifiedText: { color: "#FFFFFF", fontSize: 12, fontFamily: fonts.semibold },
  artistName: {
    color: "#FFFFFF",
    fontSize: 38,
    fontFamily: fonts.extrabold,
    letterSpacing: -1,
    lineHeight: 42,
  },
  followersText: {
    color: "rgba(255, 255, 255, 0.7)",
    fontSize: 13,
    fontFamily: fonts.medium,
    marginTop: 6,
  },
  heroActions: {
    flexDirection: "row",
    alignItems: "center",
    gap: 10,
    marginTop: 16,
  },
  followButton: {
    paddingHorizontal: 20,
    paddingVertical: 10,
    borderRadius: 999,
    borderWidth: 1,
    borderColor: "#FFFFFF",
    backgroundColor: "#FFFFFF",
  },
  followingButton: {
    borderColor: "#2A2638",
    backgroundColor: "#15131C",
  },
  followButtonText: { color: "#0B0A10", fontSize: 13, fontFamily: fonts.bold },
  followingButtonText: { color: "#FFFFFF" },
  playButton: {
    width: 48,
    height: 48,
    borderRadius: 24,
    backgroundColor: "#FFFFFF",
    justifyContent: "center",
    alignItems: "center",
    marginLeft: "auto",
  },

  sectionHeadingRow: {
    paddingHorizontal: SIDE,
    paddingTop: 16,
    paddingBottom: 6,
  },
  sectionHeading: {
    color: "#FFFFFF",
    fontSize: 21,
    fontFamily: fonts.extrabold,
    letterSpacing: -0.3,
  },
  footerContainer: { paddingVertical: 16, paddingHorizontal: SIDE },
  footerLoader: { paddingVertical: 16, alignItems: "center" },
  emptyContainer: { paddingVertical: 40, alignItems: "center" },
  emptyText: { color: "#7D7790", fontSize: 14, marginTop: 10 },
  songsLoadingContainer: { paddingVertical: 32, alignItems: "center" },
});