/** Shorts ki API (coreEngine /api/shorts): feed, like / unlike, views. Upload sirf mobile app se. */
import { request } from "./client";

/** Short banane wala (listener ya One Melody). */
export interface ShortOwner {
  type: string;
  userId?: string | null;
  userName?: string | null;
}

/** Short se juda gaana. */
export interface ShortSong {
  id: string;
  title: string;
  artistName: string;
  imageKey?: string | null;
  songKey?: string | null;
  duration?: number | null;
}

/** Ek short (ShortDtos.Short jaisa). */
export interface Short {
  id: string;
  caption?: string | null;
  status: string;
  hlsKey: string | null;
  thumbnailKey: string | null;
  durationMs?: number | null;
  width?: number | null;
  height?: number | null;
  likesCount: number;
  viewsCount: number;
  liked: boolean;
  mine: boolean;
  owner?: ShortOwner | null;
  song?: ShortSong | null;
  publishedAt?: string | null;
}

/** Shorts ka ek page; nextCursor null = aur nahi. */
export interface ShortsPage {
  items: Short[];
  nextCursor: string | null;
}

export const shortsApi = {
  /** Feed: sort = "foryou" | "latest" (backend ka default foryou). */
  feed: async (cursor?: string | null, size = 10, sort = "foryou") => {
    const params = new URLSearchParams({ sort, size: String(size) });
    if (cursor) params.set("cursor", cursor);
    return request<ShortsPage>(`/api/shorts/feed?${params.toString()}`);
  },
  getById: async (id: string) =>
    request<Short>(`/api/shorts/${encodeURIComponent(id)}`),
  like: async (id: string) =>
    request<{ shortId: string; liked: boolean; likesCount: number }>(
      `/api/shorts/${encodeURIComponent(id)}/like`,
      { method: "POST" },
    ),
  unlike: async (id: string) =>
    request<{ shortId: string; liked: boolean; likesCount: number }>(
      `/api/shorts/${encodeURIComponent(id)}/like`,
      { method: "DELETE" },
    ),
  /** Kitna dekha (ms) - views ginti ke liye; fail ho to chup. */
  recordViews: async (views: { shortId: string; watchedMs: number }[]) => {
    if (!views.length) return;
    try {
      await request("/api/shorts/views", {
        method: "POST",
        body: JSON.stringify({ views }),
      });
    } catch {
      // views best-effort hain
    }
  },
};

/** Feed ki query - home ki line aur Shorts page dono isi se, taaki cache ek hi rahe. */
export const shortsFeedQuery = {
  queryKey: ["shorts", "feed"],
  queryFn: ({ pageParam }: { pageParam: string | null }) =>
    shortsApi.feed(pageParam, 10),
  initialPageParam: null as string | null,
  getNextPageParam: (last: ShortsPage) => last?.nextCursor ?? undefined,
  staleTime: Infinity,
  gcTime: Infinity,
  refetchOnMount: false,
  refetchOnWindowFocus: false,
  refetchOnReconnect: false,
};
