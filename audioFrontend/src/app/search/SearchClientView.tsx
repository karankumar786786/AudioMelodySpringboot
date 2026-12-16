/** Search page (browser side): top result, gaane, artists, playlists - ya bina query ke genres. */
"use client";

import { Search, X } from "lucide-react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useMemo, useState } from "react";
import { TrackRow } from "@/components/TrackRow";
import { useUnifiedSearch } from "@/hooks/queries";
import type { Artist, Playlist, Song, UserPlaylist } from "@/lib/api";
import { getImageUrl } from "@/lib/image-utils";

type Tab = "all" | "songs" | "artists" | "playlists";

const TABS: { key: Tab; label: string }[] = [
  { key: "all", label: "All" },
  { key: "songs", label: "Songs" },
  { key: "artists", label: "Artists" },
  { key: "playlists", label: "Playlists" },
];

/** Bina query ke genres - saade rang, bina images (design: Browse by genre). */
const GENRES: { label: string; query: string; color: string }[] = [
  { label: "Bollywood", query: "Bollywood", color: "#3D5A8A" },
  { label: "Romantic", query: "Romantic", color: "#7A3552" },
  { label: "Indian Pop", query: "Indian Pop", color: "#6B5530" },
  { label: "Pop & Hip-Hop", query: "Hip-Hop", color: "#2E6E57" },
  { label: "Punjabi", query: "Punjabi", color: "#8A4B2E" },
  { label: "Indian Classical", query: "Indian Classical", color: "#4B3F86" },
  { label: "Indie", query: "Indie", color: "#2F5F73" },
  { label: "Electronic", query: "Electronic", color: "#5B3A6E" },
];

/** Gol artist tile. */
function ArtistTile({ artist }: { artist: Artist }) {
  const img = getImageUrl(artist.coverImageKey, {
    width: 240,
    height: 240,
    focus: "face",
    aspectRatio: "1-1",
  });
  return (
    <Link
      href={`/artists/${artist.id}`}
      className="group flex flex-col items-center gap-2.5 p-3 rounded-2xl hover:bg-muted transition-colors"
    >
      <span className="w-28 h-28 rounded-full overflow-hidden bg-zinc-800 shadow-lg">
        {img ? (
          <img
            src={img}
            alt=""
            className="w-full h-full object-cover"
            loading="lazy"
          />
        ) : null}
      </span>
      <span className="text-sm font-semibold text-white text-center truncate max-w-full">
        {artist.name}
      </span>
      <span className="text-xs text-zinc-500">Artist</span>
    </Link>
  );
}

/** Chaukor playlist tile (system ya user playlist). */
function PlaylistTile({
  playlist,
  isUser,
}: {
  playlist: Playlist | UserPlaylist;
  isUser: boolean;
}) {
  const img = getImageUrl(playlist.coverImageKey, {
    width: 300,
    height: 300,
    aspectRatio: "1-1",
  });
  return (
    <Link
      href={
        isUser ? `/my-playlists/${playlist.id}` : `/playlists/${playlist.id}`
      }
      className="group flex flex-col gap-2 p-2.5 rounded-2xl hover:bg-muted transition-colors"
    >
      <span className="aspect-square rounded-xl overflow-hidden bg-zinc-800">
        {img ? (
          <img
            src={img}
            alt=""
            className="w-full h-full object-cover"
            loading="lazy"
          />
        ) : null}
      </span>
      <span className="text-sm font-semibold text-white truncate">
        {playlist.name}
      </span>
      <span className="text-xs text-zinc-500 truncate">
        {isUser ? "Playlist" : "One Melody"} · {playlist.totalSongs ?? 0} songs
      </span>
    </Link>
  );
}

/** Top result card: artist mila to artist, warna pehla gaana. */
function TopResult({ artist, song }: { artist?: Artist; song?: Song }) {
  if (artist) {
    const img = getImageUrl(artist.coverImageKey, {
      width: 240,
      height: 240,
      focus: "face",
      aspectRatio: "1-1",
    });
    return (
      <Link
        href={`/artists/${artist.id}`}
        className="block h-full p-5 rounded-2xl bg-muted hover:bg-secondary transition-colors"
      >
        <span className="block w-24 h-24 rounded-full overflow-hidden bg-zinc-700 mb-4 shadow-lg">
          {img ? (
            <img src={img} alt="" className="w-full h-full object-cover" />
          ) : null}
        </span>
        <span className="block text-3xl font-bold text-white tracking-tight truncate">
          {artist.name}
        </span>
        <span className="mt-3 inline-flex items-center gap-2 text-sm text-zinc-400">
          <span className="px-2.5 py-1 rounded-full bg-white/10 text-white text-xs font-semibold">
            Artist
          </span>
          {typeof artist.followersCount === "number" &&
            `${artist.followersCount.toLocaleString("en-IN")} followers`}
        </span>
      </Link>
    );
  }
  if (song) {
    const img = getImageUrl(song.imageKey, {
      width: 240,
      height: 240,
      aspectRatio: "1-1",
    });
    return (
      <div className="h-full p-5 rounded-2xl bg-muted">
        <span className="block w-24 h-24 rounded-xl overflow-hidden bg-zinc-700 mb-4 shadow-lg">
          {img ? (
            <img src={img} alt="" className="w-full h-full object-cover" />
          ) : null}
        </span>
        <span className="block text-3xl font-bold text-white tracking-tight truncate">
          {song.title}
        </span>
        <span className="mt-3 inline-flex items-center gap-2 text-sm text-zinc-400">
          <span className="px-2.5 py-1 rounded-full bg-white/10 text-white text-xs font-semibold">
            Song
          </span>
          {song.artistName}
        </span>
      </div>
    );
  }
  return null;
}

/** SearchClientView component (kaam upar file header me). */
export function SearchClientView() {
  const router = useRouter();
  const params = useSearchParams();
  const q = (params.get("q") || "").trim();
  const [input, setInput] = useState(q);
  const [tab, setTab] = useState<Tab>("all");

  // URL badle (navbar se search) to input bhi badlo
  useEffect(() => {
    setInput(q);
    setTab("all");
  }, [q]);

  const { data, isLoading, isError } = useUnifiedSearch(q, {
    enabled: q.length > 0,
  });
  const result = (data as any)?.data || {};
  const songs: Song[] = result.songs || [];
  const artists: Artist[] = result.artists || [];
  const playlists: Playlist[] = result.playlists || [];
  const userPlaylists: UserPlaylist[] = result.userPlaylists || [];
  const hasAny =
    songs.length + artists.length + playlists.length + userPlaylists.length > 0;

  const topArtist = useMemo(
    () =>
      artists.find((a) => a.name?.toLowerCase().includes(q.toLowerCase())) ||
      artists[0],
    [artists, q],
  );

  const submit = (value: string) => {
    const v = value.trim();
    router.push(v ? `/search?q=${encodeURIComponent(v)}` : "/search");
  };

  return (
    <div className="px-4 sm:px-6 md:px-8 xl:px-10 pb-28 pt-(--app-content-pt,5rem) space-y-7">
      {/* Search box */}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submit(input);
        }}
        className="flex items-center gap-3 max-w-xl h-12 px-4 rounded-full bg-muted border border-border-strong focus-within:border-white/60 transition-colors"
      >
        <Search size={18} className="text-zinc-400 shrink-0" />
        <input
          value={input}
          onChange={(e) => setInput(e.target.value)}
          placeholder="Songs, artists, playlists…"
          className="flex-1 bg-transparent outline-none text-[15px] text-white placeholder:text-zinc-500"
          aria-label="Search"
        />
        {input && (
          <button
            type="button"
            onClick={() => submit("")}
            aria-label="Clear search"
            className="text-zinc-400 hover:text-white"
          >
            <X size={18} />
          </button>
        )}
      </form>

      {!q ? (
        <section className="space-y-4">
          <h2 className="text-xl font-bold text-white tracking-tight">
            Browse by genre
          </h2>
          <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-4">
            {GENRES.map((g) => (
              <Link
                key={g.label}
                href={`/search?q=${encodeURIComponent(g.query)}`}
                style={{ backgroundColor: g.color }}
                className="h-28 rounded-2xl p-4 flex items-start text-lg font-bold text-white hover:brightness-110 transition"
              >
                {g.label}
              </Link>
            ))}
          </div>
        </section>
      ) : (
        <>
          {/* Tabs */}
          <div className="flex items-center gap-2">
            {TABS.map((t) => (
              <button
                key={t.key}
                type="button"
                onClick={() => setTab(t.key)}
                className={`px-4 py-1.5 rounded-full text-sm font-semibold transition-colors ${
                  tab === t.key
                    ? "bg-white text-background"
                    : "bg-muted text-white hover:bg-secondary"
                }`}
              >
                {t.label}
              </button>
            ))}
          </div>

          {isLoading ? (
            <div className="space-y-3">
              {[0, 1, 2, 3, 4].map((i) => (
                <div
                  key={i}
                  className="h-14 rounded-xl bg-zinc-900 animate-pulse"
                />
              ))}
            </div>
          ) : isError ? (
            <p className="text-sm text-zinc-400">
              Search is not available right now. Try again in a moment.
            </p>
          ) : !hasAny ? (
            <div className="py-16 text-center">
              <p className="text-lg font-semibold text-white">
                No results for “{q}”
              </p>
              <p className="text-sm text-zinc-500 mt-1">
                Check the spelling or try another song, artist or playlist.
              </p>
            </div>
          ) : (
            <div className="space-y-9">
              {tab === "all" && (topArtist || songs[0]) && (
                <div className="grid grid-cols-1 lg:grid-cols-[minmax(0,320px)_1fr] gap-6">
                  <section className="space-y-3">
                    <h2 className="text-xl font-bold text-white tracking-tight">
                      Top result
                    </h2>
                    <TopResult
                      artist={topArtist}
                      song={topArtist ? undefined : songs[0]}
                    />
                  </section>
                  {songs.length > 0 && (
                    <section className="space-y-3 min-w-0">
                      <h2 className="text-xl font-bold text-white tracking-tight">
                        Songs
                      </h2>
                      <div className="space-y-0.5">
                        {songs.slice(0, 4).map((s) => (
                          <TrackRow key={s.id} song={s} showDetail={false} />
                        ))}
                      </div>
                    </section>
                  )}
                </div>
              )}

              {tab === "songs" && (
                <section className="space-y-0.5">
                  {songs.map((s, i) => (
                    <TrackRow key={s.id} song={s} index={i + 1} />
                  ))}
                </section>
              )}

              {(tab === "all" || tab === "artists") && artists.length > 0 && (
                <section className="space-y-3">
                  <h2 className="text-xl font-bold text-white tracking-tight">
                    Artists
                  </h2>
                  <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5 gap-2">
                    {(tab === "all" ? artists.slice(0, 5) : artists).map(
                      (a) => (
                        <ArtistTile key={a.id} artist={a} />
                      ),
                    )}
                  </div>
                </section>
              )}

              {(tab === "all" || tab === "playlists") &&
                playlists.length + userPlaylists.length > 0 && (
                  <section className="space-y-3">
                    <h2 className="text-xl font-bold text-white tracking-tight">
                      Playlists
                    </h2>
                    <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5 gap-2">
                      {playlists.map((p) => (
                        <PlaylistTile
                          key={`p-${p.id}`}
                          playlist={p}
                          isUser={false}
                        />
                      ))}
                      {userPlaylists.map((p) => (
                        <PlaylistTile key={`u-${p.id}`} playlist={p} isUser />
                      ))}
                    </div>
                  </section>
                )}
            </div>
          )}
        </>
      )}
    </div>
  );
}
