/** Song screen ka saara data ek hook me. */
import { useEffect, useMemo, useRef } from "react";
import { useRouter } from "expo-router";
import { useQuery } from "@tanstack/react-query";
import { useDispatch, useSelector } from "react-redux";
import { AppState } from "@/store/hook";
import { homeService, artistService } from "@/service";
import { useSongInfo } from "@/hooks/useSongInfo";
import {
  playSong,
  setDominantColor,
  selectIsFavourite,
  selectIsSongInAnyPlaylist,
} from "@/store";
import { getImageUrl, useDominantColor } from "@/utils";

/**
 * Song screen ko jo kuch chahiye: player / queue state, dikhane wala gaana
 * (player ka abhi ka, queue ka, ya id se laaya hua), uski like / dislike / playlist
 * haalat, Wikipedia info, artwork, main rang aur artist follow data.
 * Route ka id bajte gaane ke saath milata hai, aur deep link pe apne aap bajata hai.
 */
export function useSongScreenData(id: string | undefined) {
  const router = useRouter();
  const dispatch = useDispatch();

  // DHYAN: currentTime sirf PlayerScrubber me padha jaata hai - warna poori screen har 250ms re-render hoti
  const currentSong = useSelector((state: AppState) => state.player.currentSong);
  const isPlaying = useSelector((state: AppState) => state.player.isPlaying);
  const isLoading = useSelector((state: AppState) => state.player.isLoading);
  const duration = useSelector((state: AppState) => state.player.duration);
  const bufferedTime = useSelector((state: AppState) => state.player.bufferedTime || 0);
  const repeatMode = useSelector((state: AppState) => state.queue.repeatMode);
  const isShuffle = useSelector((state: AppState) => state.queue.isShuffle);
  const queue = useSelector((state: AppState) => state.queue.queue);
  const currentIndex = useSelector((state: AppState) => state.queue.currentIndex);

  const upcomingCount = useMemo(() => {
    if (!queue || queue.length === 0) return 0;
    return Math.max(0, queue.length - (currentIndex + 1));
  }, [queue, currentIndex]);

  // Zaroorat ho to backend se gaane ki jaankari (player me pehle se na ho tab)
  const { data: fetchedSong, isLoading: isFetching, isError, error } = useQuery({
    queryKey: ["song", id],
    queryFn: () => homeService.getSongById(id!),
    enabled: Boolean(id && (!currentSong || currentSong.id !== id)),
  });

  // Kaunsa gaana dikhana: id mile to player ka abhi wala, phir queue wala, warna API se laaya
  const activeSong =
    currentSong && String(currentSong.id) === String(id)
      ? currentSong
      : (queue?.find((s) => String(s.id) === String(id)) || fetchedSong || currentSong);
  const targetSongId = (activeSong?.id || id) ? String(activeSong?.id || id) : undefined;
  const isLiked = useSelector((state: AppState) => selectIsFavourite(state, targetSongId));
  const isDisliked = useSelector((state: AppState) =>
    targetSongId ? state.queue.dislikedSongIds?.includes(targetSongId) : false
  );
  const isSongInAnyPlaylist = useSelector((state: AppState) =>
    selectIsSongInAnyPlaylist(state, targetSongId)
  );

  // Wikipedia se gaane / artist ki jaankari
  const { data: songInfo, isLoading: isSongInfoLoading } = useSongInfo(
    activeSong?.title,
    activeSong?.artistName
  );

  // Artist ki Wikipedia photo ka asli aspect ratio
  const artistImgAspectRatio = useMemo(() => {
    if (songInfo?.artist?.imageWidth && songInfo?.artist?.imageHeight) {
      const ratio = songInfo.artist.imageWidth / songInfo.artist.imageHeight;
      return Math.max(0.72, Math.min(1.33, ratio));
    }
    return 1;
  }, [songInfo?.artist?.imageWidth, songInfo?.artist?.imageHeight]);

  const posterUrl: string | undefined =
    (activeSong as any)?.posterUrl ||
    (activeSong as any)?.coverUrl ||
    (activeSong?.imageKey
      ? getImageUrl(activeSong.imageKey, {
          width: 720,
          height: 720,
          focus: "auto",
          aspectRatio: "1-1",
          quality: 90,
        })
      : undefined);

  const fallbackKey = `${activeSong?.title || ""}-${activeSong?.artistName || ""}-${activeSong?.id || ""}`;
  const dominantTheme = useDominantColor(posterUrl, fallbackKey);

  useEffect(() => {
    if (dominantTheme?.dominantColor) {
      dispatch(setDominantColor(dominantTheme.dominantColor));
    }
  }, [dominantTheme?.dominantColor, dispatch]);

  // Artist ki jaankari (profile pe jaane ke liye artistId)
  const { data: artistFollowData } = useQuery({
    queryKey: ["artist-follow-status", activeSong?.artistName],
    queryFn: () => artistService.getFollowStatus(activeSong!.artistName),
    enabled: Boolean(activeSong?.artistName),
    staleTime: 1000 * 60 * 5,
  });

  // Gaana aage badhe to route ka id bhi badlo
  useEffect(() => {
    if (currentSong?.id && currentSong.id !== id) {
      router.setParams({ id: currentSong.id });
    }
  }, [currentSong?.id, id]);

  // Deep link se app khula aur kuch baj nahi raha - to ye gaana bajao
  const hasAutoPlayedRef = useRef(false);
  useEffect(() => {
    if (!currentSong && fetchedSong && !hasAutoPlayedRef.current) {
      hasAutoPlayedRef.current = true;
      (dispatch as any)(playSong(fetchedSong));
    }
  }, [currentSong, fetchedSong, dispatch]);

  return {
    currentSong,
    isPlaying,
    isLoading,
    duration,
    bufferedTime,
    repeatMode,
    isShuffle,
    queue,
    currentIndex,
    upcomingCount,
    fetchedSong,
    isFetching,
    isError,
    error,
    activeSong,
    targetSongId,
    isLiked,
    isDisliked,
    isSongInAnyPlaylist,
    songInfo,
    isSongInfoLoading,
    artistImgAspectRatio,
    posterUrl,
    dominantTheme,
    artistFollowData,
  };
}
