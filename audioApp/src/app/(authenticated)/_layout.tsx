import { Stack } from "expo-router";

// Deep links (jaise audioapp://song/<id>) tabs ke upar khulte hain, isliye "back" home pe aata hai.
export const unstable_settings = {
  anchor: "(tabs)",
};

/** Login ke baad wali screens ka stack. */
export default function AuthenticatedLayout() {
  return (
    <Stack
      screenOptions={{
        headerShown: false,
        headerStyle: { backgroundColor: "#121212" },
        headerTintColor: "#FFFFFF",
        headerShadowVisible: false,
        headerBackButtonDisplayMode: "minimal",
        headerBackTitle: "",
        headerTitleStyle: {
          fontWeight: "700",
          color: "#FFFFFF",
        },
      }}
    >
      {/* Bottom Tabs */}
      <Stack.Screen
        name="(tabs)"
        options={{
          headerShown: false,
          title: "",
          headerBackTitle: "",
        }}
      />

      {/* Detail screens (tabs ke upar khulti hain) */}
      <Stack.Screen
        name="artist/[id]"
        options={{
          headerShown: false,
          title: "Artist",
        }}
      />
      <Stack.Screen
        name="playlist/[id]"
        options={{
          headerShown: false,
          title: "Playlist",
        }}
      />
      <Stack.Screen
        name="userplaylist/[id]"
        options={{
          headerShown: false,
          title: "My Playlist",
        }}
      />
      <Stack.Screen
        name="song/[id]"
        options={{
          headerShown: false,
          presentation: "card",
          animation: "fade_from_bottom"
        }}
      />
      <Stack.Screen
        name="lyrics/[id]"
        options={{
          headerShown: false,
          presentation: "card",
          animation: "fade_from_bottom"
        }}
      />
      <Stack.Screen
        name="canvas/index"
        options={{
          headerShown: false,
          presentation: "fullScreenModal",
          animation: "slide_from_bottom",
        }}
      />
      <Stack.Screen
        name="shorts"
        options={{
          headerShown: false,
          presentation: "fullScreenModal",
          animation: "slide_from_bottom",
        }}
      />
      <Stack.Screen
        name="shorts-upload"
        options={{
          headerShown: false,
          presentation: "modal",
          animation: "slide_from_bottom",
        }}
      />
      <Stack.Screen
        name="my-shorts"
        options={{
          headerShown: false,
          presentation: "card",
          animation: "slide_from_right",
        }}
      />
      <Stack.Screen
        name="favourites"
        options={{
          headerShown: false,
          presentation: "card",
          animation: "slide_from_right",
        }}
      />
      <Stack.Screen
        name="onboarding"
        options={{
          headerShown: false,
          presentation: "fullScreenModal",
          animation: "fade",
          gestureEnabled: false,
        }}
      />
    </Stack>
  );
}