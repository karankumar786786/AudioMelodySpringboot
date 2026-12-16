/** Kisi bhi page se ek gaana bajao (radio ke saath) - SongCard jaisa hi tareeka. */
import { musicApi, type Song } from "@/lib/api";
import { mapToPlayerSong } from "@/lib/player-utils";
import { previewPlayer } from "@/lib/preview-player";
import { playerActions } from "@/store/player.store";

/**
 * Gaana bajao. Search / Algolia wale gaano me kabhi songKey nahi hota,
 * to pehle DB se poori details lao, phir radio shuru karo.
 */
export async function playSong(song: Song): Promise<void> {
  previewPlayer.stopPreview(true);
  let songToPlay = song;
  if (!song.songKey && song.id) {
    try {
      const res = await musicApi.songs.getById(song.id);
      if (res?.data) songToPlay = { ...song, ...res.data };
    } catch (err) {
      console.warn(
        "Gaane ki details nahi aayi, jo hai usi se bajate hain:",
        err,
      );
    }
  }
  playerActions.playWithRadio(mapToPlayerSong(songToPlay));
}

/** Seconds ko "4:05" jaisa likho. */
export function formatDuration(seconds?: number | null): string {
  if (!seconds || seconds < 0) return "--:--";
  const m = Math.floor(seconds / 60);
  const s = Math.floor(seconds % 60);
  return `${m}:${s.toString().padStart(2, "0")}`;
}
