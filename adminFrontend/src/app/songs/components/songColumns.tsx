/** Songs table ke columns (design/admin/02-songs). */
"use client";

import type { ColumnDef } from "@tanstack/react-table";
import { BarChart3, Edit2, ListPlus, Star, Trash2 } from "lucide-react";
import Link from "next/link";
import { formatDuration } from "@/components/catalog/SongCells";
import { selectionColumn } from "@/components/data-table/columns";
import { SongCell, Tag } from "@/components/studio/kit";
import { RowMenu } from "@/components/studio/RowMenu";
import { getImageUrl } from "@/lib/image-utils";
import type { Song } from "../types";

/** SongRowActions ka shape. */
export interface SongRowActions {
  /** Jo action role ko allowed nahi uska handler nahi milta. */
  onToggleFeatured?: (song: Song) => void;
  onEdit?: (song: Song) => void;
  onDelete?: (song: Song) => void;
  onAddToPlaylist?: (song: Song) => void;
  busyId?: string | null;
}

/** Songs table ke columns. */
export function songColumns(
  actions: SongRowActions,
  selectable: boolean,
): ColumnDef<Song>[] {
  const cols: ColumnDef<Song>[] = [
    {
      id: "title",
      accessorFn: (s) => s.title,
      header: "Song",
      meta: { label: "Song", csv: (s) => `${s.title} — ${s.artistName}` },
      cell: ({ row }) => (
        <Link href={`/songs/${row.original.id}`} title="Open analytics">
          <SongCell
            size={56}
            cover={getImageUrl(row.original.imageKey, {
              width: 112,
              height: 112,
            })}
            title={row.original.title}
            subtitle={row.original.artistName}
          />
        </Link>
      ),
    },
    {
      id: "artistName",
      accessorFn: (s) => s.artistName,
      header: "Artist",
    },
    {
      id: "album",
      accessorFn: (s) => s.album ?? "",
      header: "Album",
      meta: { cellClassName: "text-[15px] text-zinc-300 truncate max-w-56" },
      cell: ({ getValue }) =>
        getValue<string>() || <span className="text-zinc-600">—</span>,
    },
    {
      id: "genre",
      accessorFn: (s) => s.genre ?? "",
      header: "Genre",
      enableSorting: false,
      cell: ({ getValue }) =>
        getValue<string>() ? (
          <Tag>{getValue<string>()}</Tag>
        ) : (
          <span className="text-zinc-600">—</span>
        ),
    },
    {
      id: "language",
      accessorFn: (s) => s.language ?? "",
      header: "Language",
    },
    {
      id: "country",
      accessorFn: (s) => s.country || "India",
      header: "Country",
    },
    {
      id: "duration",
      accessorFn: (s) => s.duration ?? 0,
      header: "Time",
      meta: {
        cellClassName: "font-mono text-xs text-zinc-300 tabular-nums",
        csv: (s) => formatDuration(s.duration),
      },
      cell: ({ row }) => formatDuration(row.original.duration),
    },
    {
      id: "totalStreams",
      accessorFn: (s) => s.totalStreams ?? 0,
      header: "Streams",
      meta: {
        cellClassName:
          "font-mono text-sm font-semibold text-white tabular-nums",
      },
      cell: ({ getValue }) => getValue<number>().toLocaleString("en-IN"),
    },
    {
      id: "canvas",
      accessorFn: (s) => (s.videoKey ? "Ready" : "None"),
      header: "Canvas",
      enableSorting: false,
      cell: ({ getValue }) => {
        const ready = getValue<string>() === "Ready";
        return (
          <span className="inline-flex items-center gap-2 text-sm text-zinc-300">
            <span
              className={`w-2 h-2 rounded-full ${ready ? "bg-success" : "bg-zinc-500"}`}
            />
            {getValue<string>()}
          </span>
        );
      },
    },
    {
      id: "status",
      accessorFn: (s) => s.status || "ACTIVE",
      header: "Status",
      cell: ({ getValue }) => {
        const st = getValue<string>();
        return st === "ACTIVE" ? (
          <Tag tone="live" dot>
            Live
          </Tag>
        ) : (
          <Tag tone={st === "BLOCKED" ? "bad" : "default"} dot>
            {st.charAt(0) + st.slice(1).toLowerCase()}
          </Tag>
        );
      },
    },
    {
      id: "createdAt",
      accessorFn: (s) => s.createdAt ?? "",
      header: "Added",
      cell: ({ getValue }) => {
        const v = getValue<string>();
        return (
          <span className="font-mono text-xs text-zinc-500">
            {v ? new Date(v).toLocaleDateString("en-GB") : "—"}
          </span>
        );
      },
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
        const song = row.original;
        const busy = actions.busyId === song.id;
        const icon = "w-4 h-4";
        return (
          <RowMenu
            label={`Actions for ${song.title}`}
            items={[
              {
                label: "Analytics",
                href: `/songs/${song.id}`,
                icon: <BarChart3 className={icon} />,
              },
              actions.onEdit && {
                label: "Edit details",
                icon: <Edit2 className={icon} />,
                onClick: () => actions.onEdit?.(song),
              },
              actions.onAddToPlaylist && {
                label: "Add to playlist",
                icon: <ListPlus className={icon} />,
                onClick: () => actions.onAddToPlaylist?.(song),
              },
              actions.onToggleFeatured && {
                label: song.isFeatured ? "Remove from featured" : "Feature",
                icon: <Star className={icon} />,
                disabled: busy,
                onClick: () => actions.onToggleFeatured?.(song),
              },
              actions.onDelete && {
                label: "Delete",
                icon: <Trash2 className={icon} />,
                danger: true,
                disabled: busy,
                onClick: () => actions.onDelete?.(song),
              },
            ]}
          />
        );
      },
    },
  ];
  return selectable ? [selectionColumn<Song>(), ...cols] : cols;
}

/** Column menu se on karne tak chhupa; title cell me artist pehle se hai. */
export const SONG_DEFAULT_HIDDEN = [
  "artistName",
  "language",
  "country",
  "status",
  "createdAt",
];
