/** UserItem ka shape. */
export interface UserItem {
  id: string;
  userName?: string | null;
  name?: string | null;
  email: string;
  role: string;
  status: "ACTIVE" | "BLOCKED" | "DELETED" | string;
  createdAt?: string;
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
