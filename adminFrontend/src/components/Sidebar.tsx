/** Left sidebar (design/admin/* jaisa): logo + Admin tag, har page ki ginti, neeche admin ka naam. */
"use client";

import { LogOut } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import type { ReactNode } from "react";
import { useAuth } from "@/lib/auth-context";
import { useDashboardStats } from "@/lib/queries/dashboard";
import { useShorts } from "@/lib/queries/shorts";

/** Design ke apne line icons (22px, stroke 2). */
const ICONS: Record<string, ReactNode> = {
  "/": <path d="M4 20V10M10 20V4M16 20v-7M22 20H2" />,
  "/songs": (
    <>
      <circle cx="12" cy="12" r="9" />
      <circle cx="12" cy="12" r="2.5" />
    </>
  ),
  "/jobs": <path d="M12 16V4M7 9l5-5 5 5M4 20h16" />,
  "/artists": (
    <>
      <circle cx="9" cy="7" r="4" />
      <path d="M2 21v-1a7 7 0 0 1 14 0v1M16 3.5a4 4 0 0 1 0 7M22 21v-1a6 6 0 0 0-4-5.6" />
    </>
  ),
  "/playlists": <path d="M4 4v16M9 4v16M14 4.5l5.5 15" />,
  "/shorts": (
    <>
      <rect x="2" y="6" width="14" height="12" rx="2" />
      <path d="m22 8-6 4 6 4z" />
    </>
  ),
  "/users": (
    <>
      <circle cx="12" cy="8" r="4" />
      <path d="M4 21v-1a8 8 0 0 1 16 0v1" />
    </>
  ),
  "/catalog-health": (
    <>
      <circle cx="12" cy="12" r="9" />
      <path d="m8 12 3 3 5-6" />
    </>
  ),
  "/recommendations": (
    <>
      <path d="m12 3-1.9 5.8a2 2 0 0 1-1.3 1.3L3 12l5.8 1.9a2 2 0 0 1 1.3 1.3L12 21l1.9-5.8a2 2 0 0 1 1.3-1.3L21 12l-5.8-1.9a2 2 0 0 1-1.3-1.3Z" />
    </>
  ),
};

/** Ek nav item. */
interface NavItem {
  name: string;
  href: string;
  count?: number;
  tone?: "danger" | "warning";
  superOnly?: boolean;
}

/** Sidebar component. */
export function Sidebar() {
  const pathname = usePathname();
  const { user, logout } = useAuth();
  const { data: stats } = useDashboardStats();
  // Shorts ki ginti dashboard stats me nahi hai: 1 row wala page maango, total le lo
  const { data: shortsPage } = useShorts({
    page: 0,
    size: 1,
    search: "",
    status: "ALL",
    owner: "ALL",
    reported: false,
  });

  const roleUpper = user?.role?.toUpperCase() || "";
  const isSuperAdmin =
    roleUpper === "SUPERADMIN" || roleUpper === "SUPER_ADMIN";

  const items: NavItem[] = [
    { name: "Dashboard", href: "/" },
    { name: "Songs", href: "/songs", count: stats?.totalSongs },
    {
      name: "Upload jobs",
      href: "/jobs",
      count: stats?.failedJobs ? stats.failedJobs : stats?.totalJobs,
      tone: stats?.failedJobs ? "danger" : undefined,
    },
    { name: "Artists", href: "/artists", count: stats?.totalArtists },
    { name: "Playlists", href: "/playlists", count: stats?.totalPlaylists },
    { name: "Shorts", href: "/shorts", count: shortsPage?.total },
    {
      name: "Users",
      href: "/users",
      count: stats?.totalUsers,
      superOnly: true,
    },
    {
      name: "Catalog health",
      href: "/catalog-health",
      count: stats?.catalogIssueCount,
    },
    {
      name: "Recommendations",
      href: "/recommendations",
    },
  ];

  return (
    <aside className="fixed left-0 top-0 h-full w-60 bg-card border-r border-white/8 flex flex-col px-3 py-5 gap-1 z-50 select-none">
      <Link href="/" className="flex items-center gap-2.5 pl-2.5 pb-5">
        {/* biome-ignore lint/performance/noImgElement: chhota static logo */}
        <img
          src="/image.png"
          alt="One Melody"
          className="w-[34px] h-[34px] object-contain shrink-0"
        />
        <span className="text-base font-semibold text-foreground whitespace-nowrap">
          One Melody
        </span>
        <span className="ml-1 px-2.5 py-1 rounded-lg bg-surface-2 text-[13px] text-zinc-400">
          Admin
        </span>
      </Link>

      <nav className="flex flex-col gap-1 flex-1 overflow-y-auto no-scrollbar">
        {items
          .filter((i) => !i.superOnly || isSuperAdmin)
          .map((item) => {
            const active =
              item.href === "/"
                ? pathname === "/"
                : pathname === item.href ||
                  pathname.startsWith(`${item.href}/`);
            return (
              <Link
                key={item.href}
                href={item.href}
                className={`flex items-center gap-3 px-3.5 py-2.5 rounded-xl text-sm transition-colors ${
                  active
                    ? "bg-white/10 text-white"
                    : "text-zinc-400 hover:bg-white/4 hover:text-zinc-200"
                }`}
              >
                <svg
                  width="22"
                  height="22"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth="2"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  aria-hidden="true"
                  className="shrink-0"
                >
                  {ICONS[item.href]}
                </svg>
                <span className="flex-1 truncate">{item.name}</span>
                {typeof item.count === "number" ? (
                  <span
                    className={`font-mono text-xs ${
                      item.tone === "danger"
                        ? "text-danger"
                        : item.tone === "warning"
                          ? "text-warning"
                          : "text-zinc-500"
                    }`}
                  >
                    {item.count.toLocaleString("en-IN")}
                  </span>
                ) : null}
              </Link>
            );
          })}
      </nav>

      {user && (
        <div className="flex items-center gap-3 px-2 pt-3 group">
          <div className="w-9 h-9 rounded-full bg-lavender text-[#0b0a10] font-semibold text-base flex items-center justify-center shrink-0">
            {(user.name || "A").charAt(0).toUpperCase()}
          </div>
          <div className="flex flex-col min-w-0 flex-1">
            <span className="text-[15px] text-foreground truncate">
              {user.name || "Administrator"}
            </span>
            <span className="font-mono text-xs text-zinc-500 truncate">
              {isSuperAdmin ? "Superuser" : "Admin"}
            </span>
          </div>
          <button
            type="button"
            onClick={logout}
            title="Sign out"
            className="p-2 rounded-lg text-zinc-500 hover:text-danger hover:bg-white/6 transition-colors cursor-pointer"
          >
            <LogOut className="w-4 h-4" />
          </button>
        </div>
      )}
    </aside>
  );
}
