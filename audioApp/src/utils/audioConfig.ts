/** Audio session ki setting (silent mode, background, exclusive focus) aur lock screen controls ke safe helpers. */
import { Platform, AppState } from "react-native";
import {
  setAudioModeAsync,
  setIsAudioActiveAsync,
  AudioPlayer,
  AudioPlaylist,
  requestNotificationPermissionsAsync,
} from "expo-audio";
import Constants, { ExecutionEnvironment } from "expo-constants";

export const isExpoGo =
  Constants.executionEnvironment === ExecutionEnvironment.StoreClient;

// Audio session ek baar set hua ya nahi, notification permission maangi ya nahi, aur chal rahi setting ka promise
let isConfigured = false;
let permissionRequested = false;
let configuringPromise: Promise<void> | null = null;

/**
 * One Melody ke liye audio ko sabse upar wali (exclusive) priority do.
 * - `playsInSilentMode: true`: phone silent / vibrate pe ho tab bhi gaana bajta rahe.
 * - `interruptionMode: 'doNotMix'`: doosre apps ke saath mila ke nahi - poora audio focus hamara.
 * - `shouldPlayInBackground: true`: app background me ya phone lock ho tab bhi bajta rahe.
 *
 * `force = true` setting dobara lagata hai, chahe pehle lag chuki ho.
 * Tab use karo jab kisi aur cheez (jaise expo-video ka canvas player) ne
 * chupke se iOS AVAudioSession ki setting badal di ho.
 */
export async function configureAudioPriority(force = false): Promise<void> {
  if (Platform.OS === "web") return;
  if (!force && isConfigured) return;
  // App foreground me na ho to iOS non-mixable session dobara chalu karne se mana karta hai
  // (OSStatus 560557684 '!int'). Wahan kabhi safal nahi hoga, isliye fail karne ke bajaye
  // skip karo; app foreground me aate hi dobara lag jaata hai.
  if (force && isConfigured && AppState.currentState !== "active") return;
  if (configuringPromise) return configuringPromise;

  configuringPromise = (async () => {
    try {
      if (Platform.OS === "android" && !isExpoGo && !permissionRequested) {
        permissionRequested = true;
        try {
          await requestNotificationPermissionsAsync();
        } catch (err) {
          console.log("[AudioPriority] Notification permission request error:", err);
        }
      }

      await setAudioModeAsync({
        playsInSilentMode: true,
        interruptionMode: "doNotMixPersistent",
        interruptionModeAndroid: "doNotMix",
        shouldPlayInBackground: true,
        allowsRecording: false,
        shouldRouteThroughEarpiece: false,
      });
      await setIsAudioActiveAsync(true);
      if (!isConfigured) {
        console.log("[AudioPriority] Audio session initialized (exclusive audio focus, background active)");
      }
      isConfigured = true;
    } catch (error) {
      console.warn("[AudioPriority] Failed to configure audio priority:", error);
    } finally {
      configuringPromise = null;
    }
  })();

  return configuringPromise;
}

/** Lock screen pe dikhne wali info. */
type LockMeta = {
  title?: string;
  artist?: string;
  albumTitle?: string;
  artworkUrl?: string;
};

/** Khaali / undefined fields hata ke saaf metadata. */
function cleanMeta(metadata?: LockMeta) {
  if (!metadata) return undefined;
  return {
    title: metadata.title || "One Melody",
    artist: metadata.artist || "Unknown Artist",
    albumTitle: metadata.albumTitle || "One Melody",
    artworkUrl:
      typeof metadata.artworkUrl === "string" &&
      metadata.artworkUrl.startsWith("http")
        ? metadata.artworkUrl
        : undefined,
  };
}

/**
 * Player pe lock screen controls safe tareeke se chalu / band karo.
 *
 * - Pehli baar: `setActiveForLockScreen(true, ...)`.
 * - Pehle se chalu: sirf metadata update (Android pe dobara chalu karne se
 *   MediaSession / foreground service naya banta hai).
 * - `force = true` (sirf iOS): chalu hone par bhi `setActiveForLockScreen(true, ...)` dobara.
 *   Isse Now Playing + remote commands dobara register hote hain jab
 *   iOS ne unhe chhod diya ho (kisi aur player ne audio session badla, app
 *   background se wapas aaya, wagairah).
 *
 * "active" flag SIRF native call safal hone ke BAAD lagta hai, taaki fail hua call
 * agli baar dobara try ho, hamesha ke liye chhoot na jaaye.
 */
export function safeSetActiveForLockScreen(
  player: AudioPlayer | AudioPlaylist | null | undefined,
  active: boolean,
  metadata?: any,
  options?: any,
  force = false,
  hardClear = false
): void {
  if (!player) {
    console.warn("[LockScreen] Cannot configure lock screen: player is null or undefined");
    return;
  }

  // Android ke Expo Go me AudioControlsService hai hi nahi (manifest me nahi)
  if (Platform.OS === "android" && isExpoGo) {
    return;
  }

  try {
    if (active) {
      const alreadyActive = Boolean((player as any)._isLockScreenActive);
      const isIOS = Platform.OS === "ios";
      // iOS pe MediaController.shared ek hi (singleton) hai. setActiveForLockScreen(true) call karne se
      // lock screen wapas milti hai aur MPNowPlayingInfoCenter pakka update hota hai.
      // Android pe baar baar setActiveForLockScreen call karne se foreground service naya banta hai
      // (stopForeground aur MediaSession release), jo lock screen notification mita deta hai.
      // Isliye Android pe ek baar chalu hone ke baad sirf metadata update karte hain.
      const reactivate = isIOS;

      if (alreadyActive && !reactivate) {
        safeUpdateLockScreenMetadata(player, metadata);
        return;
      }

      const meta = cleanMeta(metadata);
      const cleanOptions = {
        showSeekForward: false,
        showSeekBackward: false,
        showNextTrack: true,
        showPreviousTrack: true,
        seekForwardIntervalSeconds: 10,
        seekBackwardIntervalSeconds: 10,
        // Hamare gaane VOD (recorded) hain. ExoPlayer galti se HLS ko live samjhe to
        // Android lock screen ka seekbar chhupa / band kar deta hai; ye use theek karta hai.
        isLiveStream: false,
        ...(options || {}),
      };

      player.setActiveForLockScreen(true, meta, cleanOptions);

      // Native call safal ho tabhi active mark karo
      (player as any)._isLockScreenActive = true;
      (player as any)._lastAppliedMetadata = meta;
      (player as any)._lastLockScreenOptions = cleanOptions;
    } else {
      (player as any)._isLockScreenActive = false;
      (player as any)._lastAppliedMetadata = undefined;

      // iOS: MediaController singleton hai. Naya player chalu karne se
      // purana khud band ho jaata hai, aur purane player ka native "clear"
      // usse takra ke NAYE player ka Now Playing / remote commands mita sakta hai
      // (gaana badalne pe lock screen player gaayab). Isliye iOS pe sirf
      // JS flags reset karte hain - jab tak poora stop saaf 'hard clear' na maange.
      if (Platform.OS === "ios" && !hardClear) {
        return;
      }

      if (typeof (player as any).clearLockScreenControls === "function") {
        (player as any).clearLockScreenControls();
      } else {
        player.setActiveForLockScreen(false);
      }
    }
  } catch (err) {
    // Chalu karna fail ho to flag false rehne do - agli call dobara try karegi
    if (active) (player as any)._isLockScreenActive = false;
    console.error("[LockScreen] Exception in setActiveForLockScreen:", err);
  }
}

/**
 * Active player ki lock screen info (title, artist, album, artwork) safe tareeke se badlo,
 * MediaSession / Now Playing session tode bina.
 */
export function safeUpdateLockScreenMetadata(
  player: AudioPlayer | AudioPlaylist | null | undefined,
  metadata?: LockMeta
): void {
  if (!player) return;
  if (Platform.OS === "android" && isExpoGo) return;

  const meta = cleanMeta(metadata);
  if (!meta) return;

  // Abhi chalu nahi -> chalu karo (isse metadata bhi lag jaata hai)
  if (!(player as any)._isLockScreenActive) {
    safeSetActiveForLockScreen(player, true, meta, (player as any)._lastLockScreenOptions);
    return;
  }

  const last = (player as any)._lastAppliedMetadata;
  if (
    last &&
    last.title === meta.title &&
    last.artist === meta.artist &&
    last.albumTitle === meta.albumTitle &&
    last.artworkUrl === meta.artworkUrl
  ) {
    return;
  }

  try {
    if (typeof (player as any).updateLockScreenMetadata === "function") {
      (player as any).updateLockScreenMetadata(meta);
    } else {
      player.setActiveForLockScreen(true, meta);
    }
    (player as any)._lastAppliedMetadata = meta;
  } catch (err) {
    console.warn("[LockScreen] Failed to update lock screen metadata:", err);
  }
}