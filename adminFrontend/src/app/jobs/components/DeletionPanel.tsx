/** Delete jobs ka panel (list + filters). */
"use client";

import type { UseQueryResult } from "@tanstack/react-query";
import { type ReactNode, useState } from "react";
import { DataTable } from "@/components/data-table/DataTable";
import type { useServerTable } from "@/components/data-table/useServerTable";
import { useConfirm } from "@/components/feedback/ConfirmProvider";
import { useToast } from "@/components/feedback/ToastProvider";
import { SelectPill } from "@/components/studio/kit";
import type { DeleteJobProgress } from "@/lib/api";
import type { Page } from "@/lib/http";
import { useDeleteJob, useRetryJob } from "@/lib/queries/jobs";
import { DeleteJobDetailModal } from "./DeleteJobDetailModal";
import { deletionColumns } from "./jobColumns";

/** DeletionTable ka shape. */
export type DeletionTable = ReturnType<
  typeof useServerTable<{ status: string; entityType: string }>
>;

// DeleteJob ke status aur entity types (delete pipeline jaise save karti hai).
const STATUSES = [
  "ALL",
  "PENDING",
  "IN_PROGRESS",
  "COMPLETED",
  "FAILED",
] as const;
const TYPES = ["ALL", "SONG", "ARTIST", "PLAYLIST"] as const;

/** DeletionPanel component (kaam upar file header me). */
export function DeletionPanel({
  table,
  list,
  tabs,
}: {
  table: DeletionTable;
  list: UseQueryResult<Page<DeleteJobProgress>>;
  /** Ingestion / Cascade delete tabs. */
  tabs: ReactNode;
}) {
  const toast = useToast();
  const confirm = useConfirm();
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const retry = useRetryJob<DeleteJobProgress>("deletion");
  const remove = useDeleteJob("deletion");

  const rows = list.data?.rows ?? [];
  const selectedJob =
    (selectedId && rows.find((j) => j.id === selectedId)) || null;

  /** Dobara try. */
  const handleRetry = (id: string) =>
    retry.mutate(id, {
      onError: (err) =>
        toast(err.message || "Error retrying delete job", "error"),
    });

  /** Hatao. */
  const handleDelete = async (id: string) => {
    const ok = await confirm({
      title: "Delete this cascade delete audit record?",
      description: "This cannot be undone.",
      confirmLabel: "Delete record",
      destructive: true,
      typeToConfirm: "delete",
    });
    if (!ok) return;
    remove.mutate(id, {
      onSuccess: () => {
        if (selectedId === id) setSelectedId(null);
      },
      onError: (err) =>
        toast(err.message || "Error deleting cascade delete job", "error"),
    });
  };

  const retryingId = retry.isPending ? (retry.variables ?? null) : null;
  const deletingId = remove.isPending ? (remove.variables ?? null) : null;
  const columns = deletionColumns({
    onRetry: handleRetry,
    onDelete: handleDelete,
    retryingId,
    deletingId,
  });

  return (
    <>
      <DataTable<DeleteJobProgress>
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
            <SelectPill
              value={table.filters.entityType}
              onChange={(t) => table.setFilter("entityType", t)}
              options={TYPES.map((t) => ({
                value: t,
                label:
                  t === "ALL"
                    ? "All types"
                    : t.charAt(0) + t.slice(1).toLowerCase(),
              }))}
            />
            <SelectPill
              value={table.filters.status}
              onChange={(st) => table.setFilter("status", st)}
              options={STATUSES.map((st) => ({
                value: st,
                label:
                  st === "ALL"
                    ? "All statuses"
                    : (st.charAt(0) + st.slice(1).toLowerCase()).replace(
                        "_",
                        " ",
                      ),
              }))}
            />
          </>
        }
        emptyState={
          <div className="py-12 text-center text-zinc-500 text-xs">
            No cascade delete jobs found matching filter criteria.
          </div>
        }
        exportFileName="delete-jobs"
        storageKey="delete-jobs"
        defaultHiddenColumns={["createdAt"]}
        itemLabel="delete records"
      />

      <DeleteJobDetailModal
        job={selectedJob}
        onClose={() => setSelectedId(null)}
        onRetryJob={handleRetry}
        retryingJobId={retryingId}
        onDeleteJob={handleDelete}
        deletingJobId={deletingId}
      />
    </>
  );
}
