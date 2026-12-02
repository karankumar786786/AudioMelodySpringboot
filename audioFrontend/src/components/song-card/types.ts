/** song-card folder ke types. */
import type { Song } from "@/lib/api";

/** SongCard ke props. */
export interface SongCardProps {
  song: Song;
  priority?: boolean;
  onRemove?: () => void;
  className?: string;
}
