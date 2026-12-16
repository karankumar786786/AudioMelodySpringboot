/** Playlists Studio (design/admin/05-playlists): table + chuni playlist ka teaser panel. */
"use client";

import { AlertTriangle, Edit2, Plus, Trash2 } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { formatDuration } from "@/components/catalog/SongCells";
import { useServerTable } from "@/components/data-table/useServerTable";
import { useConfirm } from "@/components/feedback/ConfirmProvider";
import { useToast } from "@/components/feedback/ToastProvider";
import {
  ColLabel,
  Cover,
  num,
  PageHeader,
  Pager,
  PageShell,
  Panel,
  PrimaryButton,
  shortDate,
  Tag,
} from "@/components/studio/kit";
import { RowMenu } from "@/components/studio/RowMenu";
import { getImageUrl, getVideoUrl } from "@/lib/image-utils";
import { usePermissions } from "@/lib/permissions";
import {
  useDeletePlaylist,
  usePlaylistSongs,
  usePlaylists,
  useUpdatePlaylist,
} from "@/lib/queries/playlists";
import { CreatePlaylistModal } from "./components/CreatePlaylistModal";
import type { Playlist } from "./types";

/** Right panel: teaser video + tracks. */
function TeaserPanel({ playlist }: { playlist: Playlist }) {
  const toast = useToast();
  const { can } = usePermissions();
  const songs = usePlaylistSongs(playlist.id).data ?? [];
  const update = useUpdatePlaylist(playlist.id);
  // Video ki lambai aur size browser se (API me nahi hai)
  const [meta, setMeta] = useState<{ d: number; w: number; h: number } | null>(
    null,
  );

  return (
    <Panel className="w-full max-w-xl xl:max-w-none xl:w-[400px] shrink-0 flex flex-col gap-4 xl:self-stretch">
      <h2 className="text-[19px] font-semibold truncate">
        {playlist.name} · {playlist.videoKey ? "teaser" : "tracks"}
      </h2>
      {playlist.videoKey ? (
        <>
          <video
            key={playlist.videoKey}
            src={getVideoUrl(playlist.videoKey)}
            autoPlay
            muted
            loop
            playsInline
            onLoadedMetadata={(e) =>
              setMeta({
                d: e.currentTarget.duration,
                w: e.currentTarget.videoWidth,
                h: e.currentTarget.videoHeight,
              })
            }
            className="w-full aspect-video rounded-xl object-cover bg-black"
          />
          <div className="flex items-center gap-2">
            {meta ? (
              <>
                <Tag>{formatDuration(Math.round(meta.d))} loop</Tag>
                <Tag>
                  {meta.w}×{meta.h}
                </Tag>
              </>
            ) : null}
            <div className="flex-1" />
            {can("playlist.edit") ? (
              <button
                type="button"
                disabled={update.isPending}
                onClick={() =>
                  update.mutate(
                    { videoKey: null },
                    {
                      onSuccess: () => toast("Teaser video removed"),
                      onError: () => toast("Could not remove video", "error"),
                    },
                  )
                }
                className="text-[15px] text-danger hover:underline disabled:opacity-50 cursor-pointer"
              >
                {update.isPending ? "Removing…" : "Remove video"}
              </button>
            ) : null}
          </div>
        </>
      ) : (
        <Link
          href={`/playlists/${playlist.id}`}
          className="w-full aspect-video rounded-xl border border-dashed border-white/16 flex items-center justify-center text-sm text-zinc-500 hover:text-zinc-300"
        >
          No teaser video · attach one
        </Link>
      )}
      <div className="border-t border-white/8 pt-4 flex flex-col gap-3 min-h-0">
        <ColLabel>Tracks</ColLabel>
        {songs.length === 0 ? (
          <p className="text-sm text-zinc-500">
            No songs in this playlist yet.
          </p>
        ) : (
          songs.slice(0, 8).map((s) => (
            <div key={s.id} className="flex items-center gap-3">
              <Cover
                src={getImageUrl(s.imageKey, { width: 80, height: 80 })}
                size={44}
                rounded={6}
              />
              <span className="flex-1 text-[15px] truncate">{s.title}</span>
              <span className="font-mono text-xs text-zinc-400">
                {formatDuration(s.duration)}
              </span>
            </div>
          ))
        )}
        {songs.length > 8 ? (
          <Link
            href={`/playlists/${playlist.id}`}
            className="text-sm text-zinc-400 hover:text-white"
          >
            +{songs.length - 8} more
          </Link>
        ) : null}
      </div>
    </Panel>
  );
}

/** PlaylistsPage component. */
export default function PlaylistsPage() {
  const { can } = usePermissions();
  const confirm = useConfirm();
  const table = useServerTable({
    initialFilters: { status: "ACTIVE" },
    initialPageSize: 10,
  });
  const { pagination } = table;
  const query = usePlaylists({
    page: pagination.pageIndex,
    size: pagination.pageSize,
    search: table.debouncedSearch,
    status: table.filters.status,
  });
  const rows = query.data?.rows ?? [];
  const total = query.data?.total ?? 0;
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const deletePlaylist = useDeletePlaylist();

  // Default: pehli teaser wali playlist, warna pehli
  const selected =
    rows.find((p) => p.id === selectedId) ??
    rows.find((p) => p.videoKey) ??
    rows[0];
  const empty = rows.filter((p) => !p.totalSongs).length;
  const withTeaser = rows.filter((p) => p.videoKey).length;

  /** Delete (confirm ke baad). */
  const handleDelete = async (p: Playlist) => {
    const ok = await confirm({
      title: `Delete playlist "${p.name}"?`,
      description: "The playlist and its cover and teaser media are removed.",
      confirmLabel: "Delete playlist",
      destructive: true,
      typeToConfirm: p.name,
    });
    if (ok) deletePlaylist.mutate(p);
  };

  return (
    <PageShell>
      <PageHeader
        title="Playlists Studio"
        subtitle={`${num(total)} system playlists · ${num(empty)} ${empty === 1 ? "is" : "are"} empty · ${num(withTeaser)} ${withTeaser === 1 ? "has a teaser video" : "have a teaser video"}`}
        search={{
          placeholder: "Search playlists…",
          value: table.search,
          onChange: table.setSearch,
        }}
        action={
          can("playlist.create") ? (
            <PrimaryButton
              onClick={() => setIsCreateOpen(true)}
              icon={<Plus className="w-[18px] h-[18px]" />}
            >
              New playlist
            </PrimaryButton>
          ) : null
        }
      />

      {/* Chhoti screen pe teaser panel table ke neeche, taaki table apne card se bahar na jaaye */}
      <div className="flex flex-col xl:flex-row gap-4 items-stretch xl:items-start flex-1 min-h-[560px]">
        <div className="flex-1 min-w-0 xl:self-stretch bg-card border border-white/8 rounded-[14px] px-5 pb-4 flex flex-col">
          {/* table-fixed: naam wala column bacha hua space leta hai aur lamba naam "…" ho jaata hai */}
          <table className="w-full table-fixed text-left text-sm">
            <thead className="border-b border-white/8 text-zinc-500 uppercase text-xs tracking-[0.02em]">
              <tr>
                <th className="pt-5 pb-3 font-medium">Playlist</th>
                <th className="pt-5 pb-3 px-3 font-medium w-28 hidden 2xl:table-cell">
                  Status
                </th>
                <th className="pt-5 pb-3 px-3 font-medium w-16">Songs</th>
                <th className="pt-5 pb-3 px-3 font-medium w-40">Assets</th>
                <th className="pt-5 pb-3 px-3 font-medium w-24">Streams</th>
                <th className="pt-5 pb-3 px-3 font-medium w-24 hidden 2xl:table-cell">
                  Created
                </th>
                <th className="pt-5 pb-3 w-12" />
              </tr>
            </thead>
            <tbody className="divide-y divide-white/8">
              {query.isPending ? (
                <tr>
                  <td colSpan={7} className="py-16 text-center text-zinc-500">
                    Loading…
                  </td>
                </tr>
              ) : rows.length === 0 ? (
                <tr>
                  <td colSpan={7} className="py-16 text-center text-zinc-500">
                    No playlists found.
                  </td>
                </tr>
              ) : (
                rows.map((p) => (
                  <tr
                    key={p.id}
                    onClick={() => setSelectedId(p.id)}
                    className={`cursor-pointer transition-colors ${selected?.id === p.id ? "bg-white/4" : "hover:bg-white/2"}`}
                  >
                    <td className="py-3 pr-4">
                      <div className="flex items-center gap-3.5 min-w-0">
                        <Cover
                          src={getImageUrl(p.coverImageKey, {
                            width: 128,
                            height: 128,
                          })}
                          size={64}
                        />
                        <div className="min-w-0 flex-1">
                          <Link
                            href={`/playlists/${p.id}`}
                            onClick={(e) => e.stopPropagation()}
                            className="block text-[15px] text-foreground truncate hover:underline"
                          >
                            {p.name}
                          </Link>
                          <span className="block font-mono text-xs text-zinc-500 truncate">
                            {p.description || "—"}
                          </span>
                          {/* Status column sirf 2xl pe; usse chhoti screen pe Blocked yahin dikhao */}
                          {p.status === "BLOCKED" ? (
                            <span className="2xl:hidden mt-1 inline-block">
                              <Tag tone="bad" dot>
                                Blocked
                              </Tag>
                            </span>
                          ) : null}
                        </div>
                      </div>
                    </td>
                    <td className="py-3 px-3 hidden 2xl:table-cell">
                      <Tag tone={p.status === "BLOCKED" ? "bad" : "live"} dot>
                        {p.status === "BLOCKED" ? "Blocked" : "Active"}
                      </Tag>
                    </td>
                    <td className="py-3 px-3 font-mono text-sm">
                      {p.totalSongs ? (
                        num(p.totalSongs)
                      ) : (
                        <span className="inline-flex items-center gap-1.5 text-warning">
                          0 <AlertTriangle className="w-3.5 h-3.5" />
                        </span>
                      )}
                    </td>
                    <td className="py-3 px-3">
                      <div className="flex flex-wrap gap-1.5">
                        {p.coverImageKey ? <Tag>Cover</Tag> : null}
                        {p.videoKey ? <Tag tone="live">Teaser</Tag> : null}
                      </div>
                    </td>
                    <td className="py-3 px-3 font-mono text-sm text-foreground">
                      {num(p.streams ?? 0)}
                    </td>
                    <td className="py-3 px-3 font-mono text-xs text-zinc-500 whitespace-nowrap hidden 2xl:table-cell">
                      {shortDate(p.createdAt)}
                    </td>
                    <td className="py-3 text-right">
                      <RowMenu
                        label={`Actions for ${p.name}`}
                        items={[
                          {
                            label: "Edit playlist",
                            href: `/playlists/${p.id}`,
                            icon: <Edit2 className="w-4 h-4" />,
                          },
                          can("playlist.delete") && {
                            label: "Delete playlist",
                            icon: <Trash2 className="w-4 h-4" />,
                            danger: true,
                            onClick: () => handleDelete(p),
                          },
                        ]}
                      />
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
          <div className="flex-1" />
          {total > pagination.pageSize ? (
            <Pager
              page={pagination.pageIndex + 1}
              totalPages={Math.ceil(total / pagination.pageSize)}
              total={total}
              pageSize={pagination.pageSize}
              onPage={(pg) =>
                table.setPagination({ ...pagination, pageIndex: pg - 1 })
              }
            />
          ) : null}
        </div>

        {selected ? <TeaserPanel playlist={selected} /> : null}
      </div>

      <CreatePlaylistModal
        isOpen={isCreateOpen}
        onClose={() => setIsCreateOpen(false)}
      />
    </PageShell>
  );
}
