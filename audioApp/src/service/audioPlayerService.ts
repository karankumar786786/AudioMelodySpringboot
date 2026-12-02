/** App ka audio player (singleton `audioPlayerService`). Screens / Redux isi se play, pause, seek karte hain. */
import { AudioPlayer, AudioStatus } from "expo-audio";
import { Platform } from "react-native";
import { Song, PlayerSong, AudioQuality } from "@/types";
import { store } from "@/store/hook";
import { configureAudioPriority } from "@/utils";
export { configureAudioPriority };
import { mapToPlayerSong } from "@/utils/playerUtils";
import { homeService } from "./homeService";
import {
  setCurrentTime,
  setDuration,
  setBufferedTime,
  setIsLoading,
  setIsPlaying,
  setCurrentSong,
  setSleepTimer,
  setAudioQuality,
  setCrossfadeSeconds,
} from "@/store/playerSlice";
import { PlayerStore } from "@/storage/PlayerStore";
import { audioPlayerPool } from "./audioPlayerPool";
import { LockScreenController } from "./player/lockScreenController";
import { ProgressReporter, serverQuality } from "./player/progressReporter";
import { QueueAdvancer, decideTrackEndAction } from "./player/queueAdvancer";
import { SeekGuard } from "./player/seekGuard";
import { SleepTimer } from "./player/sleepTimer";
import { TransitionController } from "./player/transitionController";
import { clampCrossfadeSeconds } from "./player/transitionMath";
import {
  estimateBufferedSeconds,
  finiteOrNull,
  getRemoteCommand,
  isNaturalTrackEnd,
  resolveDuration,
  shouldShowLoading,
} from "./player/playbackStatus";

/**
 * Audio playback ka bahar wala darwaza (facade): player ka poora jeevan (init, play, pause,
 * resume, seek) yahin hai, aur native status updates `./player/` ke chhote modules ko
 * bhejta hai: queue aage badhana, lock screen, sleep timer, progress report.
 */
export class AudioPlayerService {
  private pool = audioPlayerPool;
  private isInitialized = false;
  private currentPlayingSong: PlayerSong | null = null;
  private onTrackEndCallback: (() => void) | null = null;
  private onRemoteNextTrack: (() => void) | null = null;
  private onRemotePreviousTrack: (() => void) | null = null;
  private remoteSyncInterval: ReturnType<typeof setInterval> | null = null;
  private currentQuality: AudioQuality = "auto";
  private playRequestId = 0;
  private bufferedSeconds = 0;
  private lastLoggedBuffering: boolean | null = null;
  private lastTrackChangeAt = 0;
  private lastProgressRatio = 0;
  private preloadedForSongId: string | null = null;
  private isExplicitlyPaused = false;

  private seekGuard = new SeekGuard();
  private sleepTimer = new SleepTimer();
  private queue = new QueueAdvancer(this.pool);
  private progress = new ProgressReporter(
    () => this.currentPlayingSong,
    () => store.getState().player.audioQuality,
    Platform.OS === "ios" ? "ios" : Platform.OS === "android" ? "android" : "web"
  );
  private lockScreen = new LockScreenController({
    getActivePlayer: () => this.activePlayer,
    getCurrentSong: () => this.currentPlayingSong,
  });
  private transition = new TransitionController({
    pool: this.pool,
    isSeeking: () => this.seekGuard.isSeeking,
    isAdvancing: () => this.queue.isAdvancing,
    isExplicitlyPaused: () => this.isExplicitlyPaused,
    onHandoverDue: () => this.handleTransitionHandover(),
    onSettled: () => this.syncUpcomingPreload(),
    ensurePreload: () => this.syncUpcomingPreload(),
  });

  /** Abhi ka gaana. */
  public get currentSong(): PlayerSong | null {
    return this.currentPlayingSong;
  }

  /** Abhi ke gaane ka listen report ho chuka - dobara mat bhejna. */
  public markCurrentTrackReported(): void {
    this.progress.markReported();
  }

  /**
   * User ne gaana skip kiya: jitna suna wo report karo (kam se kam 5% ho to,
   * 'skipped' mark ke saath - taaki gaane ke heatmap / drop-off me skip bhi gine),
   * phir 'report ho gaya' mark karo taaki gaana badalne par dobara report na ho.
   */
  public reportSkippedListen(): void {
    this.progress.reportPartialListen(this.activePlayer, true);
    this.progress.markReported();
  }

  public setRemoteCommandHandlers(handlers: {
    onNext?: () => void;
    onPrev?: () => void;
  }): void {
    if (handlers.onNext) this.onRemoteNextTrack = handlers.onNext;
    if (handlers.onPrev) this.onRemotePreviousTrack = handlers.onPrev;
  }

  /** Abhi bajne wala native player (pool ka active slot). */
  private get activePlayer(): AudioPlayer | null {
    return this.pool.getActiveSlot()?.player || null;
  }

  /** Gaana khatam hone par extra callback. */
  public setOnTrackEnd(callback: (() => void) | null) {
    this.onTrackEndCallback = callback;
  }

  /** Ek baar setup: audio priority, 3-player pool, queue subscription, Redux sync heartbeat, lock screen, crossfade setting. Fail = log, crash nahi. */
  async init(): Promise<void> {
    if (this.isInitialized) return;

    try {
      await configureAudioPriority();
      await this.pool.init();

      this.pool.setStatusListener((status: AudioStatus, song: PlayerSong | null) => {
        this.handlePlaybackStatusUpdate(status, song);
      });

      this.initQueueSubscription();
      this.startRemoteSyncHeartbeat();
      this.lockScreen.subscribeToAppState();
      this.restoreCrossfadeSetting();

      this.isInitialized = true;
      console.log(
        "[AudioPlayerService] Successfully initialized 3-player rotation pool and queue subscription"
      );
    } catch (error) {
      console.error(
        "[AudioPlayerService] Failed to initialize audio player engine:",
        error
      );
    }
  }

  /** Har 1 second: Redux ka isPlaying native player se alag ho (aur buffering na ho) to Redux theek karo - lock screen se pause / play ke baad UI sahi rahe. */
  private startRemoteSyncHeartbeat(): void {
    if (this.remoteSyncInterval) return;
    this.remoteSyncInterval = setInterval(() => {
      const player = this.activePlayer;
      if (!player || this.queue.isAdvancing || this.seekGuard.isSeeking) return;
      const isReduxPlaying = store.getState().player.isPlaying;
      const isNativePlaying = Boolean((player as any).playing);

      if (isReduxPlaying !== isNativePlaying) {
        const isBuffering = Boolean((player as any).isBuffering);
        if (!isBuffering) {
          store.dispatch(setIsPlaying(isNativePlaying));
        }
      }
    }, 1000);
  }

  /** Agli queue change pe apne aap mat bajao (ek baar). */
  public suppressAutoPlayOnce(): void {
    this.queue.suppressAutoPlayOnce();
  }

  /** Queue ko batao ki aakhri kaunsa gaana / index chala. */
  public setLastPlayed(songId: string, index: number): void {
    this.queue.setLastPlayed(songId, index);
  }

  /** Redux queue ka gaana badle to play() chalao. */
  public initQueueSubscription(): void {
    this.queue.subscribe((song) => this.play(song));
  }

  /** Lock screen / headphone ke commands (next, previous, +-10s). Command tha to true. */
  private handleRemoteCommand(status: AudioStatus): boolean {
    const command = getRemoteCommand(status);
    if (!command) return false;
    const cur = typeof status.currentTime === "number" ? status.currentTime : 0;
    switch (command) {
      case "nextTrack":
        console.log("[AudioPlayerService] Remote next track command from lock screen");
        this.onRemoteNextTrack?.();
        break;
      case "previousTrack":
        console.log("[AudioPlayerService] Remote previous track command from lock screen");
        this.onRemotePreviousTrack?.();
        break;
      case "skipForward":
        this.seek(cur + 10);
        break;
      case "skipBackward":
        this.seek(Math.max(0, cur - 10));
        break;
    }
    return true;
  }

  /** Native player ke har status update pe: time, duration, buffering, preload, lock screen, progress save, crossfade aur gaana khatam - sab yahin se. */
  private handlePlaybackStatusUpdate(status: AudioStatus, slotSong: PlayerSong | null): void {
    if (!status) return;

    // Lock screen se aaye seek / skip commands
    if (this.handleRemoteCommand(status)) return;

    const dispatch = store.dispatch;
    const reportedTime = finiteOrNull(status.currentTime);

    // Abhi ka time seek guard ke saath milao (seek ke beech purana time na dikhe)
    if (reportedTime !== null && this.seekGuard.acceptTime(reportedTime)) {
      dispatch(setCurrentTime(reportedTime));
    }

    // Duration sync
    if (
      typeof status.duration === "number" &&
      !isNaN(status.duration) &&
      status.duration > 0
    ) {
      dispatch(setDuration(status.duration));
    }

    const isPlaying = Boolean(status.playing);
    const isBuffering = Boolean(status.isBuffering);
    const isLoaded = Boolean((status as any).isLoaded ?? true);

    // Listening detail (kya chala, seeks, stalls) - sirf screen wale gaane ki.
    if (!slotSong || slotSong.id === this.currentPlayingSong?.id) {
      this.progress.onStatus(reportedTime, isPlaying, isBuffering);
    }

    // Buffering ka log sirf bajte waqt - pause me faltu logs na bharein
    if (isPlaying && isBuffering !== this.lastLoggedBuffering) {
      this.lastLoggedBuffering = isBuffering;
      console.log(
        `[Buffer] ${isBuffering ? "🔴 BUFFERING" : "🟢 buffered"} | "${this.currentPlayingSong?.title || slotSong?.title}" | pos=${(status.currentTime ?? 0).toFixed(1)}s | est=${this.bufferedSeconds.toFixed(1)}s | playing=${isPlaying}`
      );
    }
    dispatch(setIsPlaying(isPlaying));

    dispatch(
      setIsLoading(
        shouldShowLoading({
          isLoaded,
          isPlaying,
          isBuffering,
          isExplicitlyPaused: this.isExplicitlyPaused,
          bufferedSeconds: this.bufferedSeconds,
          currentTime: status.currentTime ?? 0,
        })
      )
    );

    // Ek baar ka preload: agle gaane Standby 1 aur 2 me buffer karna shuru karo,
    // lekin SIRF jab abhi wala gaana sach me bajne lage - taaki bandwidth ke liye ladai na ho
    if (
      isPlaying &&
      !isBuffering &&
      this.currentPlayingSong &&
      this.preloadedForSongId !== this.currentPlayingSong.id
    ) {
      this.preloadedForSongId = this.currentPlayingSong.id;
      this.syncUpcomingPreload();
    }

    // Awaaz sach me nikalne lage aur duration pata ho, tab lock screen active pakka karo
    const dur = resolveDuration(status, this.currentPlayingSong?.duration || 0);
    this.lockScreen.onStatus(isPlaying, dur);

    // Beech beech me position save karo (phone + server)
    if (
      status.playing &&
      typeof status.currentTime === "number" &&
      status.currentTime > 0
    ) {
      this.progress.onPlayingStatus(status.currentTime, status.duration);
    }

    // Kitna buffer hua, Redux me
    const buffered = estimateBufferedSeconds({
      nativeBuffered:
        (status as any)?.bufferedPosition ?? (this.activePlayer as any)?.bufferedPosition,
      previousEstimate: this.bufferedSeconds,
      currentTime: reportedTime ?? 0,
      duration: dur,
      isPlaying,
      isBuffering,
    });
    if (buffered !== null) {
      this.bufferedSeconds = buffered;
      dispatch(setBufferedTime(buffered));
    }

    if (dur > 0 && reportedTime !== null) {
      this.lastProgressRatio = Math.min(1, reportedTime / dur);
    }

    // Gapless / crossfade: play position dekho aur sahi waqt pe agle (pehle se load) gaane ko saunp do
    this.transition.onStatus();

    // Gaana apne aap khatam hua to aage ka kaam
    if (
      isNaturalTrackEnd(status) &&
      !this.seekGuard.isSeeking &&
      !this.queue.isAdvancing &&
      !this.transition.isHandoverPending
    ) {
      this.handleNaturalTrackEnd();
    }
  }

  /**
   * Gapless / crossfade transition saunpne ke point pe pahunchi: queue waise hi aage badhao jaise
   * gaana khatam hone par. Queue play(next) call karti hai, jo aane wale player ko
   * aage laata hai bina jaane wale ko roke (dekho play()).
   */
  private handleTransitionHandover(): void {
    this.queue.beginAdvance();
    this.progress.reportFullListen();
    this.onTrackEndCallback?.();
  }

  /** Gaana khatam: sleep timer ho to ruko, repeat-one ho to wahi dobara, warna agla. */
  private handleNaturalTrackEnd(): void {
    this.queue.beginAdvance();
    this.progress.reportFullListen();

    console.log(
      "[AudioPlayerService] Reached end of track. Determining next action..."
    );
    const state = store.getState();
    const action = decideTrackEndAction({
      sleepTimer: state.player.sleepTimer,
      repeatMode: state.queue.repeatMode,
      hasActivePlayer: Boolean(this.activePlayer),
    });

    if (action === "pause-for-sleep") {
      console.log(
        "[AudioPlayerService] Sleep timer reached (End of track). Pausing playback."
      );
      this.pause();
      store.dispatch(setSleepTimer(null));
      return;
    }

    if (action === "repeat-one") {
      this.progress.resetForNewTrack();
      this.activePlayer?.seekTo(0).then(() => this.activePlayer?.play());
    } else {
      this.onTrackEndCallback?.();
    }
  }

  /**
   * Redux queue ke agle 2 gaane Standby 1 aur 2 me load karo.
   */
  public syncUpcomingPreload(): void {
    this.queue.syncUpcomingPreload();
  }

  /**
   * PlayerSong me badlo; stream key na ho to poora gaana API se lao.
   * `fetched` batata hai ki network call hui ya nahi (taaki caller dobara check kar sake
   * ki uski play request ab bhi taaza hai - beech me user ne doosra gaana na daba diya ho).
   */
  private async hydrate(
    song: Song | PlayerSong
  ): Promise<{ playerSong: PlayerSong; fetched: boolean }> {
    let playerSong: PlayerSong = (song as PlayerSong).audioStreamUrl
      ? (song as PlayerSong)
      : mapToPlayerSong(song);

    if (!playerSong.songKey && playerSong.id) {
      try {
        const fullSong = await homeService.getSongById(playerSong.id);
        if (fullSong?.songKey) {
          playerSong = mapToPlayerSong(fullSong);
        }
      } catch (e) {
        console.warn("[AudioPlayerService] Hydration fallback note:", e);
      }
      return { playerSong, fetched: true };
    }
    return { playerSong, fetched: false };
  }

  /**
   * `song` ko queue ke abhi wale index pe chalao.
   * Gaana Standby 1 ya 2 me pehle se ho to turant (0ms) badal do.
   * Warna seedha Active slot me load karo aur agle gaane standby me taiyar karo.
   */
  public async play(
    song: Song | PlayerSong,
    startTime = 0,
    force = false,
    autoplay = true
  ): Promise<void> {
    const requestId = ++this.playRequestId;
    this.queue.setLastPlayedSongId(song.id);

    await this.init();
    if (requestId !== this.playRequestId) return;

    // Wahi gaana dobara (quality badli, restart) - ye skip nahi hai.
    this.progress.reportPartialListen(this.activePlayer, song.id !== this.currentPlayingSong?.id);

    const { playerSong, fetched } = await this.hydrate(song);
    if (fetched && requestId !== this.playRequestId) return;

    console.log(
      `▶ [AudioPlayerService:PLAY] "${playerSong.title}" - ${playerSong.artistName} [ID: ${playerSong.id}]`
    );

    const state = store.getState();
    const currentQuality = state.player.audioQuality || "auto";
    this.currentQuality = currentQuality;
    const queue = state.queue.queue;
    const currentIndex = state.queue.currentIndex;

    const queueSongs = queue && queue.length > 0 ? queue : [playerSong];
    const targetIndex =
      currentIndex >= 0 &&
      currentIndex < queueSongs.length &&
      queueSongs[currentIndex].id === playerSong.id
        ? currentIndex
        : Math.max(0, queueSongs.findIndex((s) => s.id === playerSong.id));

    // Wahi gaana wahi position pe pehle se hai aur force nahi - bas resume
    if (
      !force &&
      this.currentPlayingSong?.id === playerSong.id &&
      startTime === 0
    ) {
      if (store.getState().player.isPlaying) return;
      this.resume();
      return;
    }

    this.queue.isAdvancing = false;
    this.isExplicitlyPaused = false;
    this.currentPlayingSong = playerSong;
    this.progress.resetForNewTrack();
    this.queue.setLastPlayed(playerSong.id, targetIndex);
    this.lastProgressRatio = 0;
    this.bufferedSeconds = startTime;
    this.lockScreen.resetSync(null);

    store.dispatch(setCurrentSong(playerSong));
    store.dispatch(setCurrentTime(startTime));
    store.dispatch(setBufferedTime(startTime));
    if (playerSong.duration) {
      store.dispatch(setDuration(playerSong.duration));
    }
    store.dispatch(setIsLoading(true));

    const now = Date.now();
    console.log(
      `[Track] ⏭ start "${playerSong.title}" | +${this.lastTrackChangeAt ? now - this.lastTrackChangeAt : 0}ms since last change`
    );
    this.lastTrackChangeAt = now;

    // 0. Gapless / crossfade: aane wala player pehle se baj raha hai.
    //    Use aage lao, jaane wale ko roke bina - wo fade out hoga / aakhir tak bajega.
    const handover =
      startTime === 0 && !force && this.transition.isHandoverFor(playerSong.id)
        ? this.transition.handoverTarget()
        : null;
    if (handover) {
      console.log(
        `[AudioPlayerPool] ⚡ Transition handover to "${playerSong.title}" from ${handover.role} (volume ${handover.volume.toFixed(2)}).`
      );
      this.preloadedForSongId = playerSong.id;
      this.bufferedSeconds = 10;
      store.dispatch(setBufferedTime(10));
      store.dispatch(setIsPlaying(autoplay));
      store.dispatch(setIsLoading(false));

      this.transition.markHandedOver();
      await this.pool.promoteStandby(handover.role, currentQuality, {
        keepOutgoingPlaying: true,
        incomingVolume: handover.volume,
      });
      PlayerStore.saveLastSong(playerSong, 0);
      this.syncUpcomingPreload();
      return;
    }
    // Koi aur play request (skip, jump, quality) chal rahi transition ko cancel karti hai.
    if (this.transition.isRunning) await this.transition.cancel("skip");

    // 1 aur 2. Gaana Standby 1 ya 2 me taiyar hai: turant (0ms) badal do
    for (const role of ["standby1", "standby2"] as const) {
      const standby = this.pool.getStandbySlot(role);
      if (startTime === 0 && !force && standby.song?.id === playerSong.id) {
        console.log(
          `[AudioPlayerPool] ⚡ Zero-delay gapless handover! Playing "${playerSong.title}" from ${role === "standby1" ? "Standby 1" : "Standby 2"}.`
        );
        this.preloadedForSongId = playerSong.id;
        this.bufferedSeconds = 10;
        store.dispatch(setBufferedTime(10));
        store.dispatch(setIsPlaying(autoplay));
        store.dispatch(setIsLoading(false));

        await this.pool.promoteStandby(role, currentQuality);
        PlayerStore.saveLastSong(playerSong, 0);

        // Naye agle gaane pool me taiyar karo
        this.syncUpcomingPreload();
        return;
      }
    }

    // 3. FALLBACK: seedha Active slot me load (app start / kahin bhi jump)
    await this.pool.loadActive(playerSong, currentQuality, startTime, autoplay);

    store.dispatch(setIsPlaying(autoplay));
    store.dispatch(setIsLoading(false));
    PlayerStore.saveLastSong(playerSong, startTime);

    // Agle gaanon ke liye Standby 1 aur 2 taiyar
    this.syncUpcomingPreload();

    if (autoplay) {
      this.lockScreen.refreshStaggered(() => store.getState().player.isPlaying);
    }
  }

  /**
   * App khulne pe pichhla gaana aur position active slot me load karo, bajao mat.
   */
  public async primeRestoredPlayback(
    song: Song | PlayerSong,
    startTime = 0
  ): Promise<void> {
    await this.init();
    const { playerSong } = await this.hydrate(song);

    this.currentPlayingSong = playerSong;
    this.progress.resetForNewTrack();
    this.queue.setLastPlayedSongId(playerSong.id);
    this.bufferedSeconds = startTime;
    this.lockScreen.resetSync(false);

    const quality = store.getState().player.audioQuality || "auto";
    await this.pool.loadActive(playerSong, quality, startTime, false);
    this.refreshLockScreen(true);
  }

  /** Pause karo aur position yaad rakho (user ne roka - apne aap resume nahi). */
  public pause(): void {
    const player = this.activePlayer;
    if (!player) return;
    this.isExplicitlyPaused = true;
    player.pause();
    this.transition.pause();
    this.lockScreen.resetSync(false);
    store.dispatch(setIsPlaying(false));
    store.dispatch(setIsLoading(false));
    if (typeof player.currentTime === "number" && player.currentTime >= 0) {
      PlayerStore.savePlaybackPosition(player.currentTime);
      this.progress.syncServerProgress(player.currentTime, player.duration);
    }
    this.refreshLockScreen(true);
  }

  /** Resume karo. Koi gaana load na ho to load karke chalao; gaana khatam pe ho to shuru se. */
  public resume(): void {
    this.isExplicitlyPaused = false;
    configureAudioPriority(true).catch(() => {});
    this.lockScreen.resetSync(null);

    const activeSlot = this.pool.getActiveSlot();
    const hasSongLoaded = Boolean(activeSlot?.song && activeSlot?.resolvedUri);

    // Active player me abhi koi gaana nahi (app start ka fallback)
    if (!hasSongLoaded || !this.currentPlayingSong) {
      const state = store.getState();
      const songToPlay =
        this.currentPlayingSong ||
        state.player.currentSong ||
        state.queue.queue[state.queue.currentIndex];
      if (songToPlay) {
        const savedTime = state.player.currentTime || 0;
        this.play(songToPlay, savedTime, true, true);
        return;
      }
    }

    const player = this.activePlayer;
    if (!player) return;

    // Active player ki awaaz kholo (shayad chup / standby haalat me load hua tha),
    // ya crossfade beech me ruka ho to volume curve pe wahi jagah wapas.
    player.volume = this.transition.activeVolume() ?? 1.0;
    this.transition.resume();
    const curTime = player.currentTime || 0;
    const dur = player.duration || 0;
    if (dur > 0 && curTime >= dur - 0.5 && !this.transition.isRunning) {
      player.seekTo(0).then(() => {
        player.play();
        this.refreshLockScreen(true);
      });
    } else {
      player.play();
      this.refreshLockScreen(true);
    }
    store.dispatch(setIsPlaying(true));
    store.dispatch(setIsLoading(false));

    // Native AVPlayer / ExoPlayer rate = 1.0 pe aane ke baad thoda thoda ruk ke lock screen refresh
    this.lockScreen.refreshStaggered(() => store.getState().player.isPlaying);
  }

  /** Lock screen pe gaane ki info update. */
  public updateLockScreen(song?: PlayerSong | Song | null, force = true): void {
    this.lockScreen.update(song, force);
  }

  /** Lock screen dobara set. */
  public refreshLockScreen(force = true): void {
    this.lockScreen.refresh(force);
  }

  /** Baj raha hai to pause, warna resume. */
  public togglePlay(): void {
    const player = this.activePlayer;
    if (!player) {
      this.resume();
      return;
    }
    if (player.playing) {
      this.pause();
    } else {
      this.resume();
    }
  }

  /** Diye second pe jao (seek guard ke saath, transition ke beech bhi sahi). */
  public async seek(seconds: number): Promise<void> {
    const player = this.activePlayer;
    if (!player) return;
    const safeTime = Math.max(0, seconds);
    const seekId = this.seekGuard.begin(safeTime);
    // Transition ke beech seek: aadhe se pehle fade wapas lo (nayi position fade window me ho
    // to dobara shuru hota hai); aadhe ke baad aane wale gaane pe khatam karo.
    if (this.transition.isRunning) await this.transition.cancel("seek");

    this.bufferedSeconds = Math.max(this.bufferedSeconds, safeTime + 20);
    store.dispatch(setCurrentTime(safeTime));
    store.dispatch(setBufferedTime(this.bufferedSeconds));
    PlayerStore.savePlaybackPosition(safeTime);
    this.progress.listen.seek((player.currentTime || 0) * 1000, safeTime * 1000);

    try {
      await player.seekTo(safeTime);
      this.seekGuard.markResolved(seekId);
    } catch (err) {
      console.warn(`[AudioPlayerService] seekTo(${safeTime}) error:`, err);
      this.seekGuard.fail(seekId);
    }
  }

  /** Volume (0-1). */
  public setVolume(vol: number): void {
    const player = this.activePlayer;
    if (player) {
      player.volume = Math.max(0, Math.min(1, vol));
    }
  }

  /** Speed (1 = normal). */
  public setPlaybackRate(rate: number): void {
    const player = this.activePlayer;
    if (player) {
      (player as any).playbackRate = rate;
    }
  }

  /**
   * Crossfade kitne second: 0 (band, gapless) se 12. Player storage me save hota hai.
   */
  public setCrossfade(seconds: number): void {
    const value = clampCrossfadeSeconds(seconds);
    store.dispatch(setCrossfadeSeconds(value));
    PlayerStore.saveCrossfadeSeconds(value);
  }

  /** Abhi ka crossfade (second). */
  public getCrossfade(): number {
    return store.getState().player.crossfadeSeconds ?? 0;
  }

  /** Storage se crossfade setting wapas lao. */
  private restoreCrossfadeSetting(): void {
    PlayerStore.getCrossfadeSeconds().then((saved) => {
      if (saved !== null) {
        store.dispatch(setCrossfadeSeconds(clampCrossfadeSeconds(saved)));
      }
    });
  }

  /**
   * Sleep timer (minute me). Crossfade ke beech chale to dono players saath ruk jaate hain aur
   * agli baar play pe fade wahin se chalta hai.
   */
  public setSleepTimer(minutes: number | null): void {
    this.sleepTimer.set(minutes, (m) => {
      console.log(`[AudioPlayerService] Sleep timer finished (${m}m). Pausing.`);
      this.pause();
      store.dispatch(setSleepTimer(null));
    });
  }

  /** Quality badlo - koi gaana load ho to nayi quality se wahi position pe dobara load (baj raha tha to bajta rahe). */
  public setAudioQuality(quality: AudioQuality): void {
    store.dispatch(setAudioQuality(quality));
    console.log(
      `[AudioPlayerService] Audio quality preference set to "${quality}". Applies to streaming tracks.`
    );
    this.currentQuality = quality;
    this.progress.listen.setQuality(serverQuality(quality));
    if (this.currentPlayingSong) {
      const curTime = this.activePlayer?.currentTime || 0;
      const wasPlaying = Boolean(this.activePlayer?.playing);
      this.play(this.currentPlayingSong, curTime, true, wasPlaying);
    }
  }

  /** Abhi kitne second. */
  public getCurrentTime(): number {
    return this.activePlayer?.currentTime ?? 0;
  }

  /** Baj raha hai? */
  public isPlaying(): boolean {
    return this.activePlayer?.playing ?? false;
  }

  /** Abhi ka gaana. */
  public getCurrentSong(): PlayerSong | null {
    return this.currentPlayingSong;
  }

  /** Sab band aur saaf (logout pe): timers, transition, queue, lock screen, pool. Error = log. */
  public stopAndReset(): void {
    try {
      if (this.remoteSyncInterval) {
        clearInterval(this.remoteSyncInterval);
        this.remoteSyncInterval = null;
      }
      this.lockScreen.clearResumeTimer();
      this.seekGuard.clear();
      this.sleepTimer.clear();
      this.transition.reset();
      this.progress.reportPartialListen(this.activePlayer, false);
      this.currentPlayingSong = null;
      this.progress.resetForNewTrack();
      this.queue.reset();
      this.lockScreen.resetSync(null);
      this.bufferedSeconds = 0;
      this.preloadedForSongId = null;
      this.pool.resetAll();
    } catch (e) {
      console.warn("[AudioPlayerService] Error during stopAndReset:", e);
    }
  }
}

/** Poore app ka ek hi player service. */
export const audioPlayerService = new AudioPlayerService();
