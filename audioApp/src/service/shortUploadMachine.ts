/**
 * User ka short upload karna, ek chhoti "state machine" ki tarah (har waqt upload kis haalat me hai).
 * React aur native modules se alag rakha hai taaki unit test ho sake:
 *   idle → checking → uploading(progress) → finalizing → done
 *                 ↘ error (kisi bhi step pe), idle se dobara try
 */

/** Upload ki har possible haalat. */
export type UploadState =
  | { step: "idle" }
  | { step: "checking" }
  | { step: "uploading"; progress: number }
  | { step: "finalizing" }
  | { step: "done"; shortId: string }
  | { step: "error"; message: string };

/** Gallery se chuna video (Expo image picker ka data). */
export interface PickedVideo {
  uri: string;
  mimeType?: string | null;
  fileSize?: number | null;
  durationMs?: number | null;
  width?: number;
  height?: number;
  fileName?: string | null;
}

export const MAX_SHORT_MS = 60_000;
export const MAX_SHORT_BYTES = 100 * 1024 * 1024;

/** Chuna hua video post kyun nahi ho sakta (wajah), ya theek ho to null. Server aur pipeline jaise hi checks. */
export function validatePick(v: PickedVideo): string | null {
  const type = normalizeType(v);
  if (type !== "video/mp4" && type !== "video/quicktime") return "Choose an MP4 or MOV video";
  if (v.fileSize != null && v.fileSize > MAX_SHORT_BYTES) return "Videos can be at most 100 MB";
  if (v.durationMs != null && v.durationMs > MAX_SHORT_MS + 500) return "Shorts can be at most 60 seconds";
  return null;
}

/** Video ka MIME type: picker ne diya ho to wahi, warna file extension se andaza (mp4 / mov). */
export function normalizeType(v: PickedVideo): string {
  const t = (v.mimeType || "").toLowerCase();
  if (t === "video/mp4" || t === "video/quicktime") return t;
  const name = (v.fileName || v.uri).toLowerCase();
  if (name.endsWith(".mov")) return "video/quicktime";
  if (name.endsWith(".mp4") || name.endsWith(".m4v")) return "video/mp4";
  return t || "video/mp4";
}

/** Upload ke bahar wale kaam (API calls, file PUT) - test me nakli de sakte hain. */
export interface UploadDeps {
  startUpload: (body: { contentType: string; sizeBytes: number; caption?: string; songId?: string | null }) => Promise<{ shortId: string; uploadUrl: string }>;
  putFile: (url: string, file: { uri: string; type: string; name: string }, onProgress: (f: number) => void) => Promise<void>;
  completeUpload: (shortId: string) => Promise<unknown>;
}

/** Ek upload chalao, har nayi state `onState` ko batao. Aakhri state (done ya error) lautata hai - error phenkta nahi. */
export async function runUpload(
  video: PickedVideo,
  input: { caption?: string; songId?: string | null },
  deps: UploadDeps,
  onState: (s: UploadState) => void,
): Promise<UploadState> {
  const set = (s: UploadState) => {
    onState(s);
    return s;
  };
  set({ step: "checking" });
  const problem = validatePick(video);
  if (problem) return set({ step: "error", message: problem });
  const type = normalizeType(video);
  try {
    const ticket = await deps.startUpload({
      contentType: type,
      sizeBytes: video.fileSize ?? 1,
      caption: input.caption?.trim() || undefined,
      songId: input.songId ?? null,
    });
    set({ step: "uploading", progress: 0 });
    await deps.putFile(
      ticket.uploadUrl,
      { uri: video.uri, type, name: video.fileName || `short.${type === "video/quicktime" ? "mov" : "mp4"}` },
      (f) => set({ step: "uploading", progress: Math.max(0, Math.min(1, f)) }),
    );
    set({ step: "finalizing" });
    await deps.completeUpload(ticket.shortId);
    return set({ step: "done", shortId: ticket.shortId });
  } catch (e) {
    return set({ step: "error", message: errorMessage(e) });
  }
}

/** Error se user ke liye message: server ka message ho to wahi, warna status / network ke hisaab se. */
function errorMessage(e: unknown): string {
  const status = (e as { response?: { status?: number; data?: { message?: string } } })?.response;
  if (status?.data?.message) return status.data.message;
  if (status?.status === 429) return "You've posted the maximum shorts for today. Try again tomorrow.";
  if (status?.status === 403) return "You can't post shorts right now.";
  return e instanceof Error ? e.message : "Upload failed";
}
