/** Roles aur permissions (backend jaisa) + <Can> component. */
"use client";

import type { ReactNode } from "react";
import { useAuth } from "./auth-context";

/**
 * Admin roles aur har role kya kar sakta hai. Ye coreEngine admin API ke role checks jaisa hai:
 * `IsAdminUserPermission` (ADMIN aur SUPER_ADMIN) aur `IsSuperAdminUserPermission`
 * (sirf SUPER_ADMIN). Asli faisla backend ka; ye sirf wo buttons chhupata hai jo role ko
 * mana ho jaate. Naye roles ROLE_PERMISSIONS me jodo.
 */
export type AdminRole = "SUPER_ADMIN" | "ADMIN";

/** Permission ka shape. */
export type Permission =
  | "song.create"
  | "song.edit"
  | "song.delete"
  | "song.feature"
  | "artist.create"
  | "artist.edit"
  | "artist.delete"
  | "playlist.create"
  | "playlist.edit"
  | "playlist.delete"
  | "user.sessions"
  | "user.block"
  /** Aise account ko block / unblock jo khud ADMIN hai. */
  | "user.blockAdmin"
  | "user.promote"
  | "user.demote"
  | "user.delete"
  | "job.retry"
  | "job.recover"
  | "job.delete"
  | "job.purgeFailed"
  | "catalog.resync"
  /** One Melody ki taraf se short upload. */
  | "short.create"
  /** Shorts chhupao / dikhao / delete, aur reports sambhalo. */
  | "short.moderate"
  /** Kisi account ko shorts post karne se roko. */
  | "short.ban"
  /** POST /admin/jobs/sync-metadata: counts milao aur search / recommendations dobara sync. */
  | "system.syncMetadata";

const ADMIN_PERMISSIONS: Permission[] = [
  "song.create",
  "song.edit",
  "song.delete",
  "song.feature",
  "artist.create",
  "artist.edit",
  "artist.delete",
  "playlist.create",
  "playlist.edit",
  "playlist.delete",
  "user.sessions",
  "user.block",
  "job.retry",
  "job.recover",
  "job.delete",
  "catalog.resync",
  "short.create",
  "short.moderate",
  "short.ban",
];

const SUPER_ADMIN_ONLY: Permission[] = [
  "user.blockAdmin",
  "user.promote",
  "user.demote",
  "user.delete",
  "job.purgeFailed",
  "system.syncMetadata",
];

export const ROLE_PERMISSIONS: Record<AdminRole, ReadonlySet<Permission>> = {
  ADMIN: new Set(ADMIN_PERMISSIONS),
  SUPER_ADMIN: new Set([...ADMIN_PERMISSIONS, ...SUPER_ADMIN_ONLY]),
};

/** Role ko ek jaisa (upper case, anjaana = null). */
export function normalizeRole(
  role: string | null | undefined,
): AdminRole | null {
  const r = (role ?? "").toUpperCase().replace(/[\s-]/g, "_");
  if (r === "SUPER_ADMIN" || r === "SUPERADMIN") return "SUPER_ADMIN";
  if (r === "ADMIN") return "ADMIN";
  return null;
}

/** Role ke paas ye permission hai? */
export function can(
  role: string | null | undefined,
  permission: Permission,
): boolean {
  const r = normalizeRole(role);
  return r ? ROLE_PERMISSIONS[r].has(permission) : false;
}

/** usePermissions hook. */
export function usePermissions() {
  const { user } = useAuth();
  const role = normalizeRole(user?.role);
  return {
    role,
    isSuperAdmin: role === "SUPER_ADMIN",
    can: (permission: Permission) => can(role, permission),
  };
}

/** `children` sirf tab dikhao jab role ke paas `permission` ho. */
export function Can({
  permission,
  children,
  fallback = null,
}: {
  permission: Permission;
  children: ReactNode;
  fallback?: ReactNode;
}) {
  const { can: allowed } = usePermissions();
  return <>{allowed(permission) ? children : fallback}</>;
}
