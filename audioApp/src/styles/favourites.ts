/** Liked Songs screen ke StyleSheet styles. */
import { StyleSheet } from "react-native";
import { fonts } from "@/theme";

export const favouriteStyles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: "#0B0A10",
  },
  center: {
    flex: 1,
    alignItems: "center",
    justifyContent: "center",
  },

  header: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingHorizontal: 18,
    paddingTop: 14,
    paddingBottom: 20,
    gap: 16,
  },
  headerText: {
    flex: 1,
  },
  title: {
    fontSize: 32,
    fontFamily: fonts.extrabold,
    color: "#FFFFFF",
    letterSpacing: -0.8,
    marginBottom: 4,
  },
  subtitle: {
    fontSize: 14,
    fontFamily: fonts.regular,
    color: "#B4AEC4",
  },
  playButton: {
    width: 56,
    height: 56,
    borderRadius: 28,
    backgroundColor: "#FFFFFF",
    alignItems: "center",
    justifyContent: "center",
  },

  empty: {
    alignItems: "center",
    paddingTop: 72,
    paddingHorizontal: 32,
  },
  emptyTitle: {
    fontSize: 20,
    fontFamily: fonts.extrabold,
    color: "#FFFFFF",
    marginTop: 16,
    marginBottom: 6,
  },
  emptyText: {
    fontSize: 14,
    fontFamily: fonts.regular,
    color: "#B4AEC4",
    textAlign: "center",
    lineHeight: 20,
    marginBottom: 24,
  },
  exploreButton: {
    backgroundColor: "#FFFFFF",
    paddingHorizontal: 28,
    paddingVertical: 13,
    borderRadius: 999,
  },
  exploreButtonText: {
    color: "#0B0A10",
    fontSize: 15,
    fontFamily: fonts.bold,
  },

  footerLoader: {
    paddingVertical: 20,
    alignItems: "center",
  },
});