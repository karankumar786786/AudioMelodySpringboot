/** Playlist ka shape. */
export interface Playlist {
  id: string;
  name: string;
  description: string;
  coverImageKey: string;
  videoKey?: string;
  totalSongs: number;
  status?: string;
  createdAt?: string;
  /** Playlist ke gaano ke kul streams (list API). */
  streams?: number;
}

/** PlaylistSong ka shape. */
export interface PlaylistSong {
  id: string;
  title: string;
  artistName?: string;
  duration?: number;
  songKey?: string;
  imageKey?: string;
  videoKey?: string | null;
  fullVideoKey?: string | null;
  isFeatured?: boolean;
  genre?: string;
  language?: string;
  album?: string;
  lrclibId?: string | null;
  totalStreams?: number;
  status?: string;
  createdAt?: string;
}

/** CreatePlaylistFormData ka shape. */
export interface CreatePlaylistFormData {
  name: string;
  description: string;
  coverImage: File | null;
  videoFile: File | null;
}
