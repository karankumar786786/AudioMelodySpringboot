/**
 * Haal me sune gaane - sirf is browser me (localStorage), Spotify jaisa. Server pe listening history ki
 * API nahi hai: plays Kafka -> lake bucket jaate hain, aur recommendations server ke user_taste se.
 *
 * Gaana shuru hote hi playback.actions isme jodta hai; home, queue panel aur /history page yahin se padhte hain.
 * Logout pe session.actions key hata deta hai.
 */
import type { Song } from "@/lib/api";

export const RECENTLY_PLAYED_KEY = "recently_played_songs";
export const RECENTLY_PLAYED_EVENT = "audiomelody:recently_played_updated";
export const RECENTLY_PLAYED_MAX = 50;

/** Song + kab suna (ISO). Purani entries me listenedAt nahi hota. */
export type RecentSong = Song & { listenedAt?: string };

/** Saved list, newest first. Server render / kharab JSON pe khaali. */
export function readRecentlyPlayed(): RecentSong[] {
  if (typeof window === "undefined") return [];
  try {
    const parsed = JSON.parse(localStorage.getItem(RECENTLY_PLAYED_KEY) || "[]");
    return Array.isArray(parsed) ? parsed.filter((s) => s?.id) : [];
  } catch {
    return [];
  }
}

/** Gaana sabse upar (pehle wali entry hata ke), 50 tak, aur sunne walon ko event. */
export function addRecentlyPlayed(song: Song): RecentSong[] {
  if (typeof window === "undefined" || !song?.id) return [];
  const updated: RecentSong[] = [
    { ...song, listenedAt: new Date().toISOString() },
    ...readRecentlyPlayed().filter((s) => s.id !== song.id),
  ].slice(0, RECENTLY_PLAYED_MAX);
  try {
    localStorage.setItem(RECENTLY_PLAYED_KEY, JSON.stringify(updated));
  } catch {
    // Storage bhar gaya - list memory me phir bhi sahi
  }
  window.dispatchEvent(new CustomEvent(RECENTLY_PLAYED_EVENT, { detail: updated }));
  return updated;
}

/** Ek gaana list se hatao (queue panel ka "dismiss"). */
export function removeRecentlyPlayed(songId: string): RecentSong[] {
  if (typeof window === "undefined") return [];
  const updated = readRecentlyPlayed().filter((s) => String(s.id) !== String(songId));
  try {
    localStorage.setItem(RECENTLY_PLAYED_KEY, JSON.stringify(updated));
  } catch {}
  window.dispatchEvent(new CustomEvent(RECENTLY_PLAYED_EVENT, { detail: updated }));
  return updated;
}

/** List badalne pe callback (doosre tab ka badlaav bhi "storage" event se). Unsubscribe lautata hai. */
export function subscribeRecentlyPlayed(onChange: (songs: RecentSong[]) => void): () => void {
  if (typeof window === "undefined") return () => {};
  const local = (e: Event) => onChange((e as CustomEvent<RecentSong[]>).detail ?? readRecentlyPlayed());
  const otherTab = (e: StorageEvent) => {
    if (e.key === RECENTLY_PLAYED_KEY) onChange(readRecentlyPlayed());
  };
  window.addEventListener(RECENTLY_PLAYED_EVENT, local);
  window.addEventListener("storage", otherTab);
  return () => {
    window.removeEventListener(RECENTLY_PLAYED_EVENT, local);
    window.removeEventListener("storage", otherTab);
  };
}
