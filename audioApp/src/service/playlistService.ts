/** Playlists ki API: admin ki playlists aur user ki apni playlists (banao, badlo, gaane jodo / hatao). */
import { api } from "./baseApi";
import { Playlist, UserPlaylist, Song, PaginatedResponse } from "@/types";

/** Playlist service ke functions. */
export interface PlaylistService {
  // Admin ki (system) playlists
  getPlaylistById(id: string): Promise<Playlist>;
  getPlaylistSongs(
    id: string,
    page?: number,
    size?: number
  ): Promise<PaginatedResponse<Song>>;

  // User ki apni playlists
  getUserPlaylists(
    page?: number,
    size?: number
  ): Promise<PaginatedResponse<UserPlaylist>>;
  getUserPlaylistById(id: string): Promise<UserPlaylist>;
  getUserPlaylistSongs(
    id: string,
    page?: number,
    size?: number
  ): Promise<PaginatedResponse<Song>>;
  createUserPlaylist(
    name: string,
    privacy?: "PUBLIC" | "PRIVATE" | "SHARE_BY_LINK"
  ): Promise<UserPlaylist>;
  deleteUserPlaylist(id: string): Promise<void>;
  addSongToUserPlaylist(
    playlistId: string,
    songId: string
  ): Promise<UserPlaylist>;
  removeSongFromUserPlaylist(
    playlistId: string,
    songId: string
  ): Promise<UserPlaylist>;
  updatePlaylistPrivacy(
    id: string,
    privacy: "PUBLIC" | "PRIVATE" | "SHARE_BY_LINK"
  ): Promise<UserPlaylist>;
  renamePlaylist(
    id: string,
    name: string
  ): Promise<UserPlaylist>;
}

export const playlistService: PlaylistService = {
  // System Playlists
  /** Admin playlist id se. */
  async getPlaylistById(id: string): Promise<Playlist> {
    const response = await api.get<Playlist>(`/playlists/${encodeURIComponent(id)}`);
    return response.data;
  },

  /** Admin playlist ke gaane, pages me. */
  async getPlaylistSongs(
    id: string,
    page = 0,
    size = 20
  ): Promise<PaginatedResponse<Song>> {
    const response = await api.get<PaginatedResponse<Song>>(
      `/playlists/${encodeURIComponent(id)}/songs?page=${page}&size=${size}`
    );
    return response.data;
  },

  // User Playlists
  /** User ki playlists, pages me. */
  async getUserPlaylists(
    page = 0,
    size = 20
  ): Promise<PaginatedResponse<UserPlaylist>> {
    const response = await api.get<PaginatedResponse<UserPlaylist>>(
      `/user/playlists?page=${page}&size=${size}`
    );
    return response.data;
  },

  /** User ki ek playlist. */
  async getUserPlaylistById(id: string): Promise<UserPlaylist> {
    const response = await api.get<UserPlaylist>(
      `/user/playlists/${encodeURIComponent(id)}`
    );
    return response.data;
  },

  /** User playlist ke gaane, pages me. */
  async getUserPlaylistSongs(
    id: string,
    page = 0,
    size = 20
  ): Promise<PaginatedResponse<Song>> {
    const response = await api.get<PaginatedResponse<Song>>(
      `/user/playlists/${encodeURIComponent(id)}/songs?page=${page}&size=${size}`
    );
    return response.data;
  },

  /** Nayi playlist banao. */
  async createUserPlaylist(
    name: string,
    privacy: "PUBLIC" | "PRIVATE" | "SHARE_BY_LINK" = "PRIVATE"
  ): Promise<UserPlaylist> {
    const response = await api.post<UserPlaylist>("/user/playlists", {
      name,
      privacy,
    });
    return response.data;
  },

  /** Playlist delete karo. */
  async deleteUserPlaylist(id: string): Promise<void> {
    await api.delete(`/user/playlists/${encodeURIComponent(id)}`);
  },

  /** Playlist me gaana jodo. */
  async addSongToUserPlaylist(
    playlistId: string,
    songId: string
  ): Promise<UserPlaylist> {
    const response = await api.post<UserPlaylist>(
      `/user/playlists/${encodeURIComponent(playlistId)}/songs`,
      { songId }
    );
    return response.data;
  },

  /** Playlist se gaana hatao. */
  async removeSongFromUserPlaylist(
    playlistId: string,
    songId: string
  ): Promise<UserPlaylist> {
    const response = await api.delete<UserPlaylist>(
      `/user/playlists/${encodeURIComponent(playlistId)}/songs/${encodeURIComponent(songId)}`
    );
    return response.data;
  },

  /** Playlist public / private karo. */
  async updatePlaylistPrivacy(
    id: string,
    privacy: "PUBLIC" | "PRIVATE" | "SHARE_BY_LINK"
  ): Promise<UserPlaylist> {
    const response = await api.patch<UserPlaylist>(
      `/user/playlists/${encodeURIComponent(id)}/privacy`,
      { privacy }
    );
    return response.data;
  },

  /** Playlist ka naam badlo. */
  async renamePlaylist(id: string, name: string): Promise<UserPlaylist> {
    const response = await api.put<UserPlaylist>(
      `/user/playlists/${encodeURIComponent(id)}`,
      { name }
    );
    return response.data;
  },
};
