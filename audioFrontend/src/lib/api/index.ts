/** Saari API modules ek jagah se. */
import { albumsApi } from "./albums";
import { artistsApi } from "./artists";
import { authApi } from "./auth";
import { interactionsApi } from "./interactions";
import { playlistsApi } from "./playlists";
import { searchApi } from "./search";
import { songsApi } from "./songs";
import { videosApi } from "./videos";
import { lyricsApi } from "./lyrics";
import { canvasApi } from "./canvas";
import { progressApi } from "./progress";
import { usersApi } from "./users";
import { recombeeApi } from "./recombee";

export * from "./types";
export * from "./client";
export * from "./songs";
export * from "./videos";
export * from "./lyrics";
export * from "./canvas";
export * from "./progress";
export * from "./artists";
export * from "./playlists";
export * from "./albums";
export * from "./users";
export * from "./interactions";
export * from "./search";
export * from "./auth";
export * from "./recombee";
export * from "./home-stream";

export const musicApi = {
  songs: songsApi,
  videos: videosApi,
  lyrics: lyricsApi,
  canvas: canvasApi,
  progress: progressApi,
  artists: artistsApi,
  playlists: playlistsApi,
  albums: albumsApi,
  users: usersApi,
  interactions: interactionsApi,
  search: searchApi,
  auth: authApi,
  recombee: recombeeApi,
};

export default musicApi;
