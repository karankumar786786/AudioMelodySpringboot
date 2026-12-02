/**
 * 3 audio players ka pool (active + 2 standby) - gaane bina gap ke badalne ke liye.
 * Agle 2 gaane pehle se load rehte hain, isliye "next" dabate hi turant bajte hain.
 * Lock screen ke iOS / Android ke nakhre bhi yahin sambhale hain (neeche comments dekho).
 */
import { Platform } from "react-native";
import { createAudioPlayer, AudioPlayer, AudioStatus } from "expo-audio";
import { Song, PlayerSong, AudioQuality } from "@/types";
import { configureAudioPriority, safeSetActiveForLockScreen } from "@/utils/audioConfig";
import { mapToPlayerSong, S3_BASE_URL } from "@/utils/playerUtils";
import { store } from "@/store/hook";
import { activateLockScreenFor } from "./player/lockScreenMetadata";

/** Slot ka role. */
export type SlotRole = "active" | "standby1" | "standby2";

/** Ek slot: native player + usme load gaana + taiyar hai ya nahi. */
export interface PlayerSlot {
  slotId: string;
  role: SlotRole;
  player: AudioPlayer;
  song: PlayerSong | null;
  resolvedUri: string | null;
  isReady: boolean;
  /**
   * True jab ye slot gapless / crossfade transition me hai: active na hote hue bhi baj raha hai,
   * isliye preload ise apne aap pause ya doosre gaane pe set na kare.
   */
  isTransitioning: boolean;
  statusSubscription: { remove: () => void } | null;
}

/** Standby players kitne second aage tak buffer karein. Active player system default (0 = koi limit nahi) use karta hai. */
const STANDBY_FORWARD_BUFFER = 10;

/**
 * preferredForwardBufferDuration safe tareeke se set karo (0 = system default / koi limit nahi).
 * expo-audio ka version support na kare to chupchap ignore.
 */
function setForwardBuffer(player: AudioPlayer, seconds: number) {
  try {
    (player as any).preferredForwardBufferDuration = seconds;
  } catch {}
}

/**
 * Slot ke role ke hisaab se buffer setting lagao (active = bina limit, standby = limit).
 */
function applyBufferPolicy(slot: PlayerSlot) {
  setForwardBuffer(
    slot.player,
    slot.role === "active" ? 0 : STANDBY_FORWARD_BUFFER,
  );
}

/**
 * Gaane ka stream URL banao, user ki quality setting ke hisaab se (auto = master playlist, warna fixed bitrate).
 */
export function resolveStreamUrl(
  song: Song | PlayerSong,
  quality: AudioQuality = "auto",
): string {
  let uri =
    (song as PlayerSong).audioStreamUrl ||
    (song as PlayerSong).videoStreamUrl ||
    "";

  if (!uri) {
    const key =
      song.songKey ||
      (song as any).audioKey ||
      (song as any).fullVideoKey;
    if (key) {
      const cleanKey = String(key).replace(/^\/+/, "");
      if (cleanKey.startsWith("http://") || cleanKey.startsWith("https://")) {
        uri = cleanKey;
      } else if (cleanKey.endsWith(".mp4")) {
        uri = `${S3_BASE_URL}/${cleanKey}`;
      } else {
        uri = `${S3_BASE_URL}/${cleanKey}/master.m3u8`;
      }
    }
  }

  if (!uri) return "";

  if (quality !== "auto" && uri.includes("master.m3u8")) {
    const cleanBase = uri.replace(/master\.m3u8.*$/, "");
    const qualityMap: Record<AudioQuality, string> = {
      standard: "audio/128kbps/playlist.m3u8",
      high: "audio/240kbps/playlist.m3u8",
      lossless: "audio/320kbps/playlist.m3u8",
      auto: "master.m3u8",
    };
    const subPath = qualityMap[quality];
    if (subPath) {
      return `${cleanBase}${subPath}`;
    }
  }
  return uri;
}

/**
 * 3 native AudioPlayers ka ghoomta (rotation) pool - gaana badalte hi turant bajne ke liye:
 * - Active: abhi baj raha hai aur lock screen control karta hai (buffer ki limit nahi)
 * - Standby 1: agla gaana (N+1) pehle se load + buffer, 0 second pe ruka hua
 * - Standby 2: uske baad wala (N+2), waise hi taiyar
 */
export class AudioPlayerPool {
  private slots: PlayerSlot[] = [];
  private isInitialized = false;
  private onActiveStatusUpdate:
    | ((status: AudioStatus, song: PlayerSong | null) => void)
    | null = null;

  /** Active player ke status updates kise bhejne hain (audioPlayerService). */
  public setStatusListener(
    listener: (status: AudioStatus, song: PlayerSong | null) => void,
  ) {
    this.onActiveStatusUpdate = listener;
  }

  /** 3 players banao (ek hi baar). Unhe listener se jodo. */
  async init(): Promise<void> {
    if (this.isInitialized && this.slots.length === 3) return;

    await configureAudioPriority();

    const roles: SlotRole[] = ["active", "standby1", "standby2"];
    this.slots = roles.map((role, idx) => {
      // DHYAN: yahan preferredForwardBufferDuration nahi. Neeche har role ke hisaab se lagta hai
      // taaki active player pe kabhi limit na lage.
      // keepAudioSessionActive: true - gaana badalte waqt iOS ka audio session chalu rahe,
      // taaki standby ko aage laate waqt purana player pause hone par
      // Lock Screen aur Control Center ke widgets gaayab na hon.
      const player = createAudioPlayer(null, {
        keepAudioSessionActive: true,
        updateInterval: 250,
      });

      const slot: PlayerSlot = {
        slotId: `slot_${idx}_${role}`,
        role,
        player,
        song: null,
        resolvedUri: null,
        isReady: false,
        isTransitioning: false,
        statusSubscription: null,
      };

      applyBufferPolicy(slot);

      // Listener sirf active slot ke updates service ko bhejta hai.
      // Standby taiyar hai ya nahi, wo preloadSlot() aur 'loaded' status se track hota hai.
      const sub = player.addListener(
        "playbackStatusUpdate",
        (status: AudioStatus) => {
          if (slot.role === "active") {
            this.onActiveStatusUpdate?.(status, slot.song);
          } else {
            if ((status as any)?.isLoaded) {
              slot.isReady = true;
            }
            if (status.playing && !slot.isTransitioning) {
              slot.player.pause();
              slot.player.volume = 0;
            }
          }
        },
      );

      slot.statusSubscription = sub;
      return slot;
    });

    this.isInitialized = true;
    console.log(
      "[AudioPlayerPool] Successfully initialized 3-player rotation pool",
    );
  }

  /** Abhi wala (active) slot. */
  getActiveSlot(): PlayerSlot {
    const slot = this.slots.find((s) => s.role === "active");
    return slot || this.slots[0];
  }

  /** Diya hua standby slot. */
  getStandbySlot(role: "standby1" | "standby2"): PlayerSlot {
    const slot = this.slots.find((s) => s.role === role);
    return slot || (role === "standby1" ? this.slots[1] : this.slots[2]);
  }

  /** Jis slot me ye gaana load hai (na ho to null). */
  findSlotBySongId(songId: string): PlayerSlot | null {
    if (!songId) return null;
    return this.slots.find((s) => s.song?.id === songId) || null;
  }

  /**
   * Ek gaana diye hue standby slot me pehle se load karo.
   */
  async preloadSlot(
    role: "standby1" | "standby2",
    song: Song | PlayerSong | null,
    quality: AudioQuality = "auto",
  ): Promise<void> {
    await this.init();
    const slot = this.getStandbySlot(role);
    if (!slot) return;

    // Jo slot fade in / out me hai uska gaana mat badlo. Transition khatam hone par
    // service preload queue dobara sync kar leti hai.
    if (slot.isTransitioning) return;

    if (!song) {
      slot.song = null;
      slot.resolvedUri = null;
      slot.isReady = false;
      return;
    }

    const playerSong: PlayerSong = (song as PlayerSong).audioStreamUrl
      ? (song as PlayerSong)
      : mapToPlayerSong(song);

    const targetUri = resolveStreamUrl(playerSong, quality);
    if (!targetUri) return;

    // Slot me yahi gaana aur yahi URL pehle se ho to waisa hi rehne do
    if (
      slot.song?.id === playerSong.id &&
      slot.resolvedUri === targetUri &&
      slot.isReady
    ) {
      return;
    }

    slot.song = playerSong;
    slot.resolvedUri = targetUri;
    slot.isReady = false;

    try {
      // Standby player chup, ruka hua aur limited buffer wala ho
      applyBufferPolicy(slot);
      slot.player.volume = 0;
      slot.player.pause();

      if (typeof (slot.player as any)?.replaceAsync === "function") {
        await (slot.player as any).replaceAsync({ uri: targetUri });
      } else {
        slot.player.replace({ uri: targetUri });
      }

      // Bachaav: await ke beech slot ka gaana badal gaya ho ya wo active ban gaya ho
      if (slot.song?.id === song.id && slot.role === role) {
        slot.isReady = true;
        console.log(
          `[AudioPlayerPool] Preloaded ${role} for "${song.title}" (${quality}): ${targetUri}`,
        );
      }
    } catch (err) {
      console.warn(
        `[AudioPlayerPool] Failed to preload ${role} for "${song.title}":`,
        err,
      );
      slot.isReady = false;
    }
  }

  /**
   * Standby slot ko turant (0ms) active bana do - agla gaana bina ruke shuru.
   */
  async promoteStandby(
    targetRole: "standby1" | "standby2",
    quality: AudioQuality = "auto",
    options: {
      /**
       * Crossfade / gapless: purana active player bajta rehne do (wo transition wala
       * standby ban jaata hai), pause / mute mat karo.
       */
      keepOutgoingPlaying?: boolean;
      /** Aage laaye player ki volume (default 1). Crossfade ke beech kaam aata hai. */
      incomingVolume?: number;
    } = {},
  ): Promise<PlayerSong | null> {
    await this.init();

    const currentActive = this.getActiveSlot();
    const targetSlot = this.getStandbySlot(targetRole);

    if (!targetSlot.song) {
      return null;
    }

    const promotedSong = targetSlot.song;
    console.log(
      `[AudioPlayerPool] Instant handover! Promoting ${targetRole} ("${promotedSong.title}") to active.`,
    );

    // 1. PEHLE roles ghumao taaki targetSlot turant "active" maana jaaye
    if (targetRole === "standby1") {
      const standby2 = this.getStandbySlot("standby2");
      targetSlot.role = "active";
      standby2.role = "standby1";
      currentActive.role = "standby2";
      currentActive.song = null;
      currentActive.resolvedUri = null;
      currentActive.isReady = false;
    } else {
      targetSlot.role = "active";
      currentActive.role = "standby2";
      currentActive.song = null;
      currentActive.resolvedUri = null;
      currentActive.isReady = false;
    }

    // 1b. Ghumane ke baad har slot ki buffer setting dobara lagao
    //     (naya active = bina limit, peeche gaye / standby = limit)
    for (const slot of this.slots) {
      applyBufferPolicy(slot);
    }

    // 2. Naye player ko PEHLE awaaz ke saath turant chalao
    //    Awaaz turant shuru karne se iOS AVAudioSession ko khaali chuppi nahi dikhti (warna session band ho sakta hai)
    const savedRate = store.getState().player.playbackRate;
    if (typeof savedRate === "number" && savedRate > 0 && savedRate !== 1.0) {
      try {
        (targetSlot.player as any).playbackRate = savedRate;
      } catch {}
    }
    targetSlot.player.volume = options.incomingVolume ?? 1.0;
    targetSlot.isTransitioning = false;
    targetSlot.player.play();

    // 3. Lock screen controls PEHLE naye player pe lagao
    //    Android: AudioControlsService ke andar seedha active player badalta hai,
    //    stopForeground(STOP_FOREGROUND_REMOVE) call kiye bina - isse lock screen widget gaayab nahi hota.
    //    iOS: Now Playing tab register karta hai jab awaaz rate=1.0 pe baj rahi ho.
    activateLockScreenFor(targetSlot.player, promotedSong, true);

    // 4. Purane active ko pause + mute (agar wo fade out / aakhir tak nahi baj raha)
    if (options.keepOutgoingPlaying) {
      currentActive.isTransitioning = true;
    } else {
      currentActive.player.pause();
      currentActive.player.volume = 0;
    }

    // Peeche gaye player ke flags reset - dobara use ho to saaf register ho
    (currentActive.player as any)._isLockScreenActive = false;
    (currentActive.player as any)._lastAppliedMetadata = undefined;

    // Sirf iOS: purane player ko lock screen se alag karne ki baat
    // Android pe safeSetActiveForLockScreen(currentActive, false) KABHI call mat karo!
    // Isse AudioControlsService.clearSessionInternal() -> stopForeground(STOP_FOREGROUND_REMOVE) chalta hai,
    // jo lock screen notification hata deta hai aur Android 12+ pe ForegroundServiceStartNotAllowedException deta hai.
    // iOS: purane player ko native side se clear MAT karo. Upar naya player active karne se
    // MediaController purane ko khud hata deta hai, aur der se aaya native
    // clear naye player ka Now Playing mita sakta hai (gaana badalne par
    // lock screen player gaayab). Sirf JS flags reset karo.
    if (Platform.OS === "ios") {
      safeSetActiveForLockScreen(currentActive.player, false);
    }

    return promotedSong;
  }

  /**
   * Taiyar standby player ko chup (volume 0) shuru karo taaki active ke bajte hue
   * use dheere dheere tez (fade in) kar sakein. Taiyar na ho to null.
   */
  startTransitionIn(role: "standby1" | "standby2"): PlayerSlot | null {
    const slot = this.getStandbySlot(role);
    if (!slot?.song || !slot.isReady) return null;
    slot.isTransitioning = true;
    const savedRate = store.getState().player.playbackRate;
    if (typeof savedRate === "number" && savedRate > 0 && savedRate !== 1.0) {
      try {
        (slot.player as any).playbackRate = savedRate;
      } catch {}
    }
    slot.player.volume = 0;
    slot.player.play();
    return slot;
  }

  /**
   * Transition me slot ka kaam khatam: pause + mute, aur chahe to shuru pe wapas
   * (fade-in wapas lena, taaki baad me normal chal sake).
   */
  async endTransition(slot: PlayerSlot, rewind = false): Promise<void> {
    slot.isTransitioning = false;
    if (slot.role === "active") return;
    try {
      slot.player.pause();
      slot.player.volume = 0;
      if (rewind) {
        await slot.player.seekTo(0);
      }
    } catch (err) {
      console.warn("[AudioPlayerPool] endTransition error:", err);
    }
  }

  /**
   * Gaana seedha active slot me load karo (app start pe, ya aise gaane pe jump jo standby me nahi).
   */
  async loadActive(
    song: Song | PlayerSong,
    quality: AudioQuality = "auto",
    startTime = 0,
    autoplay = true
  ): Promise<PlayerSong | null> {
    await this.init();
    const activeSlot = this.getActiveSlot();
    if (!activeSlot) return null;

    const playerSong: PlayerSong = (song as PlayerSong).audioStreamUrl
      ? (song as PlayerSong)
      : mapToPlayerSong(song);

    const targetUri = resolveStreamUrl(playerSong, quality);
    if (!targetUri) return null;

    activeSlot.song = playerSong;
    activeSlot.resolvedUri = targetUri;
    activeSlot.isReady = false;

    applyBufferPolicy(activeSlot);
    activeSlot.player.volume = autoplay ? 1.0 : 0;

    try {
      if (typeof (activeSlot.player as any)?.replaceAsync === "function") {
        await (activeSlot.player as any).replaceAsync({ uri: targetUri });
      } else {
        activeSlot.player.replace({ uri: targetUri });
      }

      if (startTime > 0) {
        try {
          await activeSlot.player.seekTo(startTime);
        } catch {}
      }

      const savedRate = store.getState().player.playbackRate;
      if (typeof savedRate === "number" && savedRate > 0 && savedRate !== 1.0) {
        try {
          (activeSlot.player as any).playbackRate = savedRate;
        } catch {}
      }

      if (autoplay) {
        activeSlot.player.play();
      } else {
        activeSlot.player.pause();
      }

      activeSlot.isReady = true;

      activateLockScreenFor(activeSlot.player, playerSong, true);

      return playerSong;
    } catch (err) {
      console.warn(
        `[AudioPlayerPool] Failed to load active song "${playerSong.title}":`,
        err
      );
      return null;
    }
  }

  /**
   * Queue ke agle 2 gaane Standby 1 aur 2 me load karo.
   */
  async syncPreloadQueue(
    queue: (Song | PlayerSong)[],
    currentIndex: number,
    quality: AudioQuality = "auto",
  ): Promise<void> {
    if (!queue || queue.length === 0) return;

    const next1 = queue[currentIndex + 1] || null;
    const next2 = queue[currentIndex + 2] || null;

    await Promise.all([
      this.preloadSlot("standby1", next1, quality),
      this.preloadSlot("standby2", next2, quality),
    ]);
  }

  /**
   * Poora band / stop karne par saare slots reset.
   */
  resetAll(): void {
    for (const slot of this.slots) {
      try {
        slot.player.pause();
        slot.player.volume = 0;
        safeSetActiveForLockScreen(slot.player, false, undefined, undefined, false, true);
        slot.song = null;
        slot.resolvedUri = null;
        slot.isReady = false;
        slot.isTransitioning = false;
      } catch {}
    }
  }
}

export const audioPlayerPool = new AudioPlayerPool();