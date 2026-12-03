/** command-palette folder ke types. */
export interface CommandPaletteModalProps {
  isOpen: boolean;
  onClose: () => void;
}

/** TabType ka shape. */
export type TabType = "all" | "songs" | "artists" | "playlists";

/** NavigableItem ka shape. */
export interface NavigableItem {
  id: string;
  historyId?: string;
  type: "song" | "artist" | "playlist" | "history";
  title: string;
  subtitle?: string;
  imageKey?: string;
  data: any;
}
