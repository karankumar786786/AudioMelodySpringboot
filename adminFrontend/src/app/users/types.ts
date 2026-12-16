/** UserItem ka shape. */
export interface UserItem {
  id: string;
  userName?: string | null;
  name?: string | null;
  email: string;
  role: string;
  status: "ACTIVE" | "BLOCKED" | "DELETED" | string;
  createdAt?: string;
  /** User ki playlists (list API) */
  playlistCount?: number;
  /** Liked songs (list API) */
  likeCount?: number;
  /** Logged-in devices / sessions (list API) */
  deviceCount?: number;
}

/** RoleFilter ka shape. */
export type RoleFilter = "ALL" | "ADMIN" | "USER";
/** StatusFilter ka shape. */
export type StatusFilter = "ALL" | "ACTIVE" | "BLOCKED";
/** UserActionType ka shape. */
export type UserActionType =
  | "promote"
  | "demote"
  | "block"
  | "unblock"
  | "delete"
  | "sessions";
