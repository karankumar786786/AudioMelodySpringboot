/** Neeche ke tabs (Home, Search, Shorts, Library, Profile) + unke upar MiniPlayer. */

import { useEffect } from "react";
import { View, StyleSheet, Platform } from "react-native";
import { NativeTabs } from "expo-router/native-tabs";
import { usePathname } from "expo-router";
import { Ionicons } from "@expo/vector-icons";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { MiniPlayer } from "@/components";
import { configureAudioPriority } from "@/utils/audioConfig";
import { fonts } from "@/theme";

/** Tabs ka layout. */
export default function TabLayout() {
  const insets = useSafeAreaInsets();
  const pathname = usePathname();
  // iOS ka UITabBar 49pt + insets.bottom. Android Material 3 NavigationBar 80dp + insets.bottom.
  const tabHeight = Platform.OS === "ios" ? 49 + insets.bottom : 80 + insets.bottom;
  const isShortsTab = pathname.includes("shorts");

  useEffect(() => {
    configureAudioPriority().catch(() => {});
  }, []);

  return (
    <View style={styles.container}>
      <NativeTabs
        hidden={isShortsTab}
        backgroundColor="#0B0A10"
        indicatorColor="rgba(255, 255, 255, 0.16)"
        disableIndicator={true}
        rippleColor="rgba(255, 255, 255, 0.08)"
        blurEffect="systemChromeMaterialDark"
        tintColor="#FFFFFF"
        iconColor={{
          default: "#B4AEC4",
          selected: "#FFFFFF",
        }}
        labelStyle={{
          default: {
            color: "#B4AEC4",
            fontSize: 11,
            fontFamily: fonts.semibold,
          },
          selected: {
            color: "#FFFFFF",
            fontSize: 11,
            fontFamily: fonts.semibold,
          },
        }}
      >
        <NativeTabs.Trigger name="home">
          <NativeTabs.Trigger.Icon
            sf={{ default: "house", selected: "house.fill" }}
            src={<NativeTabs.Trigger.VectorIcon family={Ionicons} name="home" />}
          />
          <NativeTabs.Trigger.Label>Home</NativeTabs.Trigger.Label>
        </NativeTabs.Trigger>

        <NativeTabs.Trigger name="search">
          <NativeTabs.Trigger.Icon
            sf="magnifyingglass"
            src={<NativeTabs.Trigger.VectorIcon family={Ionicons} name="search" />}
          />
          <NativeTabs.Trigger.Label>Search</NativeTabs.Trigger.Label>
        </NativeTabs.Trigger>

        <NativeTabs.Trigger name="shorts">
          <NativeTabs.Trigger.Icon
            sf={{ default: "play.rectangle.on.rectangle", selected: "play.rectangle.on.rectangle.fill" }}
            src={<NativeTabs.Trigger.VectorIcon family={Ionicons} name="flash" />}
          />
          <NativeTabs.Trigger.Label>Shorts</NativeTabs.Trigger.Label>
        </NativeTabs.Trigger>

        <NativeTabs.Trigger name="userplaylists">
          <NativeTabs.Trigger.Icon
            sf="music.note.list"
            src={<NativeTabs.Trigger.VectorIcon family={Ionicons} name="musical-notes" />}
          />
          <NativeTabs.Trigger.Label>Playlists</NativeTabs.Trigger.Label>
        </NativeTabs.Trigger>

        <NativeTabs.Trigger name="profile">
          <NativeTabs.Trigger.Icon
            sf={{ default: "person", selected: "person.fill" }}
            src={<NativeTabs.Trigger.VectorIcon family={Ionicons} name="person" />}
          />
          <NativeTabs.Trigger.Label>Profile</NativeTabs.Trigger.Label>
        </NativeTabs.Trigger>
      </NativeTabs>

      {/* Tab bar ke upar hamesha rehne wala MiniPlayer (Shorts tab pe chhupa) */}
      {!isShortsTab ? (
        <View
          pointerEvents="box-none"
          style={[styles.miniPlayerWrapper, { bottom: tabHeight }]}
        >
          <MiniPlayer />
        </View>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: "#15131C",
  },
  miniPlayerWrapper: {
    position: "absolute",
    left: 0,
    right: 0,
    zIndex: 999,
  },
});

