/** Recommendations aur telemetry (play, skip, search...) ki API. */
import type { ListenDetail } from "@/lib/listenTracker";
import { request } from "./client";
import type { Song } from "./types";

export const interactionsApi = {
  getTrending: async (limit = 10, window = "7d", genre?: string) => {
    let url = `/api/songs/trending?limit=${limit}&window=${window}`;
    if (genre) url += `&genre=${encodeURIComponent(genre)}`;
    const res = await request<Song[]>(url);
    const list = Array.isArray(res) ? res : [];
    return { data: { data: list } };
  },
  getRecommendations: async (count = 10) => {
    // 1. Backend /api/recommendations/user se personal recommendations (Recombee + DB fallback)
    try {
      const res = await request<Song[]>(
        `/api/recommendations/user?count=${count}`,
      );
      const list = Array.isArray(res) ? res : [];
      if (list.length > 0) {
        return { data: { data: list } };
      }
    } catch (err) {
      console.warn("[InteractionsApi] /api/recommendations/user failed:", err);
    }

    // 2. Fallback: trending gaane
    try {
      const res = await request<Song[]>(`/api/songs/trending?limit=${count}`);
      const list = Array.isArray(res) ? res : [];
      if (list.length > 0) {
        return { data: { data: list } };
      }
    } catch {}

    // 3. Fallback: songs list
    try {
      const res = await request(`/api/songs?page=0&size=${count}`);
      const list = res.content || (Array.isArray(res) ? res : []);
      return { data: { data: list as Song[] } };
    } catch {
      return { data: { data: [] } };
    }
  },
  getSimilarSongs: async (songId: string, count = 10, excludeIds: string[] = []) => {
    // 1. Seedha core API ka similar songs endpoint (queue ke gaane excludeIds se skip)
    try {
      const excludeParam =
        excludeIds.length > 0
          ? `&excludeIds=${encodeURIComponent(excludeIds.join(","))}`
          : "";
      const res = await request<Song[]>(
        `/api/recommendations/similar/${songId}?count=${count}${excludeParam}`,
      );
      const list = Array.isArray(res) ? res : [];
      if (list.length > 0) {
        return { data: { data: list } };
      }
    } catch (err) {
      console.warn(`[InteractionsApi] Backend /api/recommendations/similar/${songId} failed:`, err);
    }

    return { data: { data: [] } };
  },
  getRadioSongs: async (
    seedSongId: string,
    excludeIds: string[] = [],
    count = 10,
  ) => {
    // 1. Seedha core API ka radio endpoint (exclusions ke saath)
    try {
      const excludeParam =
        excludeIds.length > 0
          ? `&excludeIds=${encodeURIComponent(excludeIds.join(","))}`
          : "";
      const res = await request<Song[]>(
        `/api/recommendations/radio?seedSongId=${encodeURIComponent(seedSongId)}&count=${count}${excludeParam}`,
      );
      const list = Array.isArray(res) ? res : [];
      if (list.length > 0) {
        return { data: { data: list } };
      }
    } catch (err) {
      console.warn(`[InteractionsApi] Backend /api/recommendations/radio failed for ${seedSongId}:`, err);
    }

    // 2. Fallback: backend similar songs
    return interactionsApi.getSimilarSongs(seedSongId, count);
  },
  recordListen: async (songId: string, percentage = 0.05, detail?: ListenDetail | null, durationSec?: number) => {
    if (!songId) return;

    try {
      const { playerStore } = await import("@/store/player.store");
      const userId = playerStore.state.systemUser?.id;
      if (!userId) return;

      // Recombee ko play event Kafka -> streams (sync profile) pahunchata hai,
      // sahi % wale rating ke saath - frontend se dobara bhejne ki zaroorat nahi.

      const safePercentage = Math.min(
        1.0,
        Math.max(0.0, isNaN(percentage) ? 0.05 : percentage),
      );
      await request("/api/interaction/play", {
        method: "POST",
        body: JSON.stringify({
          songId,
          percentage: safePercentage,
          durationMs: durationSec && durationSec > 0 ? Math.round(durationSec * 1000) : undefined,
          ...(detail ?? {}),
        }),
        keepalive: true,
      });
    } catch {
      // Background telemetry fail ho to chupchap chhod do
    }
  },
  recordSkip: async (songId: string, positionSec?: number) => {
    try {
      const { playerStore } = await import("@/store/player.store");
      const userId = playerStore.state.systemUser?.id;
      if (!userId) return;

      // Recombee skip telemetry server pe InteractionApiService.trackSkip sambhalta hai

      await request("/api/interaction/skip", {
        method: "POST",
        body: JSON.stringify({
          songId,
          positionMs:
            positionSec !== undefined && Number.isFinite(positionSec) && positionSec >= 0
              ? Math.round(positionSec * 1000)
              : undefined,
        }),
        keepalive: true,
      });
    } catch {
      // Background telemetry fail ho to chupchap chhod do
    }
  },
  recordSearchPlay: async (songId: string, query?: string) => {
    try {
      const { playerStore } = await import("@/store/player.store");
      if (!playerStore.state.systemUser?.id) return;

      await request("/api/interaction/search-play", {
        method: "POST",
        body: JSON.stringify({ songId, query: query || undefined }),
        keepalive: true,
      });
    } catch {
      // Background telemetry fail ho to chupchap chhod do
    }
  },
  recordSearchClick: async (
    type: "SONG" | "ARTIST" | "PLAYLIST",
    id: string,
    query?: string,
  ) => {
    try {
      const { playerStore } = await import("@/store/player.store");
      if (!playerStore.state.systemUser?.id) return;

      await request("/api/interaction/search-click", {
        method: "POST",
        body: JSON.stringify({ type, id, query: query || undefined }),
        keepalive: true,
      });
    } catch {
      // Background telemetry fail ho to chupchap chhod do
    }
  },
  recordQueueAdd: async (songId: string) => {
    try {
      const { playerStore } = await import("@/store/player.store");
      if (!playerStore.state.systemUser?.id) return;

      await request("/api/interaction/queue-add", {
        method: "POST",
        body: JSON.stringify({ songId }),
        keepalive: true,
      });
    } catch {
      // Background telemetry fail ho to chupchap chhod do
    }
  },
  recordQueueRemove: async (songId: string) => {
    try {
      const { playerStore } = await import("@/store/player.store");
      if (!playerStore.state.systemUser?.id) return;

      await request("/api/interaction/queue-remove", {
        method: "POST",
        body: JSON.stringify({ songId }),
        keepalive: true,
      });
    } catch {
      // Background telemetry fail ho to chupchap chhod do
    }
  },
  recordDislike: async (songId: string) => {
    try {
      const { playerStore } = await import("@/store/player.store");
      if (!playerStore.state.systemUser?.id) return;

      await request("/api/interaction/dislike", {
        method: "POST",
        body: JSON.stringify({ songId }),
        keepalive: true,
      });
    } catch {
      // Background telemetry fail ho to chupchap chhod do
    }
  },
  recordShare: async (songId: string) => {
    try {
      const { playerStore } = await import("@/store/player.store");
      if (!playerStore.state.systemUser?.id) return;

      await request("/api/interaction/share", {
        method: "POST",
        body: JSON.stringify({ songId }),
        keepalive: true,
      });
    } catch {
      // Background telemetry fail ho to chupchap chhod do
    }
  },
};
