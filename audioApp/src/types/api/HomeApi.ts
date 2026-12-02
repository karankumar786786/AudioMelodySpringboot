/** Home API ke request / response types. */
import { Song } from "../entity/SongEntity";
import { Artist } from "../entity/ArtistEntity";
import { Playlist } from "../entity/PlaylistEntity";

/** Pages ki ginti wali jaankari (total, active...). */
export interface PaginationMetaData {
  id?: string;
  tableName?: string;
  totalCount?: number;
  activeCount?: number;
  blockedCount?: number;
  deletedCount?: number;
  updatedAt?: string;
}

/** Pages wala jawab: content + page + size + metadata. */
export interface PaginatedResponse<T> {
  content: T[];
  page: number;
  size: number;
  paginationMetaData?: PaginationMetaData;
}

/** HomeFeedData ka data shape. */
export interface HomeFeedData {
  featuredSongs: Song[];
  trendingSongs: Song[];
  topArtists: Artist[];
  featuredPlaylists: Playlist[];
  recommendations: Song[];
  discoverFeed: Song[];
}
