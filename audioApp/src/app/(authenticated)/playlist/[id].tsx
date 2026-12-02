/** Admin playlist screen: video / cover, gaane (infinite), play / share. */
import { useMemo } from "react";
import {
  View,
  Text,
  StyleSheet,
  FlatList,
  TouchableOpacity,
  ActivityIndicator,
  RefreshControl,
  Share,
} from "react-native";
import { Stack, useLocalSearchParams, useRouter } from "expo-router";
import { useDispatch } from "react-redux";
import { Ionicons } from "@expo/vector-icons";
import { LinearGradient } from "expo-linear-gradient";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { AppDispatch,playAll, playWithSimilarSongs } from "@/store";
import { playlistService } from "@/service";
import { Song } from "@/types";
import { PlaylistTrackItem,CanvasVideoPlayer } from "@/components";
import { playlistDetailStyles as styles } from "@/styles";


/** Playlist screen component. */
export default function PlaylistDetailScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const router = useRouter();
  const dispatch = useDispatch<AppDispatch>();
  const insets = useSafeAreaInsets();

  const bottomSpace = insets.bottom + 20;

  // 1. Playlist ki detail lao
  const {
    data: playlist,
    isLoading: isPlaylistLoading,
    refetch: refetchPlaylist,
  } = useQuery({
    queryKey: ["playlist", id],
    queryFn: () => playlistService.getPlaylistById(id!),
    enabled: Boolean(id),
    staleTime: 5 * 60 * 1000,
  });

  // 2. Playlist ke gaane (infinite scroll)
  const {
    data: songsData,
    isLoading: isSongsLoading,
    isFetchingNextPage,
    hasNextPage,
    fetchNextPage,
    refetch: refetchSongs,
    isRefetching,
  } = useInfiniteQuery({
    queryKey: ["playlist-songs", id],
    queryFn: ({ pageParam = 0 }) =>
      playlistService.getPlaylistSongs(id!, pageParam, 20),
    getNextPageParam: (lastPage) => {
      const total =
        lastPage.paginationMetaData?.totalCount ??
        lastPage.paginationMetaData?.activeCount ??
        0;
      const loaded = (lastPage.page + 1) * lastPage.size;
      return loaded < total ? lastPage.page + 1 : undefined;
    },
    initialPageParam: 0,
    enabled: Boolean(id),
    staleTime: 3 * 60 * 1000,
  });

  const songs: Song[] = useMemo(() => {
    if (!songsData?.pages) return [];
    return songsData.pages.flatMap((page) => page.content || []);
  }, [songsData]);

  const totalSongs =
    playlist?.totalSongs ??
    songsData?.pages[0]?.paginationMetaData?.totalCount ??
    songs.length;

  const totalDuration = useMemo(
    () => songs.reduce((acc, song) => acc + (song.duration || 0), 0),
    [songs],
  );

  const totalStreams = useMemo(
    () => songs.reduce((acc, song) => acc + (song.totalStreams || 0), 0),
    [songs],
  );

  /** Kul time "1 hr 20 min" jaisa. */
  const formatPlaylistDuration = (seconds: number) => {
    if (!seconds || seconds <= 0) return "";
    const hours = Math.floor(seconds / 3600);
    const mins = Math.floor((seconds % 3600) / 60);
    if (hours > 0) return `${hours} hr ${mins} min`;
    return `${mins} min`;
  };

  /** Plays chhote roop me. */
  const formatStreamCount = (count: number) => {
    if (count >= 1_000_000) return `${(count / 1_000_000).toFixed(1)}M`;
    if (count >= 1_000) return `${(count / 1_000).toFixed(1)}K`;
    return `${count}`;
  };

  // Video / image key (playlist ki apni na ho to pehle video / image wale gaane ki)
  const heroVideoKey =
    playlist?.videoKey ||
    (songs.length > 0 ? songs.find((s) => Boolean(s.videoKey))?.videoKey : undefined);
  const heroImageKey =
    playlist?.coverImageKey ||
    (songs.length > 0 ? songs[0]?.imageKey : undefined);

  const metaParts = [
    `${totalSongs} ${totalSongs === 1 ? "song" : "songs"}`,
    formatPlaylistDuration(totalDuration),
    totalStreams > 0 ? `${formatStreamCount(totalStreams)} plays` : "",
  ].filter(Boolean);

  // Handlers
  const handleSongPress = (song: Song) => {
    dispatch(playWithSimilarSongs(song, songs));
    router.push({
      pathname: "/(authenticated)/song/[id]",
      params: { id: song.id },
    });
  };

  /** Saare gaane bajao. */
  const handlePlayAll = () => {
    if (songs.length > 0) {
      dispatch(playAll(songs));
      router.push({
        pathname: "/(authenticated)/song/[id]",
        params: { id: songs[0].id },
      });
    }
  };

  /** Playlist share. */
  const handleShare = async () => {
    if (!playlist) return;
    try {
      await Share.share({
        message: `Check out the "${playlist.name}" playlist on Melody!`,
      });
    } catch {
      // Share cancel hua to ignore
    }
  };

  /** Dobara lao. */
  const handleRefresh = () => {
    refetchPlaylist();
    refetchSongs();
  };

  /** List ka header. */
  const renderHeader = () => (
    <View style={styles.hero}>
      {/* Background video (na ho to cover image) */}
      <CanvasVideoPlayer
        videoKey={heroVideoKey}
        fallbackImageKey={heroImageKey}
        style={StyleSheet.absoluteFill}
        isPlaying={true}
        contentFit="cover"
        showLoaderWhenVideoAvailable={true}
      />

      {/* Kaale page background me ghul jaaye */}
      <LinearGradient
        colors={["rgba(0,0,0,0.25)", "rgba(0,0,0,0)", "rgba(0,0,0,0.65)", "#000000"]}
        locations={[0, 0.3, 0.72, 1]}
        style={StyleSheet.absoluteFill}
        pointerEvents="none"
      />

      {/* Title, detail aur play button neeche chipke */}
      <View style={styles.heroContent} pointerEvents="box-none">
        <View style={styles.titleRow}>
          <Text style={styles.title} numberOfLines={2}>
            {playlist?.name || "Playlist"}
          </Text>

          {songs.length > 0 ? (
            <TouchableOpacity
              accessibilityRole="button"
              style={styles.playButton}
              onPress={handlePlayAll}
              activeOpacity={0.85}
              accessibilityLabel="Play all"
            >
              <Ionicons
                name="play"
                size={26}
                color="#000000"
                style={{ marginLeft: 3 }}
              />
            </TouchableOpacity>
          ) : null}
        </View>

        {playlist?.description ? (
          <Text style={styles.description} numberOfLines={2}>
            {playlist.description}
          </Text>
        ) : null}

        <Text style={styles.meta} numberOfLines={1}>
          {metaParts.join("  ·  ")}
        </Text>
      </View>
    </View>
  );

  if (isPlaylistLoading) {
    return (
      <View style={styles.centerContainer}>
        <Stack.Screen options={{ headerShown: false }} />
        <ActivityIndicator size="large" color="#FFFFFF" />
      </View>
    );
  }

  return (
    <View style={styles.container}>
      <Stack.Screen options={{ headerShown: false }} />

      <FlatList
        contentInsetAdjustmentBehavior="never"
        data={songs}
        keyExtractor={(item) => item.id}
        ListHeaderComponent={renderHeader}
        renderItem={({ item }) => (
          <PlaylistTrackItem song={item} onPress={() => handleSongPress(item)} />
        )}
        ListEmptyComponent={
          !isSongsLoading ? (
            <View style={styles.empty}>
              <Ionicons name="musical-notes-outline" size={40} color="#FFFFFF" />
              <Text style={styles.emptyText}>No songs in this playlist yet</Text>
            </View>
          ) : (
            <View style={styles.songsLoading}>
              <ActivityIndicator size="small" color="#FFFFFF" />
            </View>
          )
        }
        onEndReached={() => {
          if (hasNextPage && !isFetchingNextPage) {
            fetchNextPage();
          }
        }}
        onEndReachedThreshold={0.5}
        ListFooterComponent={
          isFetchingNextPage ? (
            <View style={styles.footerLoader}>
              <ActivityIndicator size="small" color="#FFFFFF" />
            </View>
          ) : undefined
        }
        refreshControl={
          <RefreshControl
            refreshing={isRefetching}
            onRefresh={handleRefresh}
            tintColor="#FFFFFF"
            colors={["#FFFFFF"]}
            progressBackgroundColor="#1A1A1A"
          />
        }
        contentContainerStyle={{ paddingBottom: bottomSpace }}
        showsVerticalScrollIndicator={false}
      />

      {/* Back + share video ke upar tairte hain */}
      <View style={[styles.floatingNav, { top: insets.top + 6 }]} pointerEvents="box-none">
        <TouchableOpacity
          accessibilityRole="button"
          style={styles.floatingButton}
          onPress={() => router.back()}
          activeOpacity={0.75}
          accessibilityLabel="Go back"
        >
          <Ionicons name="chevron-back" size={24} color="#FFFFFF" />
        </TouchableOpacity>

        <TouchableOpacity
          accessibilityRole="button"
          style={styles.floatingButton}
          onPress={handleShare}
          activeOpacity={0.75}
          accessibilityLabel="Share playlist"
        >
          <Ionicons name="share-outline" size={21} color="#FFFFFF" />
        </TouchableOpacity>
      </View>
    </View>
  );
}

