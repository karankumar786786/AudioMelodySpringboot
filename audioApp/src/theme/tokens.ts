/**
 * AudioMelody design system ke "tokens": rang, typography, spacing aur radius ki fixed values.
 * Har screen inhi ko use kare to poora app ek jaisa dikhta hai.
 */

export const colors = {
  // Background aur surfaces (redesign: violet-black, design/mobile/* dekho)
  background: "#0B0A10",
  surface: "#15131C",
  surfaceElevated: "#1E1B28",
  card: "#15131C",
  cardHover: "#1E1B28",
  cardHighlight: "#2A2638",

  // Glass aur overlays
  glass: "rgba(21, 19, 28, 0.78)",
  glassBorder: "rgba(255, 255, 255, 0.08)",
  glassBorderHover: "rgba(255, 255, 255, 0.16)",
  overlay: "rgba(0, 0, 0, 0.6)",
  modalBackdrop: "rgba(0, 0, 0, 0.8)",

  // Brand aur accent rang (redesign: safed accent, lavender secondary)
  primary: "#FFFFFF",
  primaryGlow: "rgba(255, 255, 255, 0.15)",
  primaryHover: "#F5F3FA",
  onPrimary: "#0B0A10",
  lavender: "#9B8CFF",
  like: "#FFFFFF",
  likeGlow: "rgba(255, 255, 255, 0.2)",

  // Text ke rang
  textPrimary: "#F5F3FA",
  textSecondary: "#B4AEC4",
  textMuted: "#7D7790",
  textDisabled: "#4F4961",

  // Borders aur dividers
  borderSubtle: "rgba(255, 255, 255, 0.08)",
  borderMedium: "rgba(255, 255, 255, 0.14)",
  divider: "rgba(255, 255, 255, 0.06)",

  // Status (success / error / warning)
  error: "#FF5470",
  warning: "#F5B544",
  success: "#3DD68C",
  info: "#5AA9FF",
} as const;

/**
 * Plus Jakarta Sans ke font families (root _layout me useFonts se load).
 * React Native me har weight alag family hai - fontWeight ki jagah inhe use karo.
 */
export const fonts = {
  regular: "PlusJakartaSans_400Regular",
  medium: "PlusJakartaSans_500Medium",
  semibold: "PlusJakartaSans_600SemiBold",
  bold: "PlusJakartaSans_700Bold",
  extrabold: "PlusJakartaSans_800ExtraBold",
} as const;

export const spacing = {
  xxs: 2,
  xs: 4,
  sm: 8,
  md: 12,
  lg: 16,
  xl: 20,
  xxl: 24,
  section: 32,
  side: 18,
} as const;

export const radii = {
  xs: 4,
  sm: 6,
  md: 10,
  lg: 14,
  xl: 18,
  xxl: 24,
  full: 9999,
} as const;

export const radius = radii;

export const typography = {
  hero: {
    fontSize: 32,
    fontFamily: fonts.extrabold,
    letterSpacing: -0.6,
  },
  headline: {
    fontSize: 24,
    fontFamily: fonts.bold,
    letterSpacing: -0.4,
  },
  title1: {
    fontSize: 18,
    fontFamily: fonts.bold,
    letterSpacing: -0.2,
  },
  title2: {
    fontSize: 16,
    fontFamily: fonts.semibold,
    letterSpacing: -0.1,
  },
  body1: {
    fontSize: 14,
    fontFamily: fonts.semibold,
  },
  body2: {
    fontSize: 13,
    fontFamily: fonts.regular,
  },
  caption: {
    fontSize: 11,
    fontFamily: fonts.medium,
    letterSpacing: 0.2,
  },
  micro: {
    fontSize: 10,
    fontFamily: fonts.semibold,
    letterSpacing: 0.4,
  },
} as const;

export const shadows = {
  sm: {
    shadowColor: "#000",
    shadowOffset: { width: 0, height: 2 },
    shadowOpacity: 0.25,
    shadowRadius: 3.84,
    elevation: 2,
  },
  md: {
    shadowColor: "#000",
    shadowOffset: { width: 0, height: 4 },
    shadowOpacity: 0.35,
    shadowRadius: 6,
    elevation: 4,
  },
  lg: {
    shadowColor: "#000",
    shadowOffset: { width: 0, height: 8 },
    shadowOpacity: 0.5,
    shadowRadius: 12,
    elevation: 8,
  },
  primaryGlow: {
    shadowColor: "#FFFFFF",
    shadowOffset: { width: 0, height: 4 },
    shadowOpacity: 0.4,
    shadowRadius: 10,
    elevation: 6,
  },
} as const;

