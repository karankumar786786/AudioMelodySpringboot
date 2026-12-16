/** Player settings sheet: quality, speed, sleep timer, crossfade, video fit, share, dislike. */
import React, { useState, useEffect } from "react";
import {
  View,
  Text,
  StyleSheet,
  Modal,
  TouchableOpacity,
  ScrollView,
  useWindowDimensions,
} from "react-native";
import { Ionicons } from "@expo/vector-icons";
import { useSelector, useDispatch } from "react-redux";
import { AppState } from "@/store/hook";
import {
  setPlaybackRate,
  setSelectedQuality,
  setAudioQuality,
  setSleepTimer,
} from "@/store/playerSlice";
import { audioPlayerService } from "@/service/audioPlayerService";
import {
  MAX_CROSSFADE_SECONDS,
  MIN_CROSSFADE_SECONDS,
} from "@/service/player/transitionMath";
import { VideoQuality, AudioQuality } from "@/types";
import { fonts } from "@/theme";

/** Ek quality ka option. */
export interface QualityChoice<T extends string> {
  id: T;
  label: string;
}

export const DEFAULT_AUDIO_QUALITIES: QualityChoice<AudioQuality>[] = [
  { id: "lossless", label: "Lossless (320 kbps)" },
  { id: "high", label: "High (240 kbps)" },
  { id: "standard", label: "Standard (128 kbps)" },
];

/** Video kaise fit ho. */
export type VideoResizeMode = "16:9" | "fit" | "cover" | "fill";

/** Props. */
export interface PlayerSettingsModalProps {
  visible: boolean;
  onClose: () => void;
  mode?: "audio" | "video";
  useNativeModal?: boolean;
  isDisliked?: boolean;
  onShare?: () => void;
  onDislike?: () => void;
  /**
   * Abhi ke media me sach me jo qualities hain. "Auto" hamesha judta hai.
   * Kisi mode me asli choice na ho to uski Quality row chhupi.
   */
  videoQualities?: QualityChoice<VideoQuality>[];
  audioQualities?: QualityChoice<AudioQuality>[];
  resizeMode?: VideoResizeMode;
  onResizeModeChange?: (mode: VideoResizeMode) => void;
  onSpeedChange?: (speed: number) => void;
  onQualityChange?: (quality: VideoQuality) => void;
  onAudioQualityChange?: (quality: AudioQuality) => void;
}

/** Sheet ka kaunsa page khula hai. */
type SettingsSubView = "main" | "quality" | "speed" | "timer" | "aspectRatio" | "crossfade";

const CROSSFADE_PRESETS = [0, 3, 6, 9, 12];

/** 0 = "Off", warna "Ns". */
function formatCrossfade(seconds: number): string {
  return seconds <= 0 ? "Off" : `${seconds}s`;
}

const RESIZE_OPTIONS: Array<{ mode: VideoResizeMode; label: string; isDefault?: boolean }> = [
  { mode: "fit", label: "Fit to screen (Original)", isDefault: true },
  { mode: "16:9", label: "16:9 Widescreen" },
  { mode: "cover", label: "Fill screen (Zoom / Crop)" },
  { mode: "fill", label: "Stretch to fit" },
];

const SPEED_OPTIONS = [
  { rate: 0.25, label: "0.25x" },
  { rate: 0.5, label: "0.5x" },
  { rate: 0.75, label: "0.75x" },
  { rate: 1.0, label: "Normal", isDefault: true },
  { rate: 1.25, label: "1.25x" },
  { rate: 1.5, label: "1.5x" },
  { rate: 1.75, label: "1.75x" },
  { rate: 2.0, label: "2.0x" },
];

const SLEEP_TIMER_OPTIONS: Array<{ value: number | null; label: string; isDefault?: boolean }> = [
  { value: null, label: "Off", isDefault: true },
  { value: 10, label: "10 minutes" },
  { value: 15, label: "15 minutes" },
  { value: 30, label: "30 minutes" },
  { value: 45, label: "45 minutes" },
  { value: 60, label: "60 minutes" },
  { value: -1, label: "End of track" },
];

/** Settings ki ek row (icon, label, value, tick). */
function OptionRow({
  label,
  selected,
  isDefault,
  onPress,
}: {
  label: string;
  selected: boolean;
  isDefault?: boolean;
  onPress: () => void;
}) {
  return (
    <TouchableOpacity
      style={[styles.optionRow, selected && styles.optionRowActive]}
      onPress={onPress}
      activeOpacity={0.75}
    >
      <View style={styles.checkSlot}>
        {selected ? <Ionicons name="checkmark" size={18} color="#FFFFFF" /> : null}
      </View>
      <Text style={[styles.optionText, selected && styles.optionTextActive]}>
        {label}
      </Text>
      {isDefault ? (
        <View style={styles.defaultBadge}>
          <Text style={styles.defaultBadgeText}>Default</Text>
        </View>
      ) : null}
    </TouchableOpacity>
  );
}

/** Settings modal component. */
export function PlayerSettingsModal({
  visible,
  onClose,
  mode = "audio",
  useNativeModal = true,
  isDisliked = false,
  onShare,
  onDislike,
  videoQualities,
  audioQualities,
  resizeMode,
  onResizeModeChange,
  onSpeedChange,
  onQualityChange,
  onAudioQualityChange,
}: PlayerSettingsModalProps) {
  const dispatch = useDispatch();
  const { width: windowWidth, height: windowHeight } = useWindowDimensions();
  const isLandscape = windowWidth > windowHeight;

  const [activeView, setActiveView] = useState<SettingsSubView>("main");

  useEffect(() => {
    if (visible) setActiveView("main");
  }, [visible]);

  const currentRate = useSelector((state: AppState) => state.player.playbackRate ?? 1.0);
  const selectedQuality = useSelector((state: AppState) => state.player.selectedQuality ?? "auto");
  const audioQuality = useSelector((state: AppState) => state.player.audioQuality ?? "auto");
  const sleepTimer = useSelector((state: AppState) => state.player.sleepTimer);
  const crossfadeSeconds = useSelector((state: AppState) => state.player.crossfadeSeconds ?? 0);

  const effectiveAudioQualities =
    audioQualities && audioQualities.length > 0
      ? audioQualities
      : DEFAULT_AUDIO_QUALITIES;

  // Sirf wahi dikhao jo is media me sach me hai, aur Auto
  const qualityOptions: QualityChoice<string>[] = [
    { id: "auto", label: "Auto" },
    ...((mode === "audio" ? effectiveAudioQualities : videoQualities) ?? []).filter(
      (q) => q.id !== "auto"
    ),
  ];
  const hasQualityChoices = qualityOptions.length > 1;

  const storedQuality = mode === "audio" ? audioQuality : selectedQuality;
  // Saved choice is media me na ho to asal me Auto hi chal raha hai
  const effectiveQuality = qualityOptions.some((o) => o.id === storedQuality)
    ? storedQuality
    : "auto";
  const qualityDisplayValue =
    qualityOptions.find((o) => o.id === effectiveQuality)?.label ?? "Auto";
  const qualityTitle = mode === "audio" ? "Audio quality" : "Quality";

  const speedLabel = currentRate === 1.0 ? "Normal" : `${currentRate}x`;
  const sleepLabel =
    sleepTimer === null ? "Off" : sleepTimer === -1 ? "End of track" : `${sleepTimer}m`;

  const resizeModeDisplayValue =
    resizeMode === "16:9"
      ? "16:9 Widescreen"
      : resizeMode === "cover"
      ? "Fill screen (Zoom)"
      : resizeMode === "fill"
      ? "Stretch to fit"
      : "Fit to screen";

  /** Speed chuno aur lagao. */
  const handleSelectSpeed = (rate: number) => {
    dispatch(setPlaybackRate(rate));
    audioPlayerService.setPlaybackRate(rate);
    onSpeedChange?.(rate);
    onClose();
  };

  /** Quality chuno aur lagao. */
  const handleSelectQuality = (id: string) => {
    if (mode === "audio") {
      dispatch(setAudioQuality(id as AudioQuality));
      onAudioQualityChange?.(id as AudioQuality);
    } else {
      dispatch(setSelectedQuality(id as VideoQuality));
      onQualityChange?.(id as VideoQuality);
    }
    onClose();
  };

  // Khula rehta hai taaki user values badal badal ke dekhe; har badlav pe save.
  const handleSetCrossfade = (seconds: number) => {
    const next = Math.min(MAX_CROSSFADE_SECONDS, Math.max(MIN_CROSSFADE_SECONDS, seconds));
    if (next === crossfadeSeconds) return;
    audioPlayerService.setCrossfade(next);
  };

  /** Sleep timer lagao / hatao. */
  const handleSelectSleepTimer = (val: number | null) => {
    dispatch(setSleepTimer(val));
    audioPlayerService.setSleepTimer(val);
    onClose();
  };

  if (!visible) return null;

  const menuRows: Array<{
    key: SettingsSubView;
    icon: keyof typeof Ionicons.glyphMap;
    title: string;
    value: string;
    show: boolean;
  }> = [
    {
      key: "aspectRatio",
      icon: "scan-outline",
      title: "Aspect ratio / Fit",
      value: resizeModeDisplayValue,
      show: mode === "video",
    },
    {
      key: "quality",
      icon: mode === "audio" ? "musical-notes-outline" : "options-outline",
      title: qualityTitle,
      value: qualityDisplayValue,
      show: hasQualityChoices,
    },
    { key: "speed", icon: "speedometer-outline", title: "Playback speed", value: speedLabel, show: true },
    { key: "timer", icon: "moon-outline", title: "Sleep timer", value: sleepLabel, show: true },
    {
      key: "crossfade",
      icon: "git-merge-outline",
      title: "Crossfade",
      value: formatCrossfade(crossfadeSeconds),
      show: mode === "audio",
    },
  ];

  const content = (
    <View style={styles.backdrop}>
      <TouchableOpacity
        style={styles.backdropDismiss}
        activeOpacity={1}
        onPress={onClose}
      />

      <View
        style={[
          styles.popupCard,
          {
            width: isLandscape
              ? Math.min(windowWidth - 96, 360)
              : Math.min(windowWidth - 36, 350),
            maxHeight: isLandscape
              ? Math.min(windowHeight - 32, 300)
              : Math.min(windowHeight * 0.72, 440),
          },
        ]}
      >
        <View style={styles.header}>
          {activeView === "main" ? (
            <Text style={styles.headerTitle}>Settings</Text>
          ) : (
            <TouchableOpacity
              style={styles.backButtonRow}
              onPress={() => setActiveView("main")}
              activeOpacity={0.7}
              hitSlop={12}
            >
              <Ionicons name="chevron-back" size={22} color="#FFFFFF" />
              <Text style={styles.headerTitle}>
                {activeView === "quality"
                  ? qualityTitle
                  : activeView === "speed"
                  ? "Playback speed"
                  : activeView === "aspectRatio"
                  ? "Aspect ratio / Fit"
                  : activeView === "crossfade"
                  ? "Crossfade"
                  : "Sleep timer"}
              </Text>
            </TouchableOpacity>
          )}

          <TouchableOpacity
            style={styles.closeBtn}
            onPress={onClose}
            hitSlop={12}
            activeOpacity={0.7}
          >
            <Ionicons name="close" size={18} color="#FFFFFF" />
          </TouchableOpacity>
        </View>

        <ScrollView
          showsVerticalScrollIndicator={false}
          bounces={false}
          contentContainerStyle={styles.scrollContent}
        >
          {activeView === "main" ? (
            <View style={styles.menuList}>
              {menuRows
                .filter((r) => r.show)
                .map((row) => (
                  <TouchableOpacity
                    key={row.key}
                    style={styles.menuRow}
                    onPress={() => setActiveView(row.key)}
                    activeOpacity={0.75}
                  >
                    <View style={styles.menuRowLeft}>
                      <Ionicons name={row.icon} size={20} color="#FFFFFF" style={styles.menuIcon} />
                      <Text style={styles.menuRowTitle}>{row.title}</Text>
                    </View>
                    <View style={styles.menuRowRight}>
                      <Text style={styles.menuRowValue}>{row.value}</Text>
                      <Ionicons name="chevron-forward" size={15} color="#7D7790" />
                    </View>
                  </TouchableOpacity>
                ))}

              {/* Action rows: share aur dislike */}
              {(onShare || onDislike) ? <View style={styles.divider} /> : null}

              {onShare ? (
                <TouchableOpacity
                  style={styles.menuRow}
                  onPress={() => {
                    onClose();
                    onShare();
                  }}
                  activeOpacity={0.75}
                  accessibilityLabel="Share track"
                >
                  <View style={styles.menuRowLeft}>
                    <Ionicons name="share-outline" size={20} color="#FFFFFF" style={styles.menuIcon} />
                    <Text style={styles.menuRowTitle}>Share Track</Text>
                  </View>
                  <Ionicons name="open-outline" size={15} color="#7D7790" />
                </TouchableOpacity>
              ) : null}

              {onDislike ? (
                <TouchableOpacity
                  style={styles.menuRow}
                  onPress={() => {
                    onDislike();
                  }}
                  activeOpacity={0.75}
                  accessibilityLabel={isDisliked ? "Remove dislike" : "Don't recommend this song"}
                >
                  <View style={styles.menuRowLeft}>
                    <Ionicons
                      name={isDisliked ? "thumbs-down" : "thumbs-down-outline"}
                      size={20}
                      color={isDisliked ? "#FF5470" : "#FFFFFF"}
                      style={styles.menuIcon}
                    />
                    <Text
                      style={[
                        styles.menuRowTitle,
                        isDisliked ? { color: "#FF5470" } : undefined,
                      ]}
                    >
                      {isDisliked ? "Remove Dislike" : "Don't Recommend This"}
                    </Text>
                  </View>
                  <Text
                    style={[
                      styles.menuRowValue,
                      isDisliked ? { color: "#FF5470", fontFamily: fonts.semibold } : undefined,
                    ]}
                  >
                    {isDisliked ? "Disliked" : ""}
                  </Text>
                </TouchableOpacity>
              ) : null}
            </View>
          ) : null}

          {activeView === "aspectRatio" ? (
            <View style={styles.optionsList}>
              {RESIZE_OPTIONS.map((opt) => (
                <OptionRow
                  key={opt.mode}
                  label={opt.label}
                  selected={(resizeMode ?? "fit") === opt.mode}
                  isDefault={opt.isDefault}
                  onPress={() => {
                    onResizeModeChange?.(opt.mode);
                    onClose();
                  }}
                />
              ))}
            </View>
          ) : null}

          {activeView === "quality" ? (
            <View style={styles.optionsList}>
              {qualityOptions.map((opt) => (
                <OptionRow
                  key={opt.id}
                  label={opt.label}
                  selected={effectiveQuality === opt.id}
                  isDefault={opt.id === "auto"}
                  onPress={() => handleSelectQuality(opt.id)}
                />
              ))}
              {mode === "audio" ? (
                <Text style={styles.subHintText}>
                  Applies to streaming and upcoming tracks
                </Text>
              ) : null}
            </View>
          ) : null}

          {activeView === "speed" ? (
            <View style={styles.optionsList}>
              {SPEED_OPTIONS.map((opt) => (
                <OptionRow
                  key={opt.rate}
                  label={opt.label}
                  selected={currentRate === opt.rate}
                  isDefault={opt.isDefault}
                  onPress={() => handleSelectSpeed(opt.rate)}
                />
              ))}
            </View>
          ) : null}

          {activeView === "crossfade" ? (
            <View style={styles.optionsList}>
              <View style={styles.stepperRow}>
                <TouchableOpacity
                  style={[
                    styles.stepperBtn,
                    crossfadeSeconds <= MIN_CROSSFADE_SECONDS && styles.stepperBtnDisabled,
                  ]}
                  onPress={() => handleSetCrossfade(crossfadeSeconds - 1)}
                  disabled={crossfadeSeconds <= MIN_CROSSFADE_SECONDS}
                  activeOpacity={0.75}
                  hitSlop={8}
                  accessibilityRole="button"
                  accessibilityLabel="Shorter crossfade"
                >
                  <Ionicons name="remove" size={20} color="#FFFFFF" />
                </TouchableOpacity>
                <Text
                  style={styles.stepperValue}
                  accessibilityLiveRegion="polite"
                  accessibilityLabel={
                    crossfadeSeconds <= 0
                      ? "Crossfade off"
                      : `Crossfade ${crossfadeSeconds} seconds`
                  }
                >
                  {crossfadeSeconds <= 0 ? "Off" : `${crossfadeSeconds} s`}
                </Text>
                <TouchableOpacity
                  style={[
                    styles.stepperBtn,
                    crossfadeSeconds >= MAX_CROSSFADE_SECONDS && styles.stepperBtnDisabled,
                  ]}
                  onPress={() => handleSetCrossfade(crossfadeSeconds + 1)}
                  disabled={crossfadeSeconds >= MAX_CROSSFADE_SECONDS}
                  activeOpacity={0.75}
                  hitSlop={8}
                  accessibilityRole="button"
                  accessibilityLabel="Longer crossfade"
                >
                  <Ionicons name="add" size={20} color="#FFFFFF" />
                </TouchableOpacity>
              </View>
              <View style={styles.presetRow}>
                {CROSSFADE_PRESETS.map((s) => {
                  const selected = s === crossfadeSeconds;
                  return (
                    <TouchableOpacity
                      key={s}
                      style={[styles.presetChip, selected && styles.presetChipActive]}
                      onPress={() => handleSetCrossfade(s)}
                      activeOpacity={0.75}
                      accessibilityRole="button"
                      accessibilityState={{ selected }}
                      accessibilityLabel={s === 0 ? "Crossfade off" : `Crossfade ${s} seconds`}
                    >
                      <Text style={[styles.presetChipText, selected && styles.presetChipTextActive]}>
                        {formatCrossfade(s)}
                      </Text>
                    </TouchableOpacity>
                  );
                })}
              </View>
              <Text style={styles.subHintText}>
                Blends the end of each song into the next. Off plays tracks back to back
                with no gap. Not used with repeat one or the last song in the queue.
              </Text>
            </View>
          ) : null}

          {activeView === "timer" ? (
            <View style={styles.optionsList}>
              {SLEEP_TIMER_OPTIONS.map((opt) => (
                <OptionRow
                  key={String(opt.value)}
                  label={opt.label}
                  selected={sleepTimer === opt.value}
                  isDefault={opt.isDefault}
                  onPress={() => handleSelectSleepTimer(opt.value)}
                />
              ))}
            </View>
          ) : null}
        </ScrollView>
      </View>
    </View>
  );

  if (useNativeModal) {
    return (
      <Modal
        visible={visible}
        transparent
        animationType="fade"
        onRequestClose={onClose}
        supportedOrientations={["portrait", "landscape-left", "landscape-right"]}
      >
        {content}
      </Modal>
    );
  }

  return content;
}

const styles = StyleSheet.create({
  backdrop: {
    ...StyleSheet.absoluteFill,
    backgroundColor: "rgba(0, 0, 0, 0.72)",
    justifyContent: "center",
    alignItems: "center",
    zIndex: 999999,
    elevation: 999999,
  },
  backdropDismiss: { ...StyleSheet.absoluteFill },
  popupCard: {
    alignSelf: "center",
    backgroundColor: "#0B0A10",
    borderRadius: 22,
    borderWidth: 1,
    borderColor: "#2A2638",
    overflow: "hidden",
    paddingTop: 16,
    paddingBottom: 10,
    paddingHorizontal: 18,
  },
  header: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingBottom: 12,
  },
  headerTitle: {
    color: "#FFFFFF",
    fontSize: 20,
    fontFamily: fonts.extrabold,
    letterSpacing: -0.4,
  },
  backButtonRow: { flexDirection: "row", alignItems: "center", gap: 2, marginLeft: -4 },
  closeBtn: {
    width: 30,
    height: 30,
    borderRadius: 15,
    backgroundColor: "#15131C",
    borderWidth: 1,
    borderColor: "#2A2638",
    justifyContent: "center",
    alignItems: "center",
  },
  scrollContent: { paddingVertical: 2 },
  menuList: { paddingVertical: 2 },
  divider: {
    height: StyleSheet.hairlineWidth,
    backgroundColor: "#2A2638",
    marginVertical: 4,
  },
  menuRow: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingVertical: 14,
    paddingHorizontal: 2,
  },
  menuRowLeft: { flexDirection: "row", alignItems: "center", gap: 12 },
  menuIcon: { width: 22, textAlign: "center" },
  menuRowTitle: {
    color: "#FFFFFF",
    fontSize: 15,
    fontFamily: fonts.bold,
    letterSpacing: -0.2,
  },
  menuRowRight: { flexDirection: "row", alignItems: "center", gap: 6 },
  menuRowValue: { color: "#B4AEC4", fontSize: 13.5 },
  optionsList: { paddingVertical: 2 },
  optionRow: {
    flexDirection: "row",
    alignItems: "center",
    paddingVertical: 11,
    paddingHorizontal: 8,
    borderRadius: 12,
  },
  optionRowActive: { backgroundColor: "#15131C" },
  checkSlot: { width: 26, alignItems: "flex-start" },
  optionText: { color: "#B4AEC4", fontSize: 15, fontFamily: fonts.medium, flex: 1 },
  optionTextActive: { color: "#FFFFFF", fontFamily: fonts.extrabold, letterSpacing: -0.2 },
  defaultBadge: {
    backgroundColor: "#15131C",
    borderWidth: 1,
    borderColor: "#2A2638",
    paddingHorizontal: 9,
    paddingVertical: 3,
    borderRadius: 999,
  },
  defaultBadgeText: { color: "#B4AEC4", fontSize: 11, fontFamily: fonts.semibold },
  stepperRow: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingVertical: 10,
    paddingHorizontal: 8,
  },
  stepperBtn: {
    width: 44,
    height: 44,
    borderRadius: 22,
    backgroundColor: "#15131C",
    borderWidth: 1,
    borderColor: "#2A2638",
    justifyContent: "center",
    alignItems: "center",
  },
  stepperBtnDisabled: { opacity: 0.35 },
  stepperValue: {
    color: "#FFFFFF",
    fontSize: 26,
    fontFamily: fonts.extrabold,
    letterSpacing: -0.4,
    minWidth: 80,
    textAlign: "center",
  },
  presetRow: {
    flexDirection: "row",
    justifyContent: "space-between",
    gap: 6,
    paddingHorizontal: 4,
    paddingTop: 6,
  },
  presetChip: {
    flex: 1,
    alignItems: "center",
    paddingVertical: 8,
    borderRadius: 999,
    backgroundColor: "#15131C",
    borderWidth: 1,
    borderColor: "#2A2638",
  },
  presetChipActive: { backgroundColor: "#FFFFFF", borderColor: "#FFFFFF" },
  presetChipText: { color: "#B4AEC4", fontSize: 13, fontFamily: fonts.semibold },
  presetChipTextActive: { color: "#0B0A10", fontFamily: fonts.extrabold },
  subHintText: {
    color: "#7D7790",
    fontSize: 12,
    fontFamily: fonts.regular,
    textAlign: "center",
    marginTop: 10,
    marginBottom: 4,
    paddingHorizontal: 12,
  },
});