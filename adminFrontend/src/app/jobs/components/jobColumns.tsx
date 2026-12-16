/** Jobs table ke columns. */
"use client";

import type { ColumnDef } from "@tanstack/react-table";
import { RotateCcw, Trash2, UploadCloud } from "lucide-react";
import { iconButton } from "@/components/catalog/SongCells";
import { JobStatusTag, JobSteps } from "@/components/studio/JobSteps";
import { SongCell, shortDate } from "@/components/studio/kit";
import type { DeleteJobProgress, JobProgress } from "@/lib/api";
import { getImageUrl } from "@/lib/image-utils";
import { formatMs, formatTime, getDeleteStageBadge } from "./jobHelpers";

/** JobRowActions ka shape. */
export interface JobRowActions {
  onRetry: (id: string) => void;
  onDelete: (id: string) => void;
  onRecover?: (job: JobProgress) => void;
  retryingId: string | null;
  deletingId: string | null;
}

/** StageCell component (kaam upar file header me). */
function StageCell({ badge }: { badge: { bg: string; label: string } }) {
  return (
    <span
      className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-[11px] font-semibold border ${badge.bg}`}
    >
      {badge.label}
    </span>
  );
}

/** Click row tak na jaaye (stopPropagation), phir fn. */
const stop = (fn: () => void) => (e: React.MouseEvent) => {
  e.stopPropagation();
  fn();
};

const created: ColumnDef<{ createdAt?: string | null }> = {
  id: "createdAt",
  accessorFn: (j) => j.createdAt ?? "",
  header: "Created At",
  meta: {
    cellClassName:
      "text-zinc-500 text-xs tabular-nums font-mono whitespace-nowrap",
    csv: (j) => formatTime(j.createdAt),
  },
  cell: ({ row }) => shortDate(row.original.createdAt, true),
};

/** Upload jobs table ke columns. */
export function ingestionColumns(a: JobRowActions): ColumnDef<JobProgress>[] {
  return [
    {
      id: "title",
      accessorFn: (j) => j.title,
      header: "Song / Target",
      meta: { label: "Song", csv: (j) => `${j.title} — ${j.artistName}` },
      cell: ({ row }) => (
        <SongCell
          cover={getImageUrl(row.original.imageKey, { width: 80, height: 80 })}
          title={row.original.title}
          subtitle={row.original.artistName}
        />
      ),
    },
    {
      id: "status",
      accessorFn: (j) => j.status,
      header: "Status",
      cell: ({ row }) => (
        <JobStatusTag status={row.original.status} completedLabel="Completed" />
      ),
    },
    {
      id: "currentStage",
      accessorFn: (j) => j.currentStage,
      header: "Current Stage",
      cell: ({ row }) => (
        <JobSteps job={row.original} caption="stage" width={200} />
      ),
    },
    {
      id: "transcodingDurationMs",
      accessorFn: (j) => j.transcodingDurationMs ?? 0,
      header: "Transcoding",
      meta: {
        cellClassName:
          "text-zinc-300 tabular-nums font-mono text-xs whitespace-nowrap",
        csv: (j) => formatMs(j.transcodingDurationMs),
      },
      cell: ({ row }) => formatMs(row.original.transcodingDurationMs),
    },
    {
      id: "totalDurationMs",
      accessorFn: (j) => j.totalDurationMs ?? 0,
      header: "Total Time",
      meta: {
        cellClassName:
          "text-white tabular-nums font-mono text-xs whitespace-nowrap",
        csv: (j) => formatMs(j.totalDurationMs),
      },
      cell: ({ row }) => formatMs(row.original.totalDurationMs),
    },
    {
      id: "transcodingAttempt",
      accessorFn: (j) => j.transcodingAttempt ?? 1,
      header: "Attempts",
      meta: { cellClassName: "text-zinc-300 tabular-nums font-mono text-xs" },
    },
    {
      id: "failureReason",
      accessorFn: (j) => j.failureReason ?? "",
      header: "Failure",
      enableSorting: false,
      cell: ({ getValue }) => (
        <span className="text-rose-300/80 truncate max-w-60 block">
          {getValue<string>() || "—"}
        </span>
      ),
    },
    created as ColumnDef<JobProgress>,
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
        const job = row.original;
        const retrying = a.retryingId === job.id;
        const deleting = a.deletingId === job.id;
        return (
          <div className="flex items-center justify-end gap-1">
            {job.status === "FAILED" && a.onRecover && (
              <button
                type="button"
                onClick={stop(() => a.onRecover?.(job))}
                disabled={retrying || deleting}
                className={`${iconButton} text-zinc-300 hover:text-white hover:bg-white/10`}
                title="Upload fresh media & reprocess"
                aria-label={`Recover media for ${job.title}`}
              >
                <UploadCloud className="w-3.5 h-3.5" />
              </button>
            )}
            {(job.status === "FAILED" || job.status === "PROCESSING") && (
              <button
                type="button"
                onClick={stop(() => a.onRetry(job.id))}
                disabled={retrying || deleting}
                className={`${iconButton} text-zinc-400 hover:text-white hover:bg-white/10`}
                title="Retry pipeline job now"
                aria-label={`Retry ${job.title}`}
              >
                <RotateCcw
                  className={`w-3.5 h-3.5 ${retrying ? "animate-spin text-white" : ""}`}
                />
              </button>
            )}
            <button
              type="button"
              onClick={stop(() => a.onDelete(job.id))}
              disabled={deleting}
              className={`${iconButton} text-zinc-500 hover:text-rose-400 hover:bg-rose-500/10`}
              title="Delete job & wipe cloud storage"
              aria-label={`Delete job ${job.title}`}
            >
              <Trash2
                className={`w-3.5 h-3.5 ${deleting ? "animate-spin text-rose-400" : ""}`}
              />
            </button>
          </div>
        );
      },
    },
  ];
}

/** Delete jobs table ke columns. */
export function deletionColumns(
  a: JobRowActions,
): ColumnDef<DeleteJobProgress>[] {
  return [
    {
      id: "entityTitle",
      accessorFn: (j) => j.entityTitle || "Untitled Entity",
      header: "Entity",
      cell: ({ row }) => (
        <div className="min-w-0">
          <p className="text-[15px] text-foreground truncate max-w-[260px]">
            {row.original.entityTitle || "Untitled Entity"}
          </p>
          <p className="text-xs text-zinc-500 font-mono truncate max-w-[260px]">
            ID: {row.original.entityId}
          </p>
        </div>
      ),
    },
    {
      id: "entityType",
      accessorFn: (j) => j.entityType,
      header: "Type",
      cell: ({ getValue }) => (
        <span className="px-2.5 py-1 rounded-lg text-[13px] bg-surface-2 text-zinc-400">
          {getValue<string>()}
        </span>
      ),
    },
    {
      id: "status",
      accessorFn: (j) => j.status,
      header: "Status",
      cell: ({ row }) => (
        <JobStatusTag status={row.original.status} completedLabel="Completed" />
      ),
    },
    {
      id: "currentStage",
      accessorFn: (j) => j.currentStage,
      header: "Current Stage",
      cell: ({ row }) => (
        <StageCell badge={getDeleteStageBadge(row.original.currentStage)} />
      ),
    },
    {
      id: "attempts",
      accessorFn: (j) => `${j.attemptCount ?? 0} / ${j.maxAttempts ?? 3}`,
      header: "Attempts",
      enableSorting: false,
      meta: { cellClassName: "text-zinc-400 font-mono" },
    },
    {
      id: "s3DurationMs",
      accessorFn: (j) => j.s3DurationMs ?? 0,
      header: "S3 Purge",
      meta: {
        cellClassName: "text-zinc-400 font-mono",
        csv: (j) => formatMs(j.s3DurationMs),
      },
      cell: ({ row }) => formatMs(row.original.s3DurationMs),
    },
    {
      id: "totalDurationMs",
      accessorFn: (j) => j.totalDurationMs ?? 0,
      header: "Total Time",
      meta: {
        cellClassName: "font-bold text-white font-mono",
        csv: (j) => formatMs(j.totalDurationMs),
      },
      cell: ({ row }) => formatMs(row.original.totalDurationMs),
    },
    created as ColumnDef<DeleteJobProgress>,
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
        const job = row.original;
        const retrying = a.retryingId === job.id;
        const deleting = a.deletingId === job.id;
        return (
          <div className="flex items-center justify-end gap-1.5">
            {job.status === "FAILED" && (
              <button
                type="button"
                onClick={stop(() => a.onRetry(job.id))}
                disabled={retrying || deleting}
                className={`${iconButton} text-zinc-400 hover:text-white hover:bg-white/10`}
                title="Retry cascade delete job"
                aria-label={`Retry delete of ${job.entityTitle ?? job.entityId}`}
              >
                <RotateCcw
                  className={`w-4 h-4 ${retrying ? "animate-spin text-white" : ""}`}
                />
              </button>
            )}
            <button
              type="button"
              onClick={stop(() => a.onDelete(job.id))}
              disabled={deleting}
              className={`${iconButton} text-zinc-500 hover:text-rose-400 hover:bg-rose-500/10`}
              title="Delete cascade delete audit record"
              aria-label={`Delete record for ${job.entityTitle ?? job.entityId}`}
            >
              <Trash2
                className={`w-4 h-4 ${deleting ? "animate-spin text-rose-400" : ""}`}
              />
            </button>
          </div>
        );
      },
    },
  ];
}
