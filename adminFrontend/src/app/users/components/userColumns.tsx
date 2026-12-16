/** Users table ke columns aur actions. */
"use client";

import type { ColumnDef } from "@tanstack/react-table";
import {
  ArrowDownCircle,
  ArrowUpCircle,
  Smartphone,
  Trash2,
  UserCheck,
  UserX,
} from "lucide-react";
import { Tag } from "@/components/studio/kit";
import { RowMenu } from "@/components/studio/RowMenu";
import type { Permission } from "@/lib/permissions";
import type { UserActionType, UserItem } from "../types";

/** User ka role (ADMIN / SUPER_ADMIN / USER). */
export function roleOf(u: UserItem) {
  const role = (u.role || "USER").toUpperCase();
  const isSuperAdmin = role === "SUPER_ADMIN" || role === "SUPERADMIN";
  return { role, isSuperAdmin, isAdmin: role === "ADMIN" || isSuperAdmin };
}

/** Ctx ka shape. */
interface Ctx {
  currentUser: { id?: string; email?: string } | null;
  can: (p: Permission) => boolean;
  pending: { email: string; action: UserActionType } | null;
  onAction: (user: UserItem, action: UserActionType) => void;
}

/** Login role `u` pe kaunse account actions le sakta hai (backend ke checks jaisa). */
export function allowedActions(
  u: UserItem,
  { currentUser, can }: Pick<Ctx, "currentUser" | "can">,
) {
  const { isAdmin, isSuperAdmin } = roleOf(u);
  const isSelf = u.id === currentUser?.id || u.email === currentUser?.email;
  const protectedTarget = isSelf || isSuperAdmin;
  return {
    isSelf,
    promote: !protectedTarget && !isAdmin && can("user.promote"),
    demote: !protectedTarget && isAdmin && can("user.demote"),
    block: !protectedTarget && can(isAdmin ? "user.blockAdmin" : "user.block"),
    delete: !protectedTarget && can("user.delete"),
    sessions: can("user.sessions"),
  };
}

/** Users table ke columns. */
export function userColumns(ctx: Ctx): ColumnDef<UserItem>[] {
  return [
    {
      id: "name",
      accessorFn: (u) => u.userName || u.name || u.email.split("@")[0],
      header: "User",
      cell: ({ row, getValue }) => {
        const u = row.original;
        const name = getValue<string>();
        const isSelf =
          u.id === ctx.currentUser?.id || u.email === ctx.currentUser?.email;
        // Har user ka apna rang (id se), design jaisa
        const colors = [
          "#9b8cff",
          "#3dd68c",
          "#5aa9ff",
          "#f5b544",
          "#ff6fa8",
          "#7a3552",
          "#3d5a8a",
          "#2e6e57",
        ];
        const key = u.id || u.email;
        let h = 0;
        for (const ch of key) h = (h * 31 + ch.charCodeAt(0)) >>> 0;
        const bg = colors[h % colors.length];
        const initial = (u.id || name).replace(/^user_/, "")[0]?.toUpperCase();
        return (
          <div className="flex items-center gap-3 min-w-0">
            <div
              className="w-11 h-11 rounded-full flex items-center justify-center font-semibold text-lg text-[#0b0a10] shrink-0"
              style={{ background: bg }}
            >
              {initial || "U"}
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <span className="text-[15px] text-foreground truncate max-w-52">
                  {name}
                </span>
                {isSelf && <Tag tone="brand">You</Tag>}
              </div>
              <span className="font-mono text-xs text-zinc-500">
                id {u.id ? `${u.id.substring(0, 8)}…` : "—"}
              </span>
            </div>
          </div>
        );
      },
    },
    {
      id: "email",
      accessorFn: (u) => u.email,
      header: "Email",
      cell: ({ getValue }) => (
        <span className="font-mono text-xs text-zinc-400 truncate max-w-56 block">
          {getValue<string>()}
        </span>
      ),
    },
    {
      id: "role",
      accessorFn: (u) => roleOf(u).role,
      header: "Role",
      cell: ({ row }) => {
        const { isAdmin, isSuperAdmin } = roleOf(row.original);
        return isSuperAdmin ? (
          <Tag tone="brand">Super admin</Tag>
        ) : isAdmin ? (
          <Tag tone="info">Admin</Tag>
        ) : (
          <Tag>User</Tag>
        );
      },
    },
    {
      id: "status",
      accessorFn: (u) => (u.status || "ACTIVE").toUpperCase(),
      header: "Status",
      cell: ({ getValue }) =>
        getValue<string>() === "BLOCKED" ? (
          <Tag tone="bad" dot>
            Blocked
          </Tag>
        ) : (
          <Tag tone="live" dot>
            Active
          </Tag>
        ),
    },
    {
      id: "createdAt",
      accessorFn: (u) => u.createdAt ?? "",
      header: "Joined",
      cell: ({ getValue }) => {
        const v = getValue<string>();
        return (
          <span className="font-mono text-xs text-zinc-300 whitespace-nowrap">
            {v
              ? new Date(v).toLocaleDateString("en-GB", {
                  day: "numeric",
                  month: "short",
                  year: "numeric",
                })
              : "—"}
          </span>
        );
      },
    },
    {
      id: "playlists",
      accessorFn: (u) => u.playlistCount ?? 0,
      header: "Playlists",
      cell: ({ getValue }) => (
        <span className="font-mono text-sm text-zinc-300">
          {getValue<number>()}
        </span>
      ),
    },
    {
      id: "likes",
      accessorFn: (u) => u.likeCount ?? 0,
      header: "Likes",
      cell: ({ getValue }) => (
        <span className="font-mono text-sm text-zinc-300">
          {getValue<number>()}
        </span>
      ),
    },
    {
      id: "devices",
      accessorFn: (u) => u.deviceCount ?? 0,
      header: "Devices",
      cell: ({ getValue }) => (
        <span className="font-mono text-sm text-zinc-300">
          {getValue<number>()}
        </span>
      ),
    },
    {
      id: "actions",
      header: () => <span className="sr-only">Actions</span>,
      enableSorting: false,
      enableHiding: false,
      meta: {
        csv: false,
        label: "Actions",
        headerClassName: "text-right",
        cellClassName: "text-right",
      },
      cell: ({ row }) => {
        const u = row.original;
        const allowed = allowedActions(u, ctx);
        const { isAdmin } = roleOf(u);
        const isBlocked = (u.status || "ACTIVE").toUpperCase() === "BLOCKED";
        const op = ctx.pending?.email === u.email ? ctx.pending.action : null;
        const icon = "w-4 h-4";
        return (
          <RowMenu
            label={`Actions for ${u.email}`}
            items={[
              allowed.sessions && {
                label: "Devices",
                icon: <Smartphone className={icon} />,
                onClick: () => ctx.onAction(u, "sessions"),
              },
              allowed.promote &&
                !isAdmin && {
                  label: "Make admin",
                  icon: <ArrowUpCircle className={icon} />,
                  disabled: Boolean(op),
                  onClick: () => ctx.onAction(u, "promote"),
                },
              allowed.demote && {
                label: "Demote to user",
                icon: <ArrowDownCircle className={icon} />,
                disabled: Boolean(op),
                onClick: () => ctx.onAction(u, "demote"),
              },
              allowed.block && {
                label: isBlocked ? "Unblock" : "Block",
                icon: isBlocked ? (
                  <UserCheck className={icon} />
                ) : (
                  <UserX className={icon} />
                ),
                disabled: Boolean(op),
                onClick: () => ctx.onAction(u, isBlocked ? "unblock" : "block"),
              },
              allowed.delete && {
                label: "Delete account",
                icon: <Trash2 className={icon} />,
                danger: true,
                disabled: Boolean(op),
                onClick: () => ctx.onAction(u, "delete"),
              },
            ]}
          />
        );
      },
    },
  ];
}
