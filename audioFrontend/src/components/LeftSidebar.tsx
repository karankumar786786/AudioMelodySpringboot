/** Left sidebar: main nav (Home, Search, Library, Shorts, Liked) + user ki playlists. */
"use client";

import {
  Clapperboard,
  Globe,
  Heart,
  Home,
  Library,
  Link2,
  Lock,
  Plus,
  Search,
  Sparkles,
} from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { PlaylistThumbnail } from "@/components/PlaylistThumbnail";
import { focusSearchBar } from "@/components/search";
import { useCreatePlaylistMutation, useUserPlaylists } from "@/hooks/queries";
import { useAppSelector } from "@/store/hooks";
import { playerActions } from "@/store/player.store";

const menuItems = [
  { icon: Home, label: "Home", href: "/home" },
  // Search alag page nahi - header ka search bar focus hota hai
  { icon: Search, label: "Search", href: null },
  { icon: Library, label: "Your library", href: "/library" },
  { icon: Clapperboard, label: "Shorts", href: "/shorts" },
  { icon: Heart, label: "Liked songs", href: "/my-playlists/favourites" },
];

/** Playlist ke neeche wali chhoti line: privacy + gaano ki ginti. */
function playlistSubtitle(playlist: any): string {
  const count = Number(playlist.totalSongs ?? 0);
  const songs = `${count} ${count === 1 ? "song" : "songs"}`;
  if (playlist.privacy === "PUBLIC") return `Public · ${songs}`;
  if (playlist.privacy === "SHARE_BY_LINK") return `Shared by link · ${songs}`;
  return `Private · ${songs}`;
}

/** LeftSidebar component (kaam upar file header me). */
export function LeftSidebar() {
  const pathname = usePathname();
  const router = useRouter();
  const systemUser = useAppSelector((s) => s.auth.systemUser);
  const [hasMounted, setHasMounted] = useState(false);
  const createPlaylist = useCreatePlaylistMutation();

  useEffect(() => {
    setHasMounted(true);
  }, []);

  // biome-ignore lint/correctness/useExhaustiveDependencies: pathname badle (naya page) to lyrics view band karna hai
  useEffect(() => {
    playerActions.closeLyrics();
  }, [pathname]);

  /** Sidebar me kuch dabaya - lyrics view band karo. */
  const handleSidebarClick = () => {
    playerActions.closeLyrics();
  };

  const { data: userPlaylists = [], isLoading } = useUserPlaylists();

  /** Nayi private playlist banao aur seedha uske page pe jao. */
  const handleCreatePlaylist = () => {
    if (!systemUser || createPlaylist.isPending) return;
    const name = `My playlist #${userPlaylists.length + 1}`;
    createPlaylist.mutate(
      { name, privacy: "PRIVATE" },
      {
        onSuccess: (created: any) => {
          if (created?.id) router.push(`/my-playlists/${created.id}`);
        },
      },
    );
  };

  /** Nav item active hai? (Home exact, baaki prefix se) */
  const isActive = (href: string) =>
    href === "/home"
      ? pathname === href
      : pathname === href || pathname.startsWith(`${href}/`);

  return (
    <aside className="w-16 xl:w-56 bg-background flex flex-col h-[calc(100vh-64px)] fixed left-0 top-16 z-40 overflow-hidden transition-[width] duration-200">
      <div className="pt-4 px-1.5 xl:px-3 pb-5 flex flex-col h-full bg-background">
        <div className="space-y-6 flex-1 overflow-y-auto no-scrollbar pb-24">
          {/* Main nav */}
          <nav className="space-y-1">
            {menuItems.map((item) => {
              const active = item.href !== null && isActive(item.href);
              const className = `w-full flex items-center justify-center xl:justify-start gap-3.5 px-2 xl:px-3 py-2.5 rounded-xl text-[15px] font-semibold transition-all duration-200 ${
                active
                  ? "bg-muted text-white"
                  : "text-zinc-400 hover:text-white hover:bg-muted/60"
              }`;
              const content = (
                <>
                  <item.icon
                    size={20}
                    className={`shrink-0 ${active ? "text-white" : "text-zinc-400"}`}
                    fill={
                      active && item.icon === Heart ? "currentColor" : "none"
                    }
                  />
                  <span className="hidden xl:inline">{item.label}</span>
                </>
              );
              if (item.href === null) {
                return (
                  <button
                    key={item.label}
                    type="button"
                    onClick={() => {
                      handleSidebarClick();
                      focusSearchBar();
                    }}
                    title={item.label}
                    className={className}
                  >
                    {content}
                  </button>
                );
              }
              return (
                <Link
                  key={item.label}
                  href={item.href}
                  onClick={handleSidebarClick}
                  title={item.label}
                  className={className}
                >
                  {content}
                </Link>
              );
            })}
          </nav>

          {/* User ki playlists */}
          <section suppressHydrationWarning>
            <h3 className="hidden xl:block px-3 mb-2 text-[11px] font-bold text-zinc-500 uppercase tracking-[0.08em]">
              Your playlists
            </h3>

            <nav className="space-y-0.5">
              {/* Nayi playlist */}
              <button
                type="button"
                onClick={handleCreatePlaylist}
                disabled={!systemUser || createPlaylist.isPending}
                title="Create playlist"
                className="w-full flex items-center justify-center xl:justify-start gap-3 px-1.5 xl:px-2.5 py-2 rounded-lg text-[14px] font-semibold text-zinc-400 hover:text-white hover:bg-muted/60 transition-all disabled:opacity-50 disabled:cursor-not-allowed"
              >
                <span className="w-9 h-9 rounded-lg bg-muted flex items-center justify-center shrink-0">
                  <Plus size={18} />
                </span>
                <span className="hidden xl:inline">
                  {createPlaylist.isPending ? "Creating…" : "Create playlist"}
                </span>
              </button>

              {!hasMounted || isLoading ? (
                <div className="space-y-2 px-2 opacity-20 pt-1">
                  <div className="h-9 bg-zinc-800 rounded-lg animate-pulse" />
                  <div className="h-9 bg-zinc-800 rounded-lg animate-pulse" />
                </div>
              ) : userPlaylists.length > 0 ? (
                userPlaylists.map((playlist: any) => {
                  const effectiveOwnerId = playlist.ownerId || playlist.userId;
                  const isDynamicSaved = Boolean(
                    effectiveOwnerId &&
                      systemUser?.id &&
                      effectiveOwnerId !== systemUser.id,
                  );
                  const active = pathname === `/my-playlists/${playlist.id}`;
                  const PrivacyIcon =
                    playlist.privacy === "PUBLIC"
                      ? Globe
                      : playlist.privacy === "SHARE_BY_LINK"
                        ? Link2
                        : Lock;

                  return (
                    <Link
                      key={playlist.id}
                      href={`/my-playlists/${playlist.id}`}
                      onClick={handleSidebarClick}
                      title={
                        isDynamicSaved
                          ? `${playlist.name} (Curated by ${playlist.ownerName || "Creator"})`
                          : playlist.name
                      }
                      className={`flex items-center justify-center xl:justify-start gap-3 px-1.5 xl:px-2.5 py-2 rounded-lg transition-all group ${
                        active ? "bg-muted" : "hover:bg-muted/60"
                      }`}
                    >
                      <PlaylistThumbnail playlist={playlist} size={36} />
                      <div className="hidden xl:flex flex-col min-w-0 flex-1">
                        <span
                          className={`truncate text-[14px] font-semibold ${active ? "text-white" : "text-zinc-200"}`}
                        >
                          {playlist.name}
                        </span>
                        {isDynamicSaved ? (
                          <span className="flex items-center gap-1 text-[12px] text-zinc-500 truncate">
                            <Sparkles size={11} className="shrink-0" />
                            {playlist.ownerName || "Saved"}
                          </span>
                        ) : (
                          <span className="flex items-center gap-1 text-[12px] text-zinc-500 truncate">
                            <PrivacyIcon size={11} className="shrink-0" />
                            {playlistSubtitle(playlist)}
                          </span>
                        )}
                      </div>
                    </Link>
                  );
                })
              ) : (
                <div className="hidden xl:block px-3 py-2 text-xs text-zinc-500 font-medium">
                  {systemUser
                    ? "No playlists yet"
                    : "Sign in to see your playlists"}
                </div>
              )}
            </nav>
          </section>
        </div>
      </div>
    </aside>
  );
}
