/** App ka root layout: Redux, React Query (disk cache), error boundary, splash aur login ke hisaab se redirect. */
import { useEffect, useState } from "react";
import { Platform } from "react-native";
import { GestureHandlerRootView } from "react-native-gesture-handler";
import { Stack, useRouter, useSegments } from "expo-router";
import * as SplashScreen from "expo-splash-screen";
import {
  PlusJakartaSans_400Regular,
  PlusJakartaSans_500Medium,
  PlusJakartaSans_600SemiBold,
  PlusJakartaSans_700Bold,
  PlusJakartaSans_800ExtraBold,
  useFonts,
} from "@expo-google-fonts/plus-jakarta-sans";
import { Provider, useDispatch, useSelector } from "react-redux";
import { useIsRestoring } from "@tanstack/react-query";
import { PersistQueryClientProvider } from "@tanstack/react-query-persist-client";
import {
  AppDispatch,
  AppState,
  loadAuthToken,
  loadDevice,
  loadUserProfile,
  loadLastPlaybackState,
  loadFavourites,
  loadUserPlaylists,
  store,
} from "@/store";
import { AuthToken } from "@/types";
import { configureAudioPriority } from "@/utils";
import { ErrorBoundary } from "@/components/common/ErrorBoundary";
import { OfflineBanner } from "@/components/common/OfflineBanner";
import { queryClient, persistOptions } from "@/service/queryClient";
import { setupNetworkAwareness } from "@/service/network";


// App shuru hote hi audio ki exclusive priority set karo
if (Platform.OS !== "web") {
  configureAudioPriority().catch(() => {});
}

// Token / device load hone tak splash screen apne aap na hate
SplashScreen.preventAutoHideAsync().catch(() => {});

// Net aur app foreground ke hisaab se React Query rok / chalao
setupNetworkAwareness();

/** Tokens / device / pichhla gaana load hone tak splash; phir login ke hisaab se sahi screen. */
function RootNavigator() {
  const dispatch = useDispatch<AppDispatch>();
  const router = useRouter();
  const segments = useSegments();
  const authToken: AuthToken = useSelector((state: AppState) => state.auth);
  const [isReady, setIsReady] = useState(false);
  // Disk ka query cache wapas aane tak splash rakho, taaki home
  // pehle hi frame me cache wala data dikhaye, skeleton nahi.
  const isRestoringCache = useIsRestoring();
  // Plus Jakarta Sans (redesign font); fail ho to bhi app chale (system font)
  const [fontsLoaded, fontError] = useFonts({
    PlusJakartaSans_400Regular,
    PlusJakartaSans_500Medium,
    PlusJakartaSans_600SemiBold,
    PlusJakartaSans_700Bold,
    PlusJakartaSans_800ExtraBold,
  });
  const isAppReady = isReady && !isRestoringCache && (fontsLoaded || Boolean(fontError));

  useEffect(() => {
    let isMounted = true;

    /** Tokens, device id aur pichhla playback ek saath load (fail = log). */
    async function initializeApp() {
      try {
        await Promise.all([
          dispatch(loadAuthToken()).unwrap(),
          dispatch(loadDevice()).unwrap(),
          dispatch(loadLastPlaybackState()),
        ]);
      } catch (error) {
        console.error("Initialization error:", error);
      } finally {
        if (isMounted) {
          setIsReady(true);
        }
      }
    }

    initializeApp();

    return () => {
      isMounted = false;
    };
  }, [dispatch]);

  useEffect(() => {
    if (isAppReady) {
      SplashScreen.hideAsync().catch(() => {});
    }
  }, [isAppReady]);

  useEffect(() => {
    if (authToken.accessToken) {
      dispatch(loadUserProfile());
      dispatch(loadFavourites());
      dispatch(loadUserPlaylists());
    }
  }, [authToken.accessToken, dispatch]);

  useEffect(() => {
    if (!isAppReady) return;

    const inAuthGroup = segments[0] === "(authenticated)";
    const isAuthenticated = Boolean(authToken.accessToken);

    if (!isAuthenticated) {
      // Login nahi hai aur protected screen pe ho to signin pe bhejo
      if (inAuthGroup) {
        router.replace("/login");
      }
    } else {
      // Login hai aur login screens pe ho to home pe bhejo
      if (!inAuthGroup && (segments[0] === "login" || segments[0] === "register")) {
        router.replace("/(authenticated)/(tabs)/home");
      }
    }
  }, [authToken.accessToken, segments, isAppReady, router]);

  if (!isAppReady) {
    return null;
  }

  return (
    <>
    <Stack screenOptions={{ headerShown: false, contentStyle: { backgroundColor: "#0B0A10" } }}>
      <Stack.Screen name="index" />
      <Stack.Screen name="register" />
      <Stack.Screen name="login" />
      <Stack.Screen name="verifyotp" />
      <Stack.Screen name="(authenticated)" />
      <Stack.Screen name="+not-found" />
    </Stack>
    <OfflineBanner />
    </>
  );
}



/** Sabse bahar ka component - saare providers. */
export default function RootLayout() {
  return (
    <GestureHandlerRootView style={{ flex: 1, backgroundColor: "#0B0A10" }}>
      <ErrorBoundary>
        <Provider store={store}>
          <PersistQueryClientProvider client={queryClient} persistOptions={persistOptions}>
            <RootNavigator />
          </PersistQueryClientProvider>
        </Provider>
      </ErrorBoundary>
    </GestureHandlerRootView>
  );
}
