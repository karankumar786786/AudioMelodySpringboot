/** HLS player hook: hls.js setup, quality, error pe retry (Safari me native HLS). */
import { useCallback, useEffect, useRef } from "react";
import { qualityLabel, webListen } from "@/lib/web-listen";
import { toast } from "sonner";
import { playerActions, playerStore } from "../../../store/player.store";
import { mapToPlayerSong, type QualityTrack } from "@/lib/player-utils";
import { musicApi } from "@/lib/api";

const MAX_NETWORK_RETRIES = 5;
const MAX_MEDIA_RETRIES = 2;

/** useHlsPlayer hook. */
export function useHlsPlayer(
  audioElement: HTMLAudioElement | null,
  currentSongId: string | undefined,
  streamUrl: string | undefined,
  isPlaying: boolean,
  selectedQuality: "auto" | number,
) {
  const hlsRef = useRef<any>(null);
  const isInternalChange = useRef(false);
  // isPlaying ko ref me rakho - taaki play / pause pe HLS setup dobara na chale
  const isPlayingRef = useRef(isPlaying);
  isPlayingRef.current = isPlaying;

  const networkRetryCountRef = useRef(0);
  const mediaRetryCountRef = useRef(0);
  const retryTimeoutRef = useRef<NodeJS.Timeout | null>(null);

  const syncTracks = useCallback((hls: any) => {
    if (!hls) return;
    const levels = hls.levels || [];
    const tracks: QualityTrack[] = levels.map((level: any, idx: number) => ({
      index: idx,
      bandwidth: level.bitrate,
      label: level.name || `${Math.round(level.bitrate / 1000)}K`,
    }));
    playerActions.setQualityTracks(tracks);
  }, []);

  // Setup aur load - SIRF gaana / stream badle tab, play / pause pe NAHI
  useEffect(() => {
    if (!audioElement) return;
    const _songId = currentSongId;

    let isMounted = true;
    let hlsInstance: any = null;

    // Gaana badle to error ginti reset
    networkRetryCountRef.current = 0;
    mediaRetryCountRef.current = 0;
    if (retryTimeoutRef.current) {
      clearTimeout(retryTimeoutRef.current);
      retryTimeoutRef.current = null;
    }

    /** hls.js load karke source lagao (Safari me native HLS). */
    const initPlayer = async () => {
      try {
        if (hlsRef.current) {
          hlsRef.current.destroy();
          hlsRef.current = null;
        }

        if (streamUrl) {
          console.log("[Player] Loading stream URL:", streamUrl);
          isInternalChange.current = true;

          // hls.js sirf browser me load (dynamic import) - warna Next.js server render me error
          const HlsModule = await import("hls.js");
          const Hls = HlsModule.default;

          if (Hls.isSupported()) {
            const { audioCache } = await import("@/lib/audio-cache");

            class CachedFragmentLoader extends Hls.DefaultConfig.loader {
              load(context: any, config: any, callbacks: any) {
                const url = context.url;
                audioCache
                  .getSegment(url)
                  .then((cached) => {
                    if (cached) {
                      const now = performance.now();
                      const stats = {
                        trequest: now,
                        tfirst: now,
                        tload: now,
                        loaded: cached.byteLength,
                        total: cached.byteLength,
                        bw: 0,
                      };
                      callbacks.onSuccess(
                        { url, data: cached },
                        stats,
                        context,
                        null,
                      );
                      return;
                    }

                    const originalOnSuccess = callbacks.onSuccess;
                    callbacks.onSuccess = (
                      response: any,
                      stats: any,
                      ctx: any,
                      networkDetails: any,
                    ) => {
                      if (response && response.data instanceof ArrayBuffer) {
                        audioCache.putSegment(url, response.data);
                      }
                      originalOnSuccess(response, stats, ctx, networkDetails);
                    };

                    super.load(context, config, callbacks);
                  })
                  .catch(() => {
                    super.load(context, config, callbacks);
                  });
              }
            }

            hlsInstance = new Hls({
              enableWorker: true,
              lowLatencyMode: false,
              fLoader: CachedFragmentLoader as any,
              backBufferLength: 90,
              maxBufferLength: 20,
              maxMaxBufferLength: 20,
              manifestLoadingTimeOut: 15000,
              manifestLoadingMaxRetry: 3,
              manifestLoadingRetryDelay: 1000,
              levelLoadingTimeOut: 15000,
              levelLoadingMaxRetry: 3,
              fragLoadingTimeOut: 20000,
              fragLoadingMaxRetry: 4,
            });
            hlsRef.current = hlsInstance;

            hlsInstance.attachMedia(audioElement);

            hlsInstance.on(Hls.Events.MEDIA_ATTACHED, () => {
              if (isMounted) {
                if (isPlayingRef.current) {
                  playerActions.setIsLoading(true);
                }
                hlsInstance.loadSource(streamUrl);
              }
            });

            hlsInstance.on(Hls.Events.MANIFEST_PARSED, () => {
              if (!isMounted) return;
              networkRetryCountRef.current = 0; // Manifest theek se padha gaya - network errors reset
              playerActions.setIsLoading(false);
              syncTracks(hlsInstance);

              // User ki pehle chuni quality lagao (ho to)
              const activeQuality = playerStore.state.selectedQuality;
              if (activeQuality === "auto") {
                hlsInstance.currentLevel = -1;
              } else {
                const idx = hlsInstance.levels.findIndex(
                  (level: any) => level.bitrate === activeQuality,
                );
                if (idx !== -1) {
                  hlsInstance.currentLevel = idx;
                } else {
                  // Naye gaane me wo bitrate na ho to auto
                  hlsInstance.currentLevel = -1;
                  playerActions.setSelectedQuality("auto");
                }
              }

              // Saved time ho to wahin se
              const savedTime = playerStore.state.currentTime;
              if (
                savedTime > 0 &&
                Math.abs(audioElement.currentTime - savedTime) > 0.5
              ) {
                audioElement.currentTime = savedTime;
              }

              // Abhi ka isPlaying ref se dekho (purana closure nahi)
              if (isPlayingRef.current && !playerStore.state.isVideoActive) {
                audioElement.play().catch((err) => {
                  if (err.name !== "AbortError") {
                    console.warn("[Player] Hls.js autoplay failed:", err);
                  }
                });
              }
            });

            hlsInstance.on(Hls.Events.ERROR, (_event: any, data: any) => {
              if (!isMounted) return;

              if (data.fatal) {
                switch (data.type) {
                  case Hls.ErrorTypes.NETWORK_ERROR: {
                    networkRetryCountRef.current += 1;
                    const attempt = networkRetryCountRef.current;
                    const isManifestError = data.details === "manifestLoadError" || data.details === "manifestLoadTimeOut";

                    if (attempt <= MAX_NETWORK_RETRIES) {
                      // Har baar double intezaar: 1s, 2s, 4s, 8s, 16s
                      const delay = Math.min(Math.pow(2, attempt - 1) * 1000, 16000);
                      console.warn(
                        `[Hls.js] Network error (${data.details}), attempt ${attempt}/${MAX_NETWORK_RETRIES}, retrying in ${delay}ms...`,
                      );
                      if (retryTimeoutRef.current) clearTimeout(retryTimeoutRef.current);
                      retryTimeoutRef.current = setTimeout(async () => {
                        if (isMounted && hlsRef.current) {
                          let effectiveUrl = streamUrl;
                          if (isManifestError && currentSongId && attempt >= 2) {
                            try {
                              const freshRes = await musicApi.songs.getById(currentSongId);
                              if (freshRes?.data) {
                                const freshPlayerSong = mapToPlayerSong(freshRes.data);
                                if (freshPlayerSong.streamUrl && freshPlayerSong.streamUrl !== streamUrl) {
                                  effectiveUrl = freshPlayerSong.streamUrl;
                                  playerStore.setState((s) => ({
                                    ...s,
                                    currentSong: s.currentSong ? { ...s.currentSong, ...freshPlayerSong, streamUrl: effectiveUrl } : null,
                                  }));
                                }
                              }
                            } catch {}
                          }
                          if (isManifestError) {
                            // Manifest error pe poora source dobara load - sirf startLoad() manifest dobara nahi laata
                            hlsRef.current.loadSource(effectiveUrl);
                          }
                          hlsRef.current.startLoad();
                        }
                      }, delay);
                    } else {
                      console.error(`[Hls.js] Network retry limit reached after ${MAX_NETWORK_RETRIES} attempts (${data.details}).`);
                      playerActions.setIsLoading(false);
                      toast.error("Stream connection failed", {
                        description: "Network issue loading audio stream. Click to retry.",
                        action: {
                          label: "Retry",
                          onClick: () => {
                            networkRetryCountRef.current = 0;
                            if (hlsRef.current) {
                              hlsRef.current.loadSource(streamUrl);
                              hlsRef.current.startLoad();
                            }
                          },
                        },
                      });
                      if (hlsInstance) {
                        hlsInstance.destroy();
                        hlsRef.current = null;
                      }
                    }
                    break;
                  }
                  case Hls.ErrorTypes.MEDIA_ERROR: {
                    mediaRetryCountRef.current += 1;
                    if (mediaRetryCountRef.current <= MAX_MEDIA_RETRIES) {
                      console.warn(
                        `[Hls.js] Fatal media error (attempt ${mediaRetryCountRef.current}/${MAX_MEDIA_RETRIES}), recovering media...`,
                      );
                      hlsInstance.recoverMediaError();
                    } else {
                      console.error("[Hls.js] Media error recovery failed, swapping audio element state...");
                      // Codec / decode ki gadbad bani rahe to media dobara jodo
                      hlsInstance.swapAudioCodec();
                      hlsInstance.recoverMediaError();
                    }
                    break;
                  }
                  default: {
                    console.error("[Hls.js] Unrecoverable fatal error:", data.details);
                    playerActions.setIsLoading(false);
                    toast.error("Playback error", {
                      description: `Stream error: ${data.details || "Cannot decode track"}.`,
                      action: {
                        label: "Reload",
                        onClick: () => {
                          if (hlsRef.current) {
                            hlsRef.current.loadSource(streamUrl);
                            hlsRef.current.startLoad();
                          }
                        },
                      },
                    });
                    if (hlsInstance) {
                      hlsInstance.destroy();
                      hlsRef.current = null;
                    }
                    break;
                  }
                }
              } else {
                // Chhoti warnings (jaise fragParsingError) jo khud theek ho jaati hain - log mat karo
                if (data.details !== "fragParsingError") {
                  console.debug("[Hls.js] ⚠️ Non-fatal warning details:", data);
                }
              }
            });
          } else if (
            audioElement.canPlayType("application/vnd.apple.mpegurl")
          ) {
            // Browser ka apna HLS (iOS Safari) hai?
            audioElement.src = streamUrl;
            playerActions.setQualityTracks([]); // Safari ke apne HLS me haath se quality nahi

            const savedTime = playerStore.state.currentTime;
            if (
              savedTime > 0 &&
              Math.abs(audioElement.currentTime - savedTime) > 0.5
            ) {
              audioElement.currentTime = savedTime;
            }

            if (isPlayingRef.current && !playerStore.state.isVideoActive) {
              audioElement.play().catch((err) => {
                if (err.name !== "AbortError") {
                  console.warn("[Player] Native HLS autoplay failed:", err);
                }
              });
            }
          } else {
            toast.error("HLS playback is not supported in this browser.");
          }

          setTimeout(() => {
            if (isMounted) isInternalChange.current = false;
          }, 500);
        } else {
          audioElement.src = "";
        }
      } catch (e: any) {
        console.error("[Player] ❌ Hls.js Lifecycle Error:", e);
        isInternalChange.current = false;
      }
    };

    initPlayer();

    return () => {
      isMounted = false;
      if (retryTimeoutRef.current) {
        clearTimeout(retryTimeoutRef.current);
        retryTimeoutRef.current = null;
      }
      if (hlsInstance) {
        hlsInstance.destroy();
        hlsRef.current = null;
      }
    };
    // ZAROORI: isPlaying jaan boojh ke dependency array me NAHI hai.
    // Wo isPlayingRef se track hota hai taaki play / pause karne se
    // HLS instance toot ke naya na bane.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [currentSongId, streamUrl, audioElement, syncTracks]);

  // Quality Switching
  useEffect(() => {
    if (!hlsRef.current) return;
    const hls = hlsRef.current;

    // Levels load ho gaye hon tabhi lagao
    if (!hls.levels || hls.levels.length === 0) return;

    webListen.setQuality(qualityLabel(selectedQuality));
    if (selectedQuality === "auto") {
      hls.currentLevel = -1; // -1 = AUTO quality
    } else {
      const idx = hls.levels.findIndex(
        (level: any) => level.bitrate === selectedQuality,
      );
      if (idx !== -1) {
        hls.currentLevel = idx;
      }
    }
  }, [selectedQuality]);

  return { player: hlsRef.current, isInternalChange };
}
