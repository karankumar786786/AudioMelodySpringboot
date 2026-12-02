/** Video modal me queue ke hisaab se aage / peeche jaana. */
import { useRouter } from "expo-router";
import { useDispatch } from "react-redux";
import * as ScreenOrientation from "expo-screen-orientation";
import { audioPlayerService } from "@/service/audioPlayerService";
import { videoService } from "@/service";
import { nextTrack, prevTrack, playSong } from "@/store";
import { hapticFeedback } from "@/utils/haptics";
import { RepeatMode, Song, PlayerSong } from "@/types";

/** Song ya PlayerSong. */
type AnySong = Song | PlayerSong;

/** Pure: gaana poore-video modal me chal sakta hai? */
export function songHasVideo(song: AnySong | null | undefined): boolean {
  return Boolean((song as any)?.fullVideoKey || (song as any)?.videoStreamUrl);
}

/** Pure: queue me `direction` taraf ka padosi gaana; aakhir se shuru pe sirf repeat-all me. */
export function getQueueNeighbour(
  queue: AnySong[],
  currentIndex: number,
  repeatMode: RepeatMode,
  direction: "next" | "prev"
): AnySong | undefined {
  if (direction === "next") {
    const nextIndex = currentIndex + 1;
    if (nextIndex < queue.length) return queue[nextIndex];
    if (repeatMode === "all" && queue.length > 0) return queue[0];
    return undefined;
  }
  const prevIndex = currentIndex - 1;
  if (prevIndex >= 0) return queue[prevIndex];
  if (repeatMode === "all" && queue.length > 0) return queue[queue.length - 1];
  return undefined;
}

/**
 * Video modal khula ho tab next / previous / gaana khatam: agle gaane ka video ho
 * (ya koi related video mile) to video me hi raho, warna modal band karke
 * wapas khadi (portrait) screen pe audio.
 */
export function useVideoQueueNavigation(params: {
  activeSong: AnySong | null | undefined;
  queue: AnySong[];
  currentIndex: number;
  repeatMode: RepeatMode;
  closeVideoToArtwork: () => void;
}) {
  const { activeSong, queue, currentIndex, repeatMode, closeVideoToArtwork } = params;
  const router = useRouter();
  const dispatch = useDispatch();

  /** Video band karke portrait me wapas. */
  const leaveVideo = () => {
    closeVideoToArtwork();
    router.setParams({ mode: "" });
    ScreenOrientation.lockAsync(ScreenOrientation.OrientationLock.PORTRAIT_UP).catch(() => {});
  };

  /** Agla gaana: video ho to video me, warna related video, warna video band. manualUserAction = user ne dabaya. */
  const goToNextVideo = async (manualUserAction: boolean) => {
    const nextSong = getQueueNeighbour(queue, currentIndex, repeatMode, "next");

    if (nextSong && songHasVideo(nextSong)) {
      await (dispatch as any)(nextTrack(manualUserAction));
      audioPlayerService.pause();
      return;
    }

    if (activeSong?.id) {
      try {
        const related = await videoService.getRelatedVideos(activeSong.id, 5);
        const videoTrack = related?.find((s) => s.id !== activeSong.id && Boolean(s.fullVideoKey));
        if (videoTrack) {
          await (dispatch as any)(playSong(videoTrack, related));
          audioPlayerService.pause();
          return;
        }
      } catch {}
    }

    leaveVideo();
    await (dispatch as any)(nextTrack(manualUserAction));
  };

  /** Video khatam = agla (apne aap). */
  const handleVideoTrackEnd = () => goToNextVideo(false);

  /** Next button. */
  const handleVideoNextTrack = async () => {
    hapticFeedback.light();
    await goToNextVideo(true);
  };

  /** Previous button. */
  const handleVideoPrevTrack = async () => {
    hapticFeedback.light();
    const prevSong = getQueueNeighbour(queue, currentIndex, repeatMode, "prev");

    if (prevSong && songHasVideo(prevSong)) {
      await (dispatch as any)(prevTrack(true));
      audioPlayerService.pause();
    } else {
      leaveVideo();
      await (dispatch as any)(prevTrack(true));
    }
  };

  return { handleVideoTrackEnd, handleVideoNextTrack, handleVideoPrevTrack };
}
