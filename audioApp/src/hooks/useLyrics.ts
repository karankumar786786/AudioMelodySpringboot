/** Lyrics laana (backend -> LRCLIB -> search) aur abhi kaunsi line chal rahi hai wo batana. */
import { useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { lyricsService } from "@/service/lyricsService";

/** Ek line: kab shuru, kya text. */
export interface LyricEntry {
  text: string;
  start_time_seconds: number;
  end_time_seconds: number;
}

/** LRC text ([mm:ss.xx] line) ko time ke saath lines me todo, time ke order me. */
export function parseLrcToEntries(lrcText: string): LyricEntry[] {
  if (!lrcText) return [];
  const lines = lrcText.split("\n");
  const parsedLines: { time: number; text: string }[] = [];

  for (const line of lines) {
    const match = line.match(/\[(\d+):(\d+(?:\.\d+)?)\](.*)/);
    if (match) {
      const minutes = parseFloat(match[1]);
      const seconds = parseFloat(match[2]);
      const text = match[3].trim();
      const time = minutes * 60 + seconds;
      if (text) parsedLines.push({ time, text });
    }
  }

  parsedLines.sort((a, b) => a.time - b.time);

  return parsedLines.map((item, idx) => {
    const nextTime = idx < parsedLines.length - 1 ? parsedLines[idx + 1].time : item.time + 5;
    return {
      text: item.text,
      start_time_seconds: item.time,
      end_time_seconds: nextTime,
    };
  });
}

const LRCLIB_USER_AGENT = "OneMelody/1.0.0 (https://onemelody.com; support@onemelody.com)";

/** Lyrics lao: backend, phir caption URL / LRCLIB id, phir title + artist search. Kuch na mile = khaali (error nahi). */
async function fetchLyrics(
  input: string | number | undefined | null,
  trackTitle?: string,
  artistName?: string,
  duration?: number,
  songId?: string
): Promise<{ transcriptions: LyricEntry[]; plainLyrics: string | null }> {
  // 1. Pehle: apna backend /api/lyrics/{songId} (Redis cache, bahut tez)
  if (songId) {
    try {
      const backendLyrics = await lyricsService.getLyrics(songId);
      if (backendLyrics) {
        if (backendLyrics.syncedLyrics && typeof backendLyrics.syncedLyrics === "string") {
          return { transcriptions: parseLrcToEntries(backendLyrics.syncedLyrics), plainLyrics: null };
        }
        if (backendLyrics.plainLyrics && typeof backendLyrics.plainLyrics === "string") {
          return { transcriptions: [], plainLyrics: backendLyrics.plainLyrics };
        }
      }
    } catch {
      // Fail ho to chupchap seedha LRCLIB
    }
  }

  const query = input ? String(input).trim() : "";
  const isValidId = query !== "" && query !== "0" && query !== "null" && query !== "undefined";

  // Input agar seedha caption file ka URL ho (S3 ki WEBVTT ya LRC)
  if (query.startsWith("http://") || query.startsWith("https://")) {
    try {
      const res = await fetch(query, {
        headers: { "User-Agent": LRCLIB_USER_AGENT },
      });
      if (!res.ok) return { transcriptions: [], plainLyrics: null };
      const text = await res.text();
      return { transcriptions: parseLrcToEntries(text), plainLyrics: null };
    } catch {
      return { transcriptions: [], plainLyrics: null };
    }
  }

  const headers = {
    "User-Agent": LRCLIB_USER_AGENT,
    Accept: "application/json",
  };

  // 2. LRCLIB API se id se lao
  if (isValidId) {
    const url = `https://lrclib.net/api/get/${encodeURIComponent(query)}`;
    try {
      let res = await fetch(url, { headers });

      // Thodi der ka 503 (server busy) ho to ek baar ruk ke dobara
      if (res.status === 503) {
        await new Promise((resolve) => setTimeout(resolve, 1000));
        res = await fetch(url, { headers });
      }

      if (res.ok) {
        const data = await res.json();
        if (data.syncedLyrics && typeof data.syncedLyrics === "string") {
          return { transcriptions: parseLrcToEntries(data.syncedLyrics), plainLyrics: null };
        }
        if (data.plainLyrics && typeof data.plainLyrics === "string") {
          return { transcriptions: [], plainLyrics: data.plainLyrics };
        }
      }
    } catch {
      // Chupchap title / artist wale fallback pe chalo
    }
  }

  // 3. Fallback: title aur artist naam se search
  if (trackTitle && artistName) {
    try {
      const cleanTitle = trackTitle.trim();
      const cleanArtist = artistName.split(",")[0].trim();
      let searchUrl = `https://lrclib.net/api/get?track_name=${encodeURIComponent(cleanTitle)}&artist_name=${encodeURIComponent(cleanArtist)}`;
      if (duration && duration > 0) {
        searchUrl += `&duration=${Math.round(duration)}`;
      }

      let res = await fetch(searchUrl, { headers });
      if (res.status === 503) {
        await new Promise((resolve) => setTimeout(resolve, 1000));
        res = await fetch(searchUrl, { headers });
      }

      if (res.ok) {
        const data = await res.json();
        if (data.syncedLyrics && typeof data.syncedLyrics === "string") {
          return { transcriptions: parseLrcToEntries(data.syncedLyrics), plainLyrics: null };
        }
        if (data.plainLyrics && typeof data.plainLyrics === "string") {
          return { transcriptions: [], plainLyrics: data.plainLyrics };
        }
      }
    } catch {
      // Network / service fail ho to chupchap (lyrics nahi dikhenge)
    }
  }

  return { transcriptions: [], plainLyrics: null };
}

/** Lyrics ka React Query hook + currentTime ke hisaab se activeIndex (abhi wali line). */
export function useLyrics(
  lrclibId: string | number | undefined | null,
  currentTime: number,
  trackTitle?: string,
  artistName?: string,
  duration?: number,
  songId?: string
) {
  const idStr = lrclibId ? String(lrclibId).trim() : "";
  const isValidId = idStr !== "" && idStr !== "0" && idStr !== "null" && idStr !== "undefined";
  const hasFallback = Boolean(trackTitle && artistName) || Boolean(songId);
  const cacheKey = songId ? `song-${songId}` : isValidId ? idStr : `${trackTitle || ""}-${artistName || ""}`;

  const { data, isLoading } = useQuery({
    queryKey: ["lyrics", cacheKey],
    queryFn: () => fetchLyrics(isValidId ? idStr : undefined, trackTitle, artistName, duration, songId),
    enabled: Boolean(isValidId || hasFallback || songId),
    staleTime: 1000 * 60 * 60 * 24, // 24 ghante
    gcTime: 1000 * 60 * 60 * 48,
    retry: 1,
  });

  const transcriptions = data?.transcriptions || [];
  const plainLyrics = data?.plainLyrics || null;
  const hasLyrics = transcriptions.length > 0 || Boolean(plainLyrics);

  const activeIndex = useMemo(() => {
    if (!transcriptions.length) return -1;
    for (let i = transcriptions.length - 1; i >= 0; i--) {
      if (currentTime >= transcriptions[i].start_time_seconds) {
        return i;
      }
    }
    return -1;
  }, [transcriptions, currentTime]);

  const currentLine = activeIndex >= 0 ? transcriptions[activeIndex] : null;
  const nextLine =
    activeIndex >= 0 && activeIndex < transcriptions.length - 1
      ? transcriptions[activeIndex + 1]
      : transcriptions[0] || null;

  return {
    transcriptions,
    plainLyrics,
    hasLyrics,
    activeIndex,
    currentLine,
    nextLine,
    isLoading,
  };
}
