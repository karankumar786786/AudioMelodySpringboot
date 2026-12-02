/** User playlist ka thumbnail (cover / 2x2 / ek image / icon). */
import React from "react";
import { View, StyleSheet, StyleProp, ViewStyle } from "react-native";
import { Image } from "expo-image";
import { useQuery } from "@tanstack/react-query";
import { Ionicons } from "@expo/vector-icons";
import { playlistService } from "@/service";
import { Song } from "@/types";
import { getImageUrl } from "@/utils/imageUtils";

/** Props. */
export interface UserPlaylistThumbnailProps {
  playlist: {
    id: string;
    coverImageKey?: string;
    name?: string;
    totalSongs?: number;
  };
  /** Gaane pehle se hon to yahan do (jaise playlist detail page se) */
  songs?: Song[];
  size?: number;
  borderRadius?: number;
  style?: StyleProp<ViewStyle>;
}

/**
 * User playlist ka chaukor thumbnail:
 *   1. Apna cover (coverImageKey)          -> poori cover image
 *   2. 4 ya zyada gaane, cover nahi        -> pehle 4 gaano ki images ka 2x2 jod
 *   3. 1-3 gaane, cover nahi               -> pehle gaane ki image
 *   4. Khaali playlist, cover nahi         -> music note wala icon
 */
export function UserPlaylistThumbnail({
  playlist,
  songs: initialSongs,
  size = 50,
  borderRadius = 8,
  style,
}: UserPlaylistThumbnailProps) {
  const totalSongsCount = (playlist as any)?.totalSongs;
  const isKnownEmpty = totalSongsCount === 0;

  // Gaane tabhi lao jab cover na ho, gaane diye na hon, aur playlist pakka khaali na ho
  const needsSongs =
    !playlist.coverImageKey &&
    (!initialSongs || initialSongs.length === 0) &&
    !isKnownEmpty;

  const { data: songsResponse } = useQuery({
    queryKey: ["user-playlist-songs-thumb", playlist.id, totalSongsCount],
    queryFn: () => playlistService.getUserPlaylistSongs(playlist.id, 0, 4),
    enabled: needsSongs,
    staleTime: 15 * 1000,
  });

  const songs: Song[] =
    initialSongs && initialSongs.length > 0
      ? initialSongs
      : songsResponse?.content ||
        (Array.isArray(songsResponse) ? songsResponse : (songsResponse as any)?.data || []);

  const targetDimension = Math.max(Math.round(size * 2), 120);
  const mosaicDimension = Math.max(Math.round(size), 80);

  /** Gaane ki image ka URL (diye size me). */
  const getSongArt = (song?: Song | any, dimension = 120): string | undefined => {
    if (!song) return undefined;
    const raw = song.imageKey || song.coverImageKey || song.posterUrl || song.coverUrl;
    if (!raw) return undefined;
    if (
      typeof raw === "string" &&
      (raw.startsWith("http://") || raw.startsWith("https://")) &&
      !raw.includes("ik.imagekit.io")
    ) {
      return raw;
    }
    return getImageUrl(raw, {
      width: dimension,
      height: dimension,
      quality: 90,
      aspectRatio: "1-1",
    });
  };

  const coverUrl = getImageUrl(playlist.coverImageKey, {
    width: targetDimension,
    height: targetDimension,
    quality: 90,
    aspectRatio: "1-1",
  });

  const mosaicImages = songs.slice(0, 4).map((s) => getSongArt(s, mosaicDimension));

  const showMosaic = !coverUrl && songs.length >= 4;
  const showSingle = !coverUrl && songs.length > 0 && songs.length < 4;
  const singleImg = showSingle && songs[0] ? getSongArt(songs[0], targetDimension) : null;

  const containerStyle = [
    styles.container,
    {
      width: size,
      height: size,
      borderRadius,
    },
    style,
  ];

  // 1. Apna cover
  if (coverUrl) {
    return (
      <View style={containerStyle}>
        <Image
          source={{ uri: coverUrl }}
          style={styles.imageFull}
          contentFit="cover"
          cachePolicy="memory-disk"
        />
      </View>
    );
  }

  // 2. 2x2 jod (4 ya zyada gaane)
  if (showMosaic) {
    /** 2x2 grid ka ek khana. */
    const renderCell = (imgUrl: string | undefined, idx: number) => (
      <View key={idx} style={styles.mosaicCell}>
        {imgUrl ? (
          <Image
            source={{ uri: imgUrl }}
            style={styles.imageFull}
            contentFit="cover"
            cachePolicy="memory-disk"
          />
        ) : (
          <View style={styles.mosaicCellFallback}>
            <Ionicons
              name="musical-notes"
              size={Math.max(size * 0.16, 10)}
              color="#5A5A5A"
            />
          </View>
        )}
      </View>
    );

    return (
      <View style={containerStyle}>
        <View style={styles.mosaicGrid}>
          <View style={styles.mosaicRow}>
            {renderCell(mosaicImages[0], 0)}
            {renderCell(mosaicImages[1], 1)}
          </View>
          <View style={styles.mosaicRow}>
            {renderCell(mosaicImages[2], 2)}
            {renderCell(mosaicImages[3], 3)}
          </View>
        </View>
      </View>
    );
  }

  // 3. Ek gaane ki image (1-3 gaane)
  if (showSingle && singleImg) {
    return (
      <View style={containerStyle}>
        <Image
          source={{ uri: singleImg }}
          style={styles.imageFull}
          contentFit="cover"
          cachePolicy="memory-disk"
        />
      </View>
    );
  }

  // 4. Fallback icon
  return (
    <View style={[containerStyle, styles.emptyFallback]}>
      <Ionicons
        name="musical-notes"
        size={Math.max(size * 0.38, 16)}
        color="#5A5A5A"
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    overflow: "hidden",
    backgroundColor: "#1A1A1A",
  },
  imageFull: {
    width: "100%",
    height: "100%",
  },
  mosaicGrid: {
    width: "100%",
    height: "100%",
    flexDirection: "column",
  },
  mosaicRow: {
    flex: 1,
    flexDirection: "row",
    width: "100%",
  },
  mosaicCell: {
    flex: 1,
    height: "100%",
    overflow: "hidden",
    backgroundColor: "#141414",
  },
  mosaicCellFallback: {
    flex: 1,
    justifyContent: "center",
    alignItems: "center",
    backgroundColor: "#1A1A1A",
  },
  emptyFallback: {
    justifyContent: "center",
    alignItems: "center",
    backgroundColor: "#1A1A1A",
  },
});