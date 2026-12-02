/** Shorts ki API + upload (XHR) + view tracking. */
import { api } from "./baseApi";
import { S3_BASE_URL } from "@/utils/playerUtils";

/**
 * Shorts: khade (vertical) chhote videos, apne audio ke saath - One Melody ya users post karte hain,
 * chahe to kisi catalog song se jude. Core API ke /api/shorts pe chalte hain.
 */

/** Short ki haalat, feed ki sort, aur report ki wajah. */
export type ShortStatus = "UPLOADING" | "PROCESSING" | "READY" | "FAILED" | "HIDDEN" | "DELETED";
export type ShortSort = "foryou" | "latest" | "popular";
export type ReportReason = "SPAM" | "NUDITY" | "VIOLENCE" | "HATE" | "COPYRIGHT" | "OTHER";

/** Short kisne post kiya. */
export interface ShortOwner {
  type: "ADMIN" | "LISTENER";
  userId: string | null;
  userName: string | null;
}

/** Short se juda song (ho to). */
export interface ShortSong {
  id: string;
  title: string;
  artistName: string;
  imageKey: string | null;
  songKey: string | null;
  duration: number | null;
}

/** Ek short (video keys, caption, likes, views, status...). */
export interface Short {
  id: string;
  caption: string | null;
  status: ShortStatus;
  hlsKey: string | null;
  thumbnailKey: string | null;
  durationMs: number | null;
  width: number | null;
  height: number | null;
  likesCount: number;
  viewsCount: number;
  liked: boolean;
  mine: boolean;
  owner: ShortOwner;
  song: ShortSong | null;
  failureReason: string | null;
  publishedAt: string | null;
  createdAt: string | null;
}

/** Feed ka ek page + agla cursor. */
export interface ShortsPage {
  items: Short[];
  nextCursor: string | null;
}

/** Upload shuru karne pe mila: shortId aur upload URL. */
export interface UploadTicket {
  shortId: string;
  uploadUrl: string;
  method: "PUT";
  contentType: string;
  expiresInSeconds: number;
}

/** Shorts production bucket se aate hain (songs jaise). Key khaali = "". */
export function shortMediaUrl(key: string | null | undefined): string {
  if (!key) return "";
  if (/^https?:\/\//.test(key)) return key;
  return `${S3_BASE_URL}/${key.replace(/^\/+/, "")}`;
}

export const shortsService = {
  /** Feed (foryou / latest / popular), cursor se agla page. */
  async feed(params: { sort?: ShortSort; cursor?: string | null; size?: number } = {}): Promise<ShortsPage> {
    const { data } = await api.get<ShortsPage>("/shorts/feed", {
      params: { sort: params.sort ?? "foryou", cursor: params.cursor || undefined, size: params.size ?? 8 },
    });
    return data;
  },

  /** Ek song ke shorts. */
  async bySong(songId: string, cursor?: string | null): Promise<ShortsPage> {
    const { data } = await api.get<ShortsPage>(`/shorts/song/${encodeURIComponent(songId)}`, {
      params: { cursor: cursor || undefined, size: 12 },
    });
    return data;
  },

  /** Mere post kiye shorts. */
  async mine(cursor?: string | null): Promise<ShortsPage> {
    const { data } = await api.get<ShortsPage>("/shorts/mine", { params: { cursor: cursor || undefined, size: 24 } });
    return data;
  },

  /** Mere like kiye shorts. */
  async liked(cursor?: string | null): Promise<ShortsPage> {
    const { data } = await api.get<ShortsPage>("/shorts/liked", { params: { cursor: cursor || undefined, size: 24 } });
    return data;
  },

  /** Ek short. */
  async get(id: string): Promise<Short> {
    const { data } = await api.get<Short>(`/shorts/${encodeURIComponent(id)}`);
    return data;
  },

  /** Short like karo; nayi like haalat + ginti. */
  async like(id: string): Promise<{ liked: boolean; likesCount: number }> {
    const { data } = await api.post(`/shorts/${encodeURIComponent(id)}/like`);
    return data;
  },

  /** Like hatao; nayi haalat + ginti. */
  async unlike(id: string): Promise<{ liked: boolean; likesCount: number }> {
    const { data } = await api.delete(`/shorts/${encodeURIComponent(id)}/like`);
    return data;
  },

  /** Short report karo (wajah + note). */
  async report(id: string, reason: ReportReason, note?: string): Promise<void> {
    await api.post(`/shorts/${encodeURIComponent(id)}/report`, { reason, note });
  },

  /** Apna short delete karo. */
  async remove(id: string): Promise<void> {
    await api.delete(`/shorts/${encodeURIComponent(id)}`);
  },

  /** Upload shuru: server shortId + presigned URL deta hai. */
  async startUpload(body: { contentType: string; sizeBytes: number; caption?: string; songId?: string | null }): Promise<UploadTicket> {
    const { data } = await api.post<UploadTicket>("/shorts/uploads", body);
    return data;
  },

  /** File upload ho gayi - server processing shuru karta hai. */
  async completeUpload(id: string): Promise<Short> {
    const { data } = await api.post<Short>(`/shorts/${encodeURIComponent(id)}/complete`);
    return data;
  },

  /** Views ka batch bhejo. */
  async recordViews(views: { shortId: string; watchedMs: number }[]): Promise<void> {
    if (views.length === 0) return;
    await api.post("/shorts/views", { views });
  },
};

/**
 * Local file ko presigned URL pe PUT karo. XMLHttpRequest isliye kyunki wo upload progress batata hai
 * (fetch nahi batata), aur React Native ka XHR local file URI seedha bhej sakta hai.
 */
export function putFile(
  url: string,
  file: { uri: string; type: string; name: string },
  onProgress?: (fraction: number) => void,
  xhrFactory: () => XMLHttpRequest = () => new XMLHttpRequest(),
): { promise: Promise<void>; cancel: () => void } {
  const xhr = xhrFactory();
  const promise = new Promise<void>((resolve, reject) => {
    xhr.open("PUT", url);
    xhr.setRequestHeader("Content-Type", file.type);
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && e.total > 0) onProgress?.(e.loaded / e.total);
    };
    xhr.onload = () => (xhr.status >= 200 && xhr.status < 300 ? resolve() : reject(new Error(`Upload failed (${xhr.status})`)));
    xhr.onerror = () => reject(new Error("Upload failed: check your connection"));
    xhr.onabort = () => reject(new Error("Upload cancelled"));
    // React Native local file ke liye XHR body me { uri, type, name } le leta hai.
    xhr.send(file as unknown as Blob);
  });
  return { promise, cancel: () => xhr.abort() };
}

/** Views jama karke batch me bhejo - feed scroll karte waqt har short pe ek request na jaaye. */
export function createViewTracker(
  send: (views: { shortId: string; watchedMs: number }[]) => Promise<void> = shortsService.recordViews,
  maxBatch = 50,
) {
  let pending: { shortId: string; watchedMs: number }[] = [];
  return {
    /** Jab short samne se hate tab call karo. 1 second se kam dekha ho to nahi bhejte. */
    record(shortId: string, watchedMs: number) {
      if (watchedMs < 1000) return;
      pending.push({ shortId, watchedMs: Math.min(Math.round(watchedMs), 600_000) });
      if (pending.length >= maxBatch) void this.flush();
    },
    /** Jama views bhejo; fail ho to phenk do. */
    async flush() {
      if (pending.length === 0) return;
      const batch = pending.slice(0, maxBatch);
      pending = pending.slice(batch.length);
      try {
        await send(batch);
      } catch {
        // Views 'best effort' hain; hamesha retry karne ke bajaye batch phenk do.
      }
    },
    size: () => pending.length,
  };
}
