/** Gaana share karna: web link, deep link aur share sheet. */
import { Share } from "react-native";
import type { Song } from "@/types";

/**
 * Public web player ka address. Song links yahan jaate hain - taaki browser me sabke liye khulein,
 * aur universal / app links set hone par app me.
 */
export const WEB_PLAYER_URL = (
  process.env.EXPO_PUBLIC_WEB_URL || "https://one-melody.one-org.me"
).replace(/\/+$/, "");

const MAX_META_LENGTH = 120;

/** Share ke liye gaane ke zaroori fields. */
type ShareableSong = Pick<Song, "id" | "title" | "artistName" | "imageKey">;

/**
 * https://<web>/song/<id>?t=<title>&a=<artist>&c=<imageKey>
 *
 * Web API ko login chahiye, isliye web page Open Graph preview banate waqt gaana nahi dhoond sakta.
 * Title, artist aur cover key query string me saath jaate hain (preview ke liye);
 * visitor login kare tab page asli gaana laata hai.
 */
export function buildSongShareUrl(song: ShareableSong): string {
  const params: string[] = [];
  /** Value ho to query string me jodo. */
  const add = (key: string, value?: string | null) => {
    const trimmed = value?.trim();
    if (trimmed) params.push(`${key}=${encodeURIComponent(trimmed.slice(0, MAX_META_LENGTH))}`);
  };
  add("t", song.title);
  add("a", song.artistName);
  // Sirf storage key; poora URL allow karte to koi bhi link preview ko kahin bhi le ja sakta.
  if (song.imageKey && !/^https?:/i.test(song.imageKey)) add("c", song.imageKey);

  const query = params.length ? `?${params.join("&")}` : "";
  return `${WEB_PLAYER_URL}/song/${encodeURIComponent(song.id)}${query}`;
}

/** App ke andar ka deep link, jaise audioapp://song/<id>. */
export function buildSongDeepLink(songId: string): string {
  return `audioapp://song/${encodeURIComponent(songId)}`;
}

/**
 * Gaane ke liye phone ka share sheet kholo. User ne share kiya to true.
 * Share ki telemetry bhi (fail ho to koi baat nahi).
 */
export async function shareSong(song: ShareableSong | null | undefined): Promise<boolean> {
  if (!song?.id) return false;
  const url = buildSongShareUrl(song);
  const byline = song.artistName ? ` by ${song.artistName}` : "";

  try {
    const result = await Share.share(
      {
        title: song.title,
        // Android `url` ignore karta hai; isliye link message me bhi rakho.
        message: `Listen to "${song.title}"${byline} on One Melody: ${url}`,
        url,
      },
      { dialogTitle: "Share song", subject: song.title },
    );

    if (result.action === Share.sharedAction) {
      import("@/service/interactionService")
        .then(({ interactionService }) => interactionService.recordShare(song.id))
        .catch(() => {});
      return true;
    }
  } catch (e) {
    console.warn("[shareSong] Share failed:", e);
  }
  return false;
}
