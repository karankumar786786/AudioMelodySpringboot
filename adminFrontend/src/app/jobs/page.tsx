/** Upload jobs (design/admin/03-upload-jobs): upload aur cascade-delete pipelines. */
"use client";

import { Upload } from "lucide-react";
import { useState } from "react";
import { useServerTable } from "@/components/data-table/useServerTable";
import {
  fmtMs,
  num,
  PageHeader,
  PageShell,
  PrimaryButton,
  Segmented,
  StatCard,
  StatRow,
  shortDate,
} from "@/components/studio/kit";
import { useDeletionJobs, useIngestionJobs } from "@/lib/queries/jobs";
import { DeletionPanel } from "./components/DeletionPanel";
import { IngestionPanel } from "./components/IngestionPanel";
import type { JobsTab } from "./components/JobsHeader";

/** JobMonitoringPage component. */
export default function JobMonitoringPage() {
  const [tab, setTab] = useState<JobsTab>("INGESTION");

  const ingestionTable = useServerTable({ initialFilters: { status: "ALL" } });
  const deletionTable = useServerTable({
    initialFilters: { status: "ALL", entityType: "ALL" },
  });

  // Dono summaries hamesha (tabs ki ginti ke liye); list sirf dikhte tab ki.
  const ingestion = useIngestionJobs(
    {
      page: ingestionTable.pagination.pageIndex,
      size: ingestionTable.pagination.pageSize,
      search: ingestionTable.debouncedSearch,
      status: ingestionTable.filters.status,
    },
    { live: true, enabled: tab === "INGESTION" },
  );
  const deletion = useDeletionJobs(
    {
      page: deletionTable.pagination.pageIndex,
      size: deletionTable.pagination.pageSize,
      search: deletionTable.debouncedSearch,
      status: deletionTable.filters.status,
      entityType: deletionTable.filters.entityType,
    },
    { live: true, enabled: tab === "DELETION" },
  );

  const isIngestion = tab === "INGESTION";
  const sum = isIngestion ? ingestion.summary.data : deletion.summary.data;
  const total = sum?.totalJobs ?? 0;
  const completed = sum?.completed ?? 0;
  const failed = sum?.failed ?? 0;
  const running = (sum?.currentlyProcessing ?? 0) + (sum?.pendingQueued ?? 0);
  const successPct = total ? Math.round((completed / total) * 100) : 0;
  // Sabse naya job kab aaya (list newest-first hai)
  const latest = ingestion.list.data?.rows[0]?.createdAt;
  const table = isIngestion ? ingestionTable : deletionTable;

  const tabs = (
    <Segmented<JobsTab>
      value={tab}
      onChange={setTab}
      options={[
        {
          value: "INGESTION",
          label: "Ingestion",
          count: ingestion.summary.data?.totalJobs,
        },
        {
          value: "DELETION",
          label: "Cascade delete",
          count: deletion.summary.data?.totalJobs,
        },
      ]}
    />
  );

  return (
    <PageShell>
      <PageHeader
        title="Upload jobs"
        subtitle="Catalog pipelines · Inngest workflow per upload"
        search={{
          placeholder: isIngestion ? "Search jobs, songs…" : "Search deletes…",
          value: table.search,
          onChange: table.setSearch,
        }}
        action={
          <PrimaryButton
            href="/songs?new=true"
            icon={<Upload className="w-[18px] h-[18px]" />}
          >
            Upload song
          </PrimaryButton>
        }
      />

      <StatRow>
        <StatCard
          label="Total jobs"
          value={num(total)}
          hint={
            running > 0
              ? `${num(running)} running now`
              : isIngestion && latest
                ? `latest ${shortDate(latest)}`
                : "—"
          }
          tone={running > 0 ? "warn" : "muted"}
        />
        <StatCard
          label="Completed"
          value={num(completed)}
          hint={`${successPct}% success`}
          tone={successPct === 100 ? "ok" : "muted"}
        />
        <StatCard
          label="Failed"
          value={num(failed)}
          hint={failed > 0 ? `${num(failed)} to retry` : "nothing to retry"}
          tone={failed > 0 ? "bad" : "ok"}
        />
        {isIngestion ? (
          <StatCard
            label="Avg transcoding"
            value={fmtMs(ingestion.summary.data?.avgTranscodingMs)}
            hint="audio + video + canvas"
          />
        ) : (
          <StatCard
            label="Avg delete time"
            value={fmtMs(deletion.summary.data?.avgTotalMs)}
            hint="search + recommend + storage"
          />
        )}
      </StatRow>

      {isIngestion ? (
        <IngestionPanel
          table={ingestionTable}
          active={ingestion.active}
          list={ingestion.list}
          tabs={tabs}
        />
      ) : (
        <DeletionPanel table={deletionTable} list={deletion.list} tabs={tabs} />
      )}
    </PageShell>
  );
}
