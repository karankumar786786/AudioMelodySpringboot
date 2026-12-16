/** Playlist ka data shape (server se jaisa aata hai). */
export interface Playlist {
  id: string;
  name: string;
  coverImageKey?: string;
  videoKey?: string;
  totalSongs: number;
  createdAt?: string;
  updatedAt?: string;
}
