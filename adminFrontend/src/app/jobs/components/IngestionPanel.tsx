/** Upload jobs ka panel (list + filters). */
"use client";

import type { UseQueryResult } from "@tanstack/react-query";
import { Trash2 } from "lucide-react";
import { type ReactNode, useState } from "react";
import { DataTable } from "@/components/data-table/DataTable";
import type { useServerTable } from "@/components/data-table/useServerTable";
import { useConfirm } from "@/components/feedback/ConfirmProvider";
import { useToast } from "@/components/feedback/ToastProvider";
import { SelectPill } from "@/components/studio/kit";
import type { JobProgress } from "@/lib/api";
import type { Page } from "@/lib/http";
import { usePermissions } from "@/lib/permissions";
import {
  useDeleteJob,
  useJobUpdated,
  usePurgeFailedJobs,
  useRetryJob,
} from "@/lib/queries/jobs";
import { JobDetailModal } from "./JobDetailModal";
import { ingestionColumns } from "./jobColumns";
import { RecoverJobMediaModal } from "./RecoverJobMediaModal";

/** IngestionTable ka shape. */
export type IngestionTable = ReturnType<
  typeof useServerTable<{ status: string }>
>;

const STATUSES = [
  "ALL",
  "PENDING",
  "PROCESSING",
  "COMPLETED",
  "FAILED",
] as const;

/** IngestionPanel component (kaam upar file header me). */
export function IngestionPanel({
  table,
  active,
  list,
  tabs,
}: {
  table: IngestionTable;
  active: UseQueryResult<JobProgress[]>;
  list: UseQueryResult<Page<JobProgress>>;
  /** Ingestion / Cascade delete tabs (table ke upar left me). */
  tabs: ReactNode;
}) {
  const toast = useToast();
  const confirm = useConfirm();
  const { can } = usePermissions();
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [recovering, setRecovering] = useState<JobProgress | null>(null);

  const retry = useRetryJob<JobProgress>("ingestion");
  const remove = useDeleteJob("ingestion");
  const purge = usePurgeFailedJobs();
  const jobUpdated = useJobUpdated();

  const rows = list.data?.rows ?? [];
  const activeJobs = active.data ?? [];
  // Chuna job live data se padho - modal har refresh ke saath update.
  const selectedJob =
    (selectedId &&
      (rows.find((j) => j.id === selectedId) ??
        activeJobs.find((j) => j.id === selectedId))) ||
    null;

  /** Dobara try. */
  const handleRetry = (id: string) =>
    retry.mutate(id, {
      onError: (err) =>
        toast(err.message || "Error retrying ingestion job", "error"),
    });

  /** Hatao. */
  const handleDelete = async (id: string) => {
    const job =
      rows.find((j) => j.id === id) ?? activeJobs.find((j) => j.id === id);
    const ok = await confirm({
      title: "Delete this ingestion job?",
      description:
        "This cleans up everything linked to it: S3 audio/video files, temporary uploads, Algolia search records, Recombee vectors and database entities.",
      confirmLabel: "Delete job",
      destructive: true,
      typeToConfirm: job?.title || "delete",
    });
    if (!ok) return;
    remove.mutate(id, {
      onSuccess: () => {
        if (selectedId === id) setSelectedId(null);
      },
      onError: (err) =>
        toast(err.message || "Error deleting ingestion job", "error"),
    });
  };

  /** Saare fail jobs hatao (confirm ke baad). */
  const handlePurge = async () => {
    const ok = await confirm({
      title: "Purge all failed jobs?",
      description:
        "This permanently wipes residual S3 audio/video files, halts executions and removes Algolia/Recombee records for every failed job.",
      confirmLabel: "Purge failed jobs",
      destructive: true,
      typeToConfirm: "purge failed jobs",
    });
    if (!ok) return;
    purge.mutate(undefined, {
      onSuccess: (data) => {
        toast(
          `Purged ${data?.deletedCount ?? 0} failed job(s) and their cloud/storage artifacts.`,
        );
        if (selectedJob?.status === "FAILED") setSelectedId(null);
      },
      onError: (err) =>
        toast(err.message || "Error purging failed jobs", "error"),
    });
  };

  const retryingId = retry.isPending ? (retry.variables ?? null) : null;
  const deletingId = remove.isPending ? (remove.variables ?? null) : null;
  const columns = ingestionColumns({
    onRetry: handleRetry,
    onDelete: handleDelete,
    onRecover: setRecovering,
    retryingId,
    deletingId,
  });

  const hasFailed = rows.some((j) => j.status === "FAILED");

  return (
    <>
      <DataTable<JobProgress>
        columns={columns}
        data={rows}
        getRowId={(j) => j.id}
        rowCount={list.data?.total ?? 0}
        pagination={table.pagination}
        onPaginationChange={table.setPagination}
        loading={list.isPending}
        fetching={list.isFetching}
        error={list.error}
        onRetry={() => list.refetch()}
        onRowClick={(job) => setSelectedId(job.id)}
        toolbar={tabs}
        actions={
          <>
            {hasFailed && can("job.purgeFailed") && (
              <button
                type="button"
                onClick={handlePurge}
                disabled={purge.isPending}
                className="h-9 px-3.5 rounded-lg text-sm bg-danger/14 text-danger hover:bg-danger/20 transition-colors flex items-center gap-1.5 disabled:opacity-50 cursor-pointer"
              >
                <Trash2 className="w-4 h-4" />
                {purge.isPending ? "Purging…" : "Purge failed"}
              </button>
            )}
            <SelectPill
              value={table.filters.status}
              onChange={(s) => table.setFilter("status", s)}
              options={STATUSES.map((s) => ({
                value: s,
                label:
                  s === "ALL"
                    ? "All statuses"
                    : s.charAt(0) + s.slice(1).toLowerCase(),
              }))}
            />
          </>
        }
        emptyState={
          <div className="py-12 text-center text-zinc-500 text-xs">
            No ingestion jobs found matching filter criteria.
          </div>
        }
        exportFileName="ingestion-jobs"
        storageKey="ingestion-jobs"
        defaultHiddenColumns={["failureReason", "createdAt"]}
        itemLabel="ingestion jobs"
      />

      <JobDetailModal
        job={selectedJob}
        onClose={() => setSelectedId(null)}
        onRetryJob={handleRetry}
        retryingJobId={retryingId}
        onOpenRecoverModal={(job) => {
          setSelectedId(null);
          setRecovering(job);
        }}
        onDeleteJob={handleDelete}
        deletingJobId={deletingId}
      />

      <RecoverJobMediaModal
        job={recovering}
        onClose={() => setRecovering(null)}
        onSuccess={jobUpdated}
      />
    </>
  );
}
