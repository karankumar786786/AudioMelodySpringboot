/** Users page: accounts, roles, block, sessions. */
"use client";

import { RefreshCw } from "lucide-react";
import { useState } from "react";
import { DataTable } from "@/components/data-table/DataTable";
import { useServerTable } from "@/components/data-table/useServerTable";
import { useConfirm } from "@/components/feedback/ConfirmProvider";
import { useToast } from "@/components/feedback/ToastProvider";
import {
  GhostButton,
  num,
  PageHeader,
  PageShell,
  SelectPill,
  StatCard,
  StatRow,
} from "@/components/studio/kit";
import { useAuth } from "@/lib/auth-context";
import { usePermissions } from "@/lib/permissions";
import { useDashboardStats } from "@/lib/queries/dashboard";
import { useUserAction, useUsers } from "@/lib/queries/users";
import { SignupsByMonth } from "./components/SignupsByMonth";
import { UserSessionsModal } from "./components/UserSessionsModal";
import { allowedActions, userColumns } from "./components/userColumns";
import type {
  RoleFilter,
  StatusFilter,
  UserActionType,
  UserItem,
} from "./types";

/** UsersPage component (kaam upar file header me). */
export default function UsersPage() {
  const { user: currentUser } = useAuth();
  const { can } = usePermissions();
  const confirm = useConfirm();
  const toast = useToast();

  const table = useServerTable({
    initialFilters: {
      role: "ALL" as RoleFilter,
      status: "ALL" as StatusFilter,
    },
  });
  const { pagination, filters } = table;
  const usersQuery = useUsers({
    page: pagination.pageIndex,
    size: pagination.pageSize,
    search: table.debouncedSearch,
    role: filters.role,
    status: filters.status,
  });
  const rows = usersQuery.data?.rows ?? [];
  const total = usersQuery.data?.total ?? 0;
  const meta = usersQuery.data?.meta;

  const [sessionsUser, setSessionsUser] = useState<UserItem | null>(null);
  const userAction = useUserAction();

  /** Account action: "sessions" = modal kholo; apne account pe khatarnaak action mana; delete / block pe confirm (email likhwa ke). */
  const handleAction = async (user: UserItem, action: UserActionType) => {
    if (action === "sessions") {
      setSessionsUser(user);
      return;
    }
    const allowed = allowedActions(user, { currentUser, can });
    if (
      allowed.isSelf &&
      (action === "block" || action === "demote" || action === "delete")
    ) {
      toast(
        "You cannot perform destructive actions on your own active account",
        "error",
      );
      return;
    }
    if (action === "delete" || action === "block") {
      const ok = await confirm(
        action === "delete"
          ? {
              title: `Delete ${user.email}?`,
              description:
                "The account, its sessions and its recommendation history are removed. This cannot be undone.",
              confirmLabel: "Delete account",
              destructive: true,
              typeToConfirm: user.email,
            }
          : {
              title: `Block ${user.email}?`,
              description:
                "The user is signed out on every device and cannot sign in until unblocked.",
              confirmLabel: "Block account",
              destructive: true,
              typeToConfirm: user.email,
            },
      );
      if (!ok) return;
    }
    userAction.mutate({ user, action });
  };

  const pending =
    userAction.isPending && userAction.variables
      ? {
          email: userAction.variables.user.email,
          action: userAction.variables.action as UserActionType,
        }
      : null;

  const columns = userColumns({
    currentUser,
    can,
    pending,
    onAction: handleAction,
  });

  const { data: stats } = useDashboardStats();
  const blocked = meta?.blockedCount ?? 0;

  return (
    <PageShell>
      <PageHeader
        title="Users"
        subtitle={`${num(total)} accounts`}
        search={{
          placeholder: "Search users…",
          value: table.search,
          onChange: table.setSearch,
        }}
        action={
          <GhostButton
            onClick={() => usersQuery.refetch()}
            disabled={usersQuery.isFetching}
            icon={
              <RefreshCw
                className={`w-[18px] h-[18px] ${usersQuery.isFetching ? "animate-spin" : ""}`}
              />
            }
          >
            Refresh
          </GhostButton>
        }
      />

      <StatRow>
        <StatCard
          label="Total users"
          value={num(stats?.totalUsers ?? total)}
          hint={blocked ? `${num(blocked)} blocked` : "all active"}
          tone={blocked ? "warn" : "ok"}
        />
        <StatCard
          label="Admins"
          value={num(stats?.adminCount)}
          hint={`${num(stats?.superAdminCount)} super admin`}
        />
        <StatCard
          label="With playlists"
          value={num(stats?.usersWithPlaylists)}
          hint={`${num(stats?.userPlaylistsTotal)} user playlists total`}
        />
        <SignupsByMonth />
      </StatRow>

      <DataTable<UserItem>
        columns={columns}
        data={rows}
        getRowId={(u) => u.id || u.email}
        rowCount={total}
        pagination={pagination}
        onPaginationChange={table.setPagination}
        loading={usersQuery.isPending}
        fetching={usersQuery.isFetching}
        error={usersQuery.error}
        onRetry={() => usersQuery.refetch()}
        toolbar={
          <>
            <SelectPill<RoleFilter>
              value={filters.role}
              onChange={(r) => table.setFilter("role", r)}
              options={[
                { value: "ALL", label: "All roles" },
                { value: "ADMIN", label: "Admins" },
                { value: "USER", label: "Users" },
              ]}
            />
            <SelectPill<StatusFilter>
              value={filters.status}
              onChange={(st) => table.setFilter("status", st)}
              options={[
                { value: "ALL", label: "All statuses" },
                { value: "ACTIVE", label: "Active" },
                { value: "BLOCKED", label: "Blocked" },
              ]}
            />
          </>
        }
        exportFileName="users"
        storageKey="users-v2"
        itemLabel="users"
      />

      <UserSessionsModal
        user={sessionsUser}
        isOpen={Boolean(sessionsUser)}
        onClose={() => setSessionsUser(null)}
      />
    </PageShell>
  );
}
