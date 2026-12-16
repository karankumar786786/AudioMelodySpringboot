/** User playlist screen ke StyleSheet styles. */
import { StyleSheet } from "react-native";
import { fonts } from "@/theme";

export const userPlaylistDetailStyles = StyleSheet.create({
  container: { flex: 1, backgroundColor: "#0B0A10" },
  centerContainer: {
    flex: 1,
    backgroundColor: "#0B0A10",
    alignItems: "center",
    justifyContent: "center",
  },

  topBar: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingHorizontal: 12,
    paddingBottom: 6,
    backgroundColor: "#0B0A10",
  },
  topBarActions: { flexDirection: "row", alignItems: "center" },
  iconButton: {
    width: 42,
    height: 42,
    borderRadius: 21,
    alignItems: "center",
    justifyContent: "center",
  },

  header: { paddingTop: 8, paddingBottom: 18 },
  coverWrap: { alignItems: "center", marginBottom: 24 },
  titleRow: {
    flexDirection: "row",
    alignItems: "center",
    paddingHorizontal: 18,
    gap: 16,
  },
  titleText: { flex: 1 },
  title: {
    fontSize: 28,
    fontFamily: fonts.extrabold,
    color: "#FFFFFF",
    letterSpacing: -0.7,
    marginBottom: 5,
  },
  metaRow: { flexDirection: "row", alignItems: "center" },
  meta: { fontSize: 13, color: "#B4AEC4", flexShrink: 1 },
  playButton: {
    width: 56,
    height: 56,
    borderRadius: 28,
    backgroundColor: "#FFFFFF",
    alignItems: "center",
    justifyContent: "center",
  },

  empty: { alignItems: "center", paddingTop: 40, paddingHorizontal: 32 },
  emptyTitle: {
    fontSize: 18,
    fontFamily: fonts.extrabold,
    color: "#FFFFFF",
    marginTop: 14,
    marginBottom: 6,
  },
  emptyText: {
    fontSize: 14,
    fontFamily: fonts.regular,
    color: "#B4AEC4",
    textAlign: "center",
    lineHeight: 20,
  },
  songsLoading: { paddingVertical: 32, alignItems: "center" },
  footerLoader: { paddingVertical: 20, alignItems: "center" },
});