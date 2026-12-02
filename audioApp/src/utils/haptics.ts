/** Haptic feedback helpers. */
import * as Haptics from "expo-haptics";
import { Platform, Vibration } from "react-native";

/**
 * Haptic (vibration se feel) feedback ka helper.
 * - iOS: expo-haptics se Apple ka Taptic Engine (bahut saaf feel).
 * - Android: vibration motor ke chhote pulses
 *   aur expo-haptics dono - taaki har company ke phone (Samsung, Xiaomi, Pixel, OnePlus) pe feel ho.
 */
export const hapticFeedback = {
  /** Halka click: navigation, tab badalna, list item dabana */
  light: async () => {
    if (Platform.OS === "web") return;
    if (Platform.OS === "android") {
      try {
        Vibration.vibrate(12);
      } catch {}
      return;
    }
    try {
      await Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Light);
    } catch {}
  },

  /** Normal: play / pause, main buttons */
  medium: async () => {
    if (Platform.OS === "web") return;
    if (Platform.OS === "android") {
      try {
        Vibration.vibrate(22);
      } catch {}
      return;
    }
    try {
      await Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Medium);
    } catch {}
  },

  /** Tez: long press, delete jaise bade kaam */
  heavy: async () => {
    if (Platform.OS === "web") return;
    if (Platform.OS === "android") {
      try {
        Vibration.vibrate(36);
      } catch {}
      return;
    }
    try {
      await Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Heavy);
    } catch {}
  },

  /** Bahut halka: slider ke ticks, filter, reorder */
  selection: async () => {
    if (Platform.OS === "web") return;
    if (Platform.OS === "android") {
      try {
        Vibration.vibrate(8);
      } catch {}
      return;
    }
    try {
      await Haptics.selectionAsync();
    } catch {}
  },

  /** Safal hua (jaise liked me juda, playlist me save) */
  success: async () => {
    if (Platform.OS === "web") return;
    if (Platform.OS === "android") {
      try {
        Vibration.vibrate([0, 15, 60, 20]);
      } catch {}
      return;
    }
    try {
      await Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success);
    } catch {}
  },

  /** Warning */
  warning: async () => {
    if (Platform.OS === "web") return;
    if (Platform.OS === "android") {
      try {
        Vibration.vibrate([0, 25, 60, 25]);
      } catch {}
      return;
    }
    try {
      await Haptics.notificationAsync(Haptics.NotificationFeedbackType.Warning);
    } catch {}
  },

  /** Error */
  error: async () => {
    if (Platform.OS === "web") return;
    if (Platform.OS === "android") {
      try {
        Vibration.vibrate([0, 30, 80, 40]);
      } catch {}
      return;
    }
    try {
      await Haptics.notificationAsync(Haptics.NotificationFeedbackType.Error);
    } catch {}
  },
};
