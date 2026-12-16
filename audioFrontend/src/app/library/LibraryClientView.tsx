/** Your library (browser side): liked songs, user ki playlists, followed artists ek grid me. */
"use client";

import { useQuery } from "@tanstack/react-query";
import { Globe, Heart, Link2, Lock, Plus, Sparkles } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { PlaylistThumbnail } from "@/components/PlaylistThumbnail";
import {
  useCreatePlaylistMutation,
  useFollowedArtists,
  useUserPlaylists,
} from "@/hooks/queries";
import { type Artist, musicApi } from "@/lib/api";
import { getImageUrl } from "@/lib/image-utils";
import { useAppSelector } from "@/store/hooks";

type Filter = "all" | "playlists" | "artists";

/** Loading ke waqt dikhne wale khaali tiles ki keys. */
const SKELETON_KEYS = [
  "s1",
  "s2",
  "s3",
  "s4",
  "s5",
  "s6",
  "s7",
  "s8",
  "s9",
  "s10",
];

const FILTERS: { key: Filter; label: string }[] = [
  { key: "all", label: "All" },
  { key: "playlists", label: "Playlists" },
  { key: "artists", label: "Artists" },
];

/** Library ka ek tile (chaukor art + naam + chhoti line). */
function Tile({
  href,
  art,
  title,
  subtitle,
}: {
  href: string;
  art: React.ReactNode;
  title: string;
  subtitle: React.ReactNode;
}) {
  return (
    <Link
      href={href}
      className="group flex flex-col gap-2.5 p-3 rounded-2xl bg-card hover:bg-muted transition-colors min-w-0"
    >
      <span className="block aspect-square w-full overflow-hidden rounded-xl">
        {art}
      </span>
      <span className="min-w-0">
        <span className="block truncate text-[15px] font-semibold text-white">
          {title}
        </span>
        <span className="flex items-center gap-1 truncate text-[13px] text-zinc-500">
          {subtitle}
        </span>
      </span>
    </Link>
  );
}

/** LibraryClientView component (kaam upar file header me). */
export function LibraryClientView() {
  const router = useRouter();
  const systemUser = useAppSelector((s) => s.auth.systemUser);
  const [filter, setFilter] = useState<Filter>("all");
  const createPlaylist = useCreatePlaylistMutation();

  const { data: playlists = [], isLoading: playlistsLoading } =
    useUserPlaylists();
  const { data: artists = [], isLoading: artistsLoading } = useFollowedArtists(
    Boolean(systemUser),
  );
  // Same key jo Liked songs page use karta hai - cache share hota hai
  const { data: favouritesRes } = useQuery({
    queryKey: ["favourites", systemUser?.id],
    queryFn: () => musicApi.users.getFavourites(),
    enabled: Boolean(systemUser?.id),
    staleTime: 1000 * 60 * 2,
  });
  const likedCount = (favouritesRes as any)?.data?.data?.length ?? 0;

  const handleCreate = () => {
    if (!systemUser || createPlaylist.isPending) return;
    createPlaylist.mutate(
      { name: `My playlist #${playlists.length + 1}`, privacy: "PRIVATE" },
      {
        onSuccess: (created: any) =>
          created?.id && router.push(`/my-playlists/${created.id}`),
      },
    );
  };

  if (!systemUser) {
    return (
      <div className="px-4 sm:px-6 md:px-8 xl:px-10 pt-(--app-content-pt,5rem)">
        <h1 className="text-3xl font-bold text-white tracking-tight">
          Your library
        </h1>
        <p className="text-sm text-zinc-400 mt-2">
          Sign in to see your liked songs, playlists and the artists you follow.
        </p>
      </div>
    );
  }

  const showPlaylists = filter !== "artists";
  const showArtists = filter !== "playlists";
  const loading = playlistsLoading || artistsLoading;

  return (
    <div className="px-4 sm:px-6 md:px-8 xl:px-10 pb-28 pt-(--app-content-pt,5rem) space-y-6">
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="flex-1 text-3xl font-bold text-white tracking-tight">
          Your library
        </h1>
        <div className="flex items-center gap-2">
          {FILTERS.map((f) => (
            <button
              key={f.key}
              type="button"
              onClick={() => setFilter(f.key)}
              className={`px-4 py-1.5 rounded-full text-sm font-semibold transition-colors ${
                filter === f.key
                  ? "bg-white text-background"
                  : "bg-muted text-white hover:bg-secondary"
              }`}
            >
              {f.label}
            </button>
          ))}
        </div>
      </div>

      {loading ? (
        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5 gap-4">
          {SKELETON_KEYS.map((k) => (
            <div
              key={k}
              className="aspect-[4/5] rounded-2xl bg-zinc-900 animate-pulse"
            />
          ))}
        </div>
      ) : (
        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5 gap-4">
          {showPlaylists && (
            <Tile
              href="/my-playlists/favourites"
              art={
                <span className="flex h-full w-full flex-col justify-end p-4 bg-gradient-to-br from-[#3b3552] to-[#9b8cff]">
                  <Heart
                    size={28}
                    fill="white"
                    className="text-white mb-auto"
                  />
                  <span className="text-lg font-bold text-white">
                    Liked songs
                  </span>
                  <span className="text-xs text-white/80">
                    {likedCount} songs
                  </span>
                </span>
              }
              title="Liked songs"
              subtitle={
                <>
                  <Heart size={11} className="shrink-0" /> Auto playlist
                </>
              }
            />
          )}

          {showPlaylists &&
            playlists.map((p: any) => {
              const ownerId = p.ownerId || p.userId;
              const saved = Boolean(
                ownerId && systemUser?.id && ownerId !== systemUser.id,
              );
              const Icon = saved
                ? Sparkles
                : p.privacy === "PUBLIC"
                  ? Globe
                  : p.privacy === "SHARE_BY_LINK"
                    ? Link2
                    : Lock;
              const label = saved
                ? `Saved · ${p.ownerName || "Creator"}`
                : `${p.privacy === "PUBLIC" ? "Public" : p.privacy === "SHARE_BY_LINK" ? "Shared by link" : "Private"} · ${p.totalSongs ?? 0} songs`;
              return (
                <Tile
                  key={p.id}
                  href={`/my-playlists/${p.id}`}
                  art={
                    <PlaylistThumbnail
                      playlist={p}
                      size={240}
                      className="!w-full !h-full !min-w-0 !min-h-0 !rounded-none"
                    />
                  }
                  title={p.name}
                  subtitle={
                    <>
                      <Icon size={11} className="shrink-0" /> {label}
                    </>
                  }
                />
              );
            })}

          {showArtists &&
            artists.map((a: Artist) => {
              const img = getImageUrl(a.coverImageKey, {
                width: 300,
                height: 300,
                focus: "face",
                aspectRatio: "1-1",
              });
              return (
                <Tile
                  key={a.id}
                  href={`/artists/${a.id}`}
                  art={
                    <span className="block h-full w-full rounded-full overflow-hidden bg-zinc-800">
                      {img ? (
                        <img
                          src={img}
                          alt=""
                          className="w-full h-full object-cover"
                          loading="lazy"
                        />
                      ) : null}
                    </span>
                  }
                  title={a.name}
                  subtitle="Artist · following"
                />
              );
            })}

          {showPlaylists && (
            <button
              type="button"
              onClick={handleCreate}
              disabled={createPlaylist.isPending}
              className="flex flex-col gap-2.5 p-3 rounded-2xl bg-card hover:bg-muted transition-colors text-left disabled:opacity-60"
            >
              <span className="aspect-square w-full rounded-xl border-[1.5px] border-dashed border-border-strong flex flex-col items-center justify-center gap-2 text-zinc-400">
                <Plus size={30} />
                <span className="text-sm">New playlist</span>
              </span>
              <span>
                <span className="block text-[15px] font-semibold text-white">
                  {createPlaylist.isPending ? "Creating…" : "Create playlist"}
                </span>
                <span className="block text-[13px] text-zinc-500">
                  Private by default
                </span>
              </span>
            </button>
          )}
        </div>
      )}

      {showArtists &&
        !loading &&
        artists.length === 0 &&
        filter === "artists" && (
          <p className="text-sm text-zinc-500">
            You don&apos;t follow any artists yet. Follow one from their page.
          </p>
        )}
    </div>
  );
}
