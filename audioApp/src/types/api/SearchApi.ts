/** Search API ke request / response types. */
import { Song, Artist, Playlist } from "@/types";
import { UserPlaylist } from "../entity/UserPlaylistEntity";

/** SearchResult ka data shape. */
export interface SearchResult {
  songs: Song[];
  artists: Artist[];
  playlists: Playlist[];
  userPlaylists: UserPlaylist[];
}

/** WordSuggestion ka data shape. */
export interface WordSuggestion {
  label: string;
  type: "word" | "song" | "artist";
  matchedPrefix?: string;
}

/** RecentSearchItem ka data shape. */
export interface RecentSearchItem {
  id: string;
  type: "word" | "song" | "artist" | "playlist" | "userPlaylist";
  label: string;
  subtitle?: string;
  imageKey?: string;
  timestamp: number;
  data?: any;
}

/** AutocompleteResult ka data shape. */
export interface AutocompleteResult {
  wordSuggestions: WordSuggestion[];
  prediction: string;
  songs: Song[];
  artists: Artist[];
  playlists: Playlist[];
  userPlaylists: UserPlaylist[];
}

/** Search history entry kis cheez ki hai. */
export type SearchHistoryType = "SONG" | "ARTIST" | "PLAYLIST" | "USER_PLAYLIST";

/** UserSearchHistoryItem ka data shape. */
export interface UserSearchHistoryItem {
  id: string;
  type: SearchHistoryType;
  song?: Song | null;
  artist?: Artist | null;
  playlist?: Playlist | null;
  userPlaylist?: UserPlaylist | null;
  createdAt: string;
}

/** UserSearchHistoryGrouped ka data shape. */
export interface UserSearchHistoryGrouped {
  recent: UserSearchHistoryItem[];
  songs: Song[];
  artists: Artist[];
  playlists: Playlist[];
  userPlaylists: UserPlaylist[];
}

/** SaveSearchHistory request ki body. */
export interface SaveSearchHistoryRequest {
  type: SearchHistoryType;
  songId?: string;
  artistId?: string;
  playlistId?: string;
  userPlaylistId?: string;
}

/** TrackSearchClick request ki body. */
export interface TrackSearchClickRequest {
  type: SearchHistoryType;
  id: string;
}

/** TrackSearchPlay request ki body. */
export interface TrackSearchPlayRequest {
  songId: string;
}
