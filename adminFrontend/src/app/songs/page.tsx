/** Songs (design/admin/02-songs): header, genre chips, table; upload / edit modals. */
"use client";

import { Upload } from "lucide-react";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import { AddToPlaylistModal } from "@/components/AddToPlaylistModal";
import { DataTable } from "@/components/data-table/DataTable";
import { useServerTable } from "@/components/data-table/useServerTable";
import { EditSongModal } from "@/components/edit-song/EditSongModal";
import type { SongData } from "@/components/edit-song/types";
import { useConfirm } from "@/components/feedback/ConfirmProvider";
import { useToast } from "@/components/feedback/ToastProvider";
import {
  Chip,
  num,
  PageHeader,
  PageShell,
  PrimaryButton,
  SelectPill,
} from "@/components/studio/kit";
import { usePermissions } from "@/lib/permissions";
import { useDashboardStats } from "@/lib/queries/dashboard";
import {
  type SongPreset,
  useBulkDeleteSongs,
  useDeleteSong,
  useMergeSong,
  useSong,
  useSongGenres,
  useSongs,
  useSyncMetadata,
  useToggleFeatured,
} from "@/lib/queries/songs";
import { BulkActionsBar } from "./components/BulkActionsBar";
import { CreateSongModal } from "./components/CreateSongModal";
import { SONG_DEFAULT_HIDDEN, songColumns } from "./components/songColumns";
import type { Song } from "./types";

/** SongsContent component (kaam upar file header me). */
function SongsContent() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const editId = searchParams.get("edit");
  const isNewQuery = searchParams.get("new") === "true";

  const { can } = usePermissions();
  const confirm = useConfirm();
  const toast = useToast();

  const table = useServerTable({
    initialFilters: { genre: "ALL", preset: "ALL" as SongPreset },
    initialSearch: searchParams.get("q") ?? "",
    initialPageSize: 10,
  });
  const { pagination, filters, rowSelection, setRowSelection } = table;
  const songsQuery = useSongs({
    page: pagination.pageIndex,
    size: pagination.pageSize,
    search: table.debouncedSearch,
    genre: filters.genre,
    preset: filters.preset,
    sort: "streams",
  });
  // "All genres · 324" ke liye bina filter wali ginti, aur chips ke genres
  const allQuery = useSongs({
    page: 0,
    size: 1,
    search: "",
    genre: "ALL",
    preset: "ALL",
  });
  const genres = useSongGenres(4).data ?? [];
  const { data: stats } = useDashboardStats();
  const rows = songsQuery.data?.rows ?? [];
  const total = songsQuery.data?.total ?? 0;

  const [isCreateOpen, setIsCreateOpen] = useState(isNewQuery);
  const [editingSong, setEditingSong] = useState<SongData | null>(null);
  const [playlistTarget, setPlaylistTarget] = useState<Song | null>(null);

  // `?edit=<id>` editor kholta hai - load hue page se ya gaana la ke.
  const editFromList = editId ? rows.find((s) => s.id === editId) : undefined;
  const editFetch = useSong(editId && !editFromList ? editId : null);
  const editTarget: SongData | null =
    editingSong ??
    (editId
      ? (((editFromList ?? editFetch.data) as SongData | undefined) ?? null)
      : null);

  const toggleFeatured = useToggleFeatured();
  const deleteSong = useDeleteSong();
  const bulkDelete = useBulkDeleteSongs();
  const syncMetadata = useSyncMetadata();
  const mergeSong = useMergeSong();

  const selectedIds = Object.keys(rowSelection).filter(
    (id) => rowSelection[id],
  );

  /** Hatao. */
  const handleDelete = async (song: Song) => {
    const ok = await confirm({
      title: `Delete "${song.title}"?`,
      description:
        "This starts a cascade purge across S3, the CDN, search and recommendations.",
      confirmLabel: "Delete track",
      destructive: true,
      typeToConfirm: song.title,
    });
    if (!ok) return;
    setRowSelection((prev) => {
      const next = { ...prev };
      delete next[song.id];
      return next;
    });
    deleteSong.mutate(song);
  };

  /** Chune gaane delete (confirm ke baad). */
  const handleBulkDelete = async () => {
    const count = selectedIds.length;
    const phrase = `delete ${count} tracks`;
    const ok = await confirm({
      title: `Delete ${count} selected tracks?`,
      description:
        "Each track starts a cascade purge across S3, the CDN, search and recommendations.",
      confirmLabel: "Delete tracks",
      destructive: true,
      typeToConfirm: phrase,
    });
    if (!ok) return;
    bulkDelete.mutate(selectedIds, { onSuccess: () => setRowSelection({}) });
  };

  /** Reindex / sync chalao (kaunsa - "what"). */
  const handleSync = (what: string) => () => {
    toast(`Triggering ${what} sync...`, "info");
    syncMetadata.mutate(undefined, {
      onSuccess: () => {
        toast(`${what} synced successfully`);
        setRowSelection({});
      },
      onError: (err) => toast(err.message, "error"),
    });
  };

  const actions = {
    onToggleFeatured: can("song.feature")
      ? (song: Song) =>
          toggleFeatured.mutate({ song, featured: !song.isFeatured })
      : undefined,
    onEdit: can("song.edit")
      ? (song: Song) => setEditingSong(song as SongData)
      : undefined,
    onDelete: can("song.delete") ? handleDelete : undefined,
    onAddToPlaylist: can("playlist.edit")
      ? (song: Song) => setPlaylistTarget(song)
      : undefined,
    busyId: toggleFeatured.isPending
      ? toggleFeatured.variables?.song.id
      : deleteSong.isPending
        ? deleteSong.variables?.id
        : null,
  };

  const selectable = can("song.delete") || can("system.syncMetadata");
  const columns = songColumns(actions, selectable);

  /** Edit band aur URL se ?edit hatao. */
  const closeEdit = () => {
    setEditingSong(null);
    if (editId) router.replace("/songs");
  };

  return (
    <PageShell>
      <PageHeader
        title="Songs"
        subtitle={`${num(allQuery.data?.total)} songs · ${num(stats?.totalStreams ?? 0)} total streams · sorted by plays`}
        search={{
          placeholder: "Search title, artist, album…",
          value: table.search,
          onChange: table.setSearch,
        }}
        action={
          can("song.create") ? (
            <PrimaryButton
              onClick={() => setIsCreateOpen(true)}
              icon={<Upload className="w-[18px] h-[18px]" />}
            >
              Upload song
            </PrimaryButton>
          ) : null
        }
      />

      <DataTable<Song>
        columns={columns}
        data={rows}
        getRowId={(s) => s.id}
        rowCount={total}
        pagination={pagination}
        onPaginationChange={table.setPagination}
        loading={songsQuery.isPending}
        fetching={songsQuery.isFetching}
        error={songsQuery.error}
        onRetry={() => songsQuery.refetch()}
        enableRowSelection={selectable}
        rowSelection={rowSelection}
        onRowSelectionChange={setRowSelection}
        toolbar={
          <>
            <Chip
              active={filters.genre === "ALL" && filters.preset === "ALL"}
              onClick={() => {
                table.setFilter("genre", "ALL");
                table.setFilter("preset", "ALL");
              }}
            >
              All genres · {num(allQuery.data?.total)}
            </Chip>
            {genres.map((g) => (
              <Chip
                key={g.genre}
                active={filters.genre === g.genre}
                onClick={() =>
                  table.setFilter(
                    "genre",
                    filters.genre === g.genre ? "ALL" : g.genre,
                  )
                }
              >
                {g.genre} · {num(g.count)}
              </Chip>
            ))}
            <Chip
              active={filters.preset === "CANVAS"}
              onClick={() =>
                table.setFilter(
                  "preset",
                  filters.preset === "CANVAS" ? "ALL" : "CANVAS",
                )
              }
            >
              Has canvas
            </Chip>
            <Chip
              active={filters.preset === "FEATURED"}
              onClick={() =>
                table.setFilter(
                  "preset",
                  filters.preset === "FEATURED" ? "ALL" : "FEATURED",
                )
              }
            >
              Featured
            </Chip>
          </>
        }
        actions={
          <SelectPill<SongPreset>
            value={filters.preset}
            onChange={(p) => table.setFilter("preset", p)}
            options={[
              { value: "ALL", label: "More filters" },
              { value: "FULL_VIDEO", label: "Has full video" },
              { value: "LYRICS", label: "Has lyrics" },
              { value: "CANVAS", label: "Has canvas" },
              { value: "FEATURED", label: "Featured" },
            ]}
          />
        }
        exportFileName="songs"
        storageKey="songs-v2"
        defaultHiddenColumns={SONG_DEFAULT_HIDDEN}
        itemLabel="tracks"
      />

      <BulkActionsBar
        selectedCount={selectedIds.length}
        onClearSelection={() => setRowSelection({})}
        onBulkDelete={can("song.delete") ? handleBulkDelete : undefined}
        onBulkSyncAlgolia={
          can("system.syncMetadata") ? handleSync("Search index") : undefined
        }
        onBulkSyncRecombee={
          can("system.syncMetadata")
            ? handleSync("Recombee catalog")
            : undefined
        }
        isProcessing={bulkDelete.isPending || syncMetadata.isPending}
      />

      <AddToPlaylistModal
        song={playlistTarget}
        isOpen={Boolean(playlistTarget)}
        onClose={() => setPlaylistTarget(null)}
        onSuccess={(playlistName) =>
          toast(`Track added to playlist "${playlistName}"`)
        }
      />

      <CreateSongModal
        isOpen={isCreateOpen}
        onClose={() => {
          setIsCreateOpen(false);
          if (isNewQuery) router.replace("/songs");
        }}
      />

      <EditSongModal
        song={editTarget}
        isOpen={Boolean(editTarget)}
        onClose={closeEdit}
        onSuccess={(updated) => {
          mergeSong(updated);
          toast(`Track "${updated.title}" updated successfully`);
          closeEdit();
        }}
      />
    </PageShell>
  );
}

/** SongsPage component (kaam upar file header me). */
export default function SongsPage() {
  return (
    <Suspense
      fallback={
        <div className="p-8 text-center text-zinc-500 text-sm">
          Loading track manager...
        </div>
      }
    >
      <SongsContent />
    </Suspense>
  );
}
