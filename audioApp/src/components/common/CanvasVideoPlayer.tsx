/**
 * Canvas player: gaane ke peeche loop me chalne wala chup video (Spotify Canvas jaisa).
 * iOS / Android ke audio session ke nakhre neeche comments me.
 */
import React, { useEffect, useRef, useState } from "react";
import {
  View,
  StyleSheet,
  StyleProp,
  ViewStyle,
  ActivityIndicator,
  AppState,
  Platform,
} from "react-native";
import { useVideoPlayer, VideoView } from "expo-video";
import { Image } from "expo-image";
import { getImageUrl, getVideoUrl } from "@/utils/imageUtils";
import { configureAudioPriority } from "@/utils/audioConfig";
import { audioPlayerService } from "@/service/audioPlayerService";
import { store } from "@/store/hook";

// iOS: expo-video ka AudioSessionPolicy, player "mixWithOthers" ho to shared AVAudioSession me
// `.mixWithOthers` jod deta hai, jisse iOS asli music player ke
// Now Playing / lock screen controls hata deta hai. Android: "doNotMix"
// video player music player se audio focus chheen leta.
/** Canvas player ka audio mixing mode (wajah neeche). */
const CANVAS_MIXING_MODE = Platform.OS === "ios" ? "doNotMix" : "mixWithOthers";

// iOS pe canvas background me bhi KYUN chalta rehta hai:
// expo-video ka AudioSessionPolicy `.mixWithOthers` (jo Now Playing / lock screen controls
// ke liye hatna zaroori hai) sirf tab hatata hai jab koi "doNotMix" video player BAJ raha ho.
// Jaise hi saare video players ruk jaayein ya hat jaayein (lock screen, app switch), wo
// `.mixWithOthers` wapas daal deta hai, iOS hamare lock screen controls hata deta hai, aur
// background se hum use theek nahi kar sakte (OSStatus 560557684). Isliye iOS pe chup (muted)
// canvas lock ke dauraan bhi "chalta" rehta hai, pause / hataya nahi jaata.
const KEEP_CANVAS_ALIVE_IN_BACKGROUND = Platform.OS === "ios";

// App shuru hote hi AppState.currentState "unknown" ho sakta hai; sirf "background" ko band maano.
const isAppForeground = () => {
  const s = AppState.currentState;
  return s !== "background";
};

// expo-video players start / stop hone par audio session dobara set karta hai, isliye
// thodi der baad apna session + lock screen phir se lagao.
let reassertTimers: ReturnType<typeof setTimeout>[] = [];
/** iOS pe 250ms aur 900ms baad audio session aur lock screen dobara lagao (expo-video ke badlav ke baad). */
function reassertPlaybackSession() {
  if (Platform.OS !== "ios") return;
  reassertTimers.forEach(clearTimeout);
  reassertTimers = [250, 900].map((delay) =>
    setTimeout(async () => {
      try {
        await configureAudioPriority(true);
      } catch {}
      try {
        if (store.getState().player.isPlaying) {
          audioPlayerService.refreshLockScreen(true);
        }
      } catch {}
    }, delay)
  );
}

/** Canvas player ke props. */
interface CanvasVideoPlayerProps {
  videoUrl?: string | null;
  videoKey?: string | null;
  fallbackImageKey?: string | null;
  style?: StyleProp<ViewStyle>;
  isPlaying?: boolean;
  showLoaderWhenVideoAvailable?: boolean;
  showFallbackImage?: boolean;
  showLoader?: boolean;
  contentFit?: "cover" | "contain" | "fill";
  staysActiveInBackground?: boolean;
  onReady?: () => void;
  onLoadingChange?: (loading: boolean) => void;
}

/** Asli video wala hissa - URL badle to naya player banta hai. Chalne lage to onReady. */
function VideoSurface({
  videoUrl,
  isPlaying = true,
  contentFit = "cover",
  staysActiveInBackground = KEEP_CANVAS_ALIVE_IN_BACKGROUND,
  onReady,
  onError,
}: {
  videoUrl: string;
  isPlaying?: boolean;
  contentFit?: "cover" | "contain" | "fill";
  staysActiveInBackground?: boolean;
  onReady?: () => void;
  onError?: (err?: any) => void;
}) {
  const onReadyRef = useRef(onReady);
  onReadyRef.current = onReady;
  const onErrorRef = useRef(onError);
  onErrorRef.current = onError;
  const hasTriggeredReady = useRef(false);

  // URL badle to 'ready' wapas false
  useEffect(() => {
    hasTriggeredReady.current = false;
  }, [videoUrl]);

  // Normal VideoSource - AVPlayer / ExoPlayer pe smooth streaming
  const videoSource = React.useMemo(
    () => ({
      uri: videoUrl,
    }),
    [videoUrl]
  );

  const player = useVideoPlayer(videoSource, (p) => {
    p.loop = true;
    p.muted = true;
    p.volume = 0;
    p.staysActiveInBackground = staysActiveInBackground;
    p.audioMixingMode = CANVAS_MIXING_MODE;
    p.showNowPlayingNotification = false;
    if (isPlaying && (isAppForeground() || staysActiveInBackground)) {
      p.play();
    } else {
      p.pause();
    }
  });

  useEffect(() => {
    player.loop = true;
    player.muted = true;
    player.volume = 0;
    player.staysActiveInBackground = staysActiveInBackground;
    player.audioMixingMode = CANVAS_MIXING_MODE;
    player.showNowPlayingNotification = false;

    if (isPlaying && (isAppForeground() || staysActiveInBackground)) {
      player.play();
    } else {
      player.pause();
    }

    /** Video taiyar - ek baar onReady bulao. */
    const markReady = () => {
      if (!hasTriggeredReady.current) {
        hasTriggeredReady.current = true;
        onReadyRef.current?.();
      }
    };

    /** Player status dekho: readyToPlay + playing = taiyar; error = error mark. */
    const checkStatus = (status: string, error?: any) => {
      console.log(`[VideoSurface] 📊 statusChange -> ${status}, playing=${player.playing}, isPlayingProp=${isPlaying}, error=${error ? JSON.stringify(error) : "none"}`);
      if (status === "readyToPlay") {
        // Abhi taiyar NAHI: video sach me chalne tak loader rehta hai
        if (
          isPlaying &&
          (isAppForeground() || staysActiveInBackground) &&
          !player.playing
        ) {
          player.play();
        }
      } else if (status === "error") {
        const err = error || (player as any).error;
        console.warn("[CanvasVideoPlayer] ❌ Native player error:", err);
        onErrorRef.current?.(err);
      }
    };

    checkStatus(player.status);
    if (player.playing && player.currentTime > 0) {
      markReady();
    }

    const statusSub = player.addListener("statusChange", ({ status, error }) => {
      checkStatus(status, error);
    });

    const playingSub = player.addListener(
      "playingChange",
      ({ isPlaying: isCurrentlyPlaying }) => {
        if (isCurrentlyPlaying) {
          markReady();
        }
        reassertPlaybackSession();
      }
    );

    const timeUpdateSub = player.addListener("timeUpdate", ({ currentTime }) => {
      if (currentTime > 0 && player.playing) {
        markReady();
      }
    });

    // Video buffer ho raha ho tab har thodi der status check - pakka fallback
    const pollInterval = setInterval(() => {
      if (player.playing && player.currentTime > 0) {
        markReady();
        clearInterval(pollInterval);
      }
    }, 100);

    const appStateSub = AppState.addEventListener("change", (nextState) => {
      if (nextState === "active") {
        if (isPlaying && !player.playing) player.play();
        else if (!isPlaying && player.playing) player.pause();
        reassertPlaybackSession();
      } else if (!staysActiveInBackground) {
        // App background me jaaye ya screen lock ho to video roko
        player.pause();
      }
    });

    return () => {
      try {
        clearInterval(pollInterval);
      } catch {}
      try {
        statusSub.remove();
      } catch {}
      try {
        playingSub.remove();
      } catch {}
      try {
        timeUpdateSub.remove();
      } catch {}
      try {
        appStateSub.remove();
      } catch {}
    };
  }, [isPlaying, player]);

  // Sirf unmount pe: har `isPlaying` badlne pe yahan pause karte to aakhri video player
  // thodi der ruk jaata aur iOS pe expo-video lock screen player hata deta.
  useEffect(() => {
    return () => {
      try {
        player.pause();
      } catch {}
      reassertPlaybackSession();
    };
  }, [player]);

  return (
    <VideoView
      style={[StyleSheet.absoluteFill, { width: "100%", height: "100%" }]}
      player={player}
      contentFit={contentFit}
      nativeControls={false}
      allowsPictureInPicture={false}
      pointerEvents="none"
    />
  );
}

/** Canvas component: canvas ho to video, warna / load hote waqt artwork. App background aur lock sambhalta hai. */
export function CanvasVideoPlayer({
  videoUrl: directVideoUrl,
  videoKey,
  fallbackImageKey,
  style,
  isPlaying = true,
  contentFit = "cover",
  staysActiveInBackground = KEEP_CANVAS_ALIVE_IN_BACKGROUND,
  showFallbackImage = true,
  showLoader = true,
  showLoaderWhenVideoAvailable,
  onReady,
  onLoadingChange,
}: CanvasVideoPlayerProps) {
  const videoUrl =
    (directVideoUrl
      ? (directVideoUrl.startsWith("http") ? directVideoUrl : getVideoUrl(directVideoUrl))
      : undefined) ||
    (videoKey
      ? getVideoUrl(videoKey)
      : undefined);

  const imageUrl = getImageUrl(fallbackImageKey, {
    width: 1280,
    height: 720,
    aspectRatio: "16-9",
    focus: "auto",
    crop: "at_least",
  });

  const [isVideoReady, setIsVideoReady] = useState(false);
  const [videoError, setVideoError] = useState(false);
  useEffect(() => {
    setVideoError(false);
  }, [videoUrl]);

  const effectiveKeepAlive = staysActiveInBackground;

  // iOS: app foreground me na ho tab video player na badalna chahiye
  // (gaana badla -> naya player) na rukna chahiye (gaana pause), warna expo-video
  // `.mixWithOthers` wapas daalta hai aur lock screen player gaayab. Isliye app wapas
  // active hone tak canvas ko waisa hi jama dete hain (same URL, chalta hua).
  const [isForeground, setIsForeground] = useState(
    effectiveKeepAlive ? true : isAppForeground()
  );
  useEffect(() => {
    const sub = AppState.addEventListener("change", (next) => {
      setIsForeground(next === "active");
    });
    return () => sub.remove();
  }, [effectiveKeepAlive]);
  const frozen = useRef({ videoUrl, isPlaying });
  if (isForeground || !effectiveKeepAlive || !frozen.current.videoUrl) {
    frozen.current = { videoUrl, isPlaying };
  }
  const surfaceUrl = frozen.current.videoUrl;
  const surfacePlaying = effectiveKeepAlive
    ? (isForeground || Platform.OS === "ios" ? isPlaying : true)
    : (isForeground ? isPlaying : false);

  // Screen lock / background -> artwork dikhao aur video player chhodo;
  // unlock / foreground -> canvas wapas.
  const [appActive, setAppActive] = useState(
    effectiveKeepAlive ? true : isAppForeground()
  );
  useEffect(() => {
    let resumeTimer: ReturnType<typeof setTimeout> | null = null;
    const sub = AppState.addEventListener("change", (next) => {
      console.log(`[CanvasVideoPlayer] AppState -> ${next}`);
      if (resumeTimer) {
        clearTimeout(resumeTimer);
        resumeTimer = null;
      }
      if (effectiveKeepAlive) {
        setAppActive(true);
        return;
      }
      if (next !== "active") {
        setAppActive(false);
      } else {
        resumeTimer = setTimeout(() => {
          resumeTimer = null;
          setAppActive(true);
        }, 400);
      }
    });
    return () => {
      sub.remove();
      if (resumeTimer) clearTimeout(resumeTimer);
    };
  }, [effectiveKeepAlive]);

  // Video URL ya active haalat badle to ready AUR error dono reset
  useEffect(() => {
    setIsVideoReady(false);
    setVideoError(false);
  }, [videoUrl, appActive]);

  // Bachaav: chalne lage to loader hamesha ke liye na dikhta rahe
  useEffect(() => {
    if (!videoUrl || isVideoReady || !isPlaying) return;
    // Sirf atak jaane ka fallback (jaise video shuru hi na ho); normal start khud loader hatata hai
    const safetyTimer = setTimeout(() => {
      setIsVideoReady(true);
    }, 20000);
    return () => clearTimeout(safetyTimer);
  }, [videoUrl, isVideoReady, isPlaying]);

  /** Video taiyar - loader hatao. */
  const handleVideoReady = () => {
    setIsVideoReady(true);
    onReady?.();
  };

  const isVideoLoading =
    Boolean(videoUrl) && appActive && !isVideoReady && isPlaying && !videoError;
  const shouldShowLoader =
    (showLoader ?? showLoaderWhenVideoAvailable ?? true) && isVideoLoading;

  useEffect(() => {
    onLoadingChange?.(isVideoLoading);
  }, [isVideoLoading, onLoadingChange]);

  useEffect(() => {
    console.log(
      `[CanvasVideoPlayer] 🎬 State: videoUrl=${videoUrl || "none"}, surfaceUrl=${surfaceUrl || "none"}, appActive=${appActive}, isPlaying=${isPlaying}, surfacePlaying=${surfacePlaying}, isVideoReady=${isVideoReady}, videoError=${videoError}`
    );
  }, [videoUrl, surfaceUrl, appActive, isPlaying, surfacePlaying, isVideoReady, videoError]);

  // Video buffer ho raha ho ya na ho to peeche artwork dikhao
  const shouldRenderImage =
    showFallbackImage || !videoUrl || !appActive || (!isVideoReady && Boolean(imageUrl));

  return (
    <View style={[styles.container, style]} pointerEvents="none">
      {/* Buffer ke waqt ya video na ho to peeche artwork */}
      {shouldRenderImage && imageUrl ? (
        <Image
          source={{ uri: imageUrl }}
          style={StyleSheet.absoluteFill}
          contentFit={contentFit === "contain" ? "contain" : "cover"}
          cachePolicy="memory"
        />
      ) : (
        <View style={[StyleSheet.absoluteFill, styles.fallbackContainer]} />
      )}

      {/* Loop me chalne wala canvas video */}
      {surfaceUrl && appActive ? (
        <VideoSurface
          key={surfaceUrl}
          videoUrl={surfaceUrl}
          isPlaying={surfacePlaying}
          contentFit={contentFit}
          staysActiveInBackground={staysActiveInBackground}
          onReady={handleVideoReady}
          onError={(err) => {
            if (err) {
              console.warn("[CanvasVideoPlayer] Canvas video error:", err);
            }
            setVideoError(true);
          }}
        />
      ) : null}

      {/* Canvas load / buffer ho raha ho tab frosted gol loader */}
      {shouldShowLoader ? (
        <View style={styles.loaderContainer} pointerEvents="none">
          <View style={styles.loaderBackdrop}>
            <ActivityIndicator size="small" color="#FFFFFF" />
          </View>
        </View>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    overflow: "hidden",
    position: "relative",
  },
  fallbackContainer: {
    backgroundColor: "#000000",
  },
  loaderContainer: {
    ...StyleSheet.absoluteFill,
    backgroundColor: "transparent",
    justifyContent: "center",
    alignItems: "center",
    zIndex: 15,
  },
  loaderBackdrop: {
    width: 44,
    height: 44,
    borderRadius: 22,
    backgroundColor: "rgba(0, 0, 0, 0.65)",
    borderWidth: 1,
    borderColor: "rgba(255, 255, 255, 0.2)",
    alignItems: "center",
    justifyContent: "center",
  },
});