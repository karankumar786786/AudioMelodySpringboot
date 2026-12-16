/** Search screen ke StyleSheet styles. */
import { StyleSheet } from "react-native";
import { fonts } from "@/theme";

export const searchStyles = StyleSheet.create({
  safeArea: { flex: 1, backgroundColor: "#0B0A10" },
  scroll: { flex: 1 },

  header: {
    paddingHorizontal: 18,
    paddingTop: 14,
    paddingBottom: 10,
  },
  screenTitle: {
    fontSize: 32,
    fontFamily: fonts.extrabold,
    color: "#FFFFFF",
    letterSpacing: -0.8,
    marginBottom: 14,
  },
  searchBar: {
    flexDirection: "row",
    alignItems: "center",
    backgroundColor: "#141414",
    borderRadius: 26,
    paddingHorizontal: 16,
    height: 50,
  },
  searchIcon: { marginRight: 10 },
  searchInput: {
    flex: 1,
    height: "100%",
    color: "#FFFFFF",
    fontSize: 16,
    fontFamily: fonts.regular,
  },
  searchSpinner: { marginRight: 6 },
  clearButton: { padding: 4, marginLeft: 2 },

  section: { marginBottom: 26 },
  padded: { paddingHorizontal: 18 },
  sectionHeaderRow: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
    paddingHorizontal: 18,
  },
  sectionTitle: {
    fontSize: 21,
    fontFamily: fonts.extrabold,
    color: "#FFFFFF",
    letterSpacing: -0.3,
    marginBottom: 12,
  },
  linkText: {
    color: "#FFFFFF",
    fontSize: 13,
    fontFamily: fonts.semibold,
    textDecorationLine: "underline",
    marginBottom: 12,
  },

  genresGrid: {
    flexDirection: "row",
    flexWrap: "wrap",
    gap: 12,
    paddingHorizontal: 18,
  },
  horizontalRow: { paddingHorizontal: 18 },

  center: {
    flex: 1,
    alignItems: "center",
    justifyContent: "center",
    paddingHorizontal: 36,
  },
  noResultsTitle: {
    fontSize: 18,
    fontFamily: fonts.extrabold,
    color: "#FFFFFF",
    marginTop: 16,
    textAlign: "center",
  },
  noResultsText: {
    fontSize: 14,
    fontFamily: fonts.regular,
    color: "#B4AEC4",
    marginTop: 8,
    textAlign: "center",
    lineHeight: 20,
  },

  userPlaylistRow: {
    flexDirection: "row",
    alignItems: "center",
    paddingHorizontal: 18,
    paddingVertical: 8,
  },
  userPlaylistInfo: { flex: 1 },
  userPlaylistName: {
    color: "#FFFFFF",
    fontSize: 15,
    fontFamily: fonts.semibold,
    marginBottom: 3,
  },
  userPlaylistMeta: { color: "#B4AEC4", fontSize: 12.5 },
  subSectionTitle: {
    fontSize: 12,
    fontFamily: fonts.bold,
    color: "#B4AEC4",
    textTransform: "uppercase",
    letterSpacing: 0.6,
    marginBottom: 6,
    marginTop: 10,
    paddingHorizontal: 18,
  },
  trendingChipsContainer: {
    flexDirection: "row",
    flexWrap: "wrap",
    gap: 8,
    paddingHorizontal: 18,
    marginBottom: 16,
  },
  trendingChip: {
    flexDirection: "row",
    alignItems: "center",
    backgroundColor: "#161618",
    paddingVertical: 8,
    paddingHorizontal: 14,
    borderRadius: 20,
    borderWidth: 1,
    borderColor: "rgba(255, 255, 255, 0.08)",
  },
  trendingChipText: {
    color: "#FFFFFF",
    fontSize: 13,
    fontFamily: fonts.medium,
    marginLeft: 6,
  },
});