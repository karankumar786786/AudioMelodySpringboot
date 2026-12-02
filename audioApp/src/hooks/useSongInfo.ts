/** Gaane / artist ki Wikipedia info ka hook (24 ghante cache). */
import { useQuery } from "@tanstack/react-query";
import { getSongInfo, SongInfoResult } from "@/service/songInfoService";

/** Title / artist saaf karke getSongInfo chalao. */
export function useSongInfo(title?: string | null, artistName?: string | null) {
  const cleanTitle = title?.trim() || "";
  const cleanArtist = artistName?.trim() || "";

  return useQuery<SongInfoResult>({
    queryKey: ["song-description", cleanTitle, cleanArtist],
    queryFn: () => getSongInfo(cleanTitle, cleanArtist),
    enabled: Boolean(cleanTitle || cleanArtist),
    staleTime: 1000 * 60 * 60 * 24, // 24 ghante
    gcTime: 1000 * 60 * 60 * 48,
  });
}
