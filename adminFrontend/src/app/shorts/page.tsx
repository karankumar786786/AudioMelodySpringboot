/** Shorts (design/admin/06-shorts): stats, All / Reported tabs, moderation, ban. */
"use client";

import { Upload, Video, X } from "lucide-react";
import { useEffect, useState } from "react";
import { DataTable } from "@/components/data-table/DataTable";
import { useServerTable } from "@/components/data-table/useServerTable";
import { useConfirm } from "@/components/feedback/ConfirmProvider";
import {
  EmptyState,
  num,
  PageHeader,
  PageShell,
  PrimaryButton,
  Segmented,
  SelectPill,
  StatCard,
  StatRow,
} from "@/components/studio/kit";
import { usePermissions } from "@/lib/permissions";
import {
  useBanFromShorts,
  useResolveReport,
  useShortAction,
  useShortReports,
  useShortSummary,
  useShorts,
} from "@/lib/queries/shorts";
import { ShortUploadModal } from "./components/ShortUploadModal";
import { shortColumns } from "./components/shortColumns";
import {
  type ShortAction,
  type ShortItem,
  type ShortOwnerFilter,
  type ShortReportItem,
  type ShortStatusFilter,
  shortMediaUrl,
} from "./types";

const select =
  "bg-surface-2 border border-border text-white rounded-full text-xs px-3 py-2 cursor-pointer";

/** ShortsPage component. */
export default function ShortsPage() {
  const [tab, setTab] = useState<"shorts" | "reports">("shorts");
  const [uploadOpen, setUploadOpen] = useState(false);
  const [search, setSearch] = useState("");
  const { can } = usePermissions();
  const summary = useShortSummary().data;
  const canUpload = can("short.create");

  const uploadBtn = canUpload ? (
    <PrimaryButton
      onClick={() => setUploadOpen(true)}
      icon={<Upload className="w-[18px] h-[18px]" />}
    >
      Upload a short
    </PrimaryButton>
  ) : null;

  const tabs = (
    <Segmented<"shorts" | "reports">
      value={tab}
      onChange={setTab}
      options={[
        {
          value: "shorts",
          label: "All shorts",
          count:
            (summary?.listenerShorts ?? 0) + (summary?.officialShorts ?? 0),
        },
        {
          value: "reports",
          label: "Reported only",
          count: summary?.openReports ?? 0,
        },
      ]}
    />
  );

  return (
    <PageShell>
      <PageHeader
        title="Shorts"
        subtitle="Moderate listener clips and post official ones"
        search={{
          placeholder: "Search captions…",
          value: search,
          onChange: setSearch,
        }}
        action={uploadBtn}
      />

      <StatRow>
        <StatCard
          label="Published"
          value={num(summary?.published ?? 0)}
          hint={
            summary?.published
              ? `${num(summary.officialShorts)} official · ${num(summary.listenerShorts)} listener`
              : "—"
          }
        />
        <StatCard
          label="Views"
          value={num(summary?.views ?? 0)}
          hint={summary?.views ? "across all shorts" : "—"}
        />
        <StatCard
          label="Open reports"
          value={num(summary?.openReports ?? 0)}
          hint={
            summary?.openReports ? "waiting for review" : "nothing to review"
          }
          tone={summary?.openReports ? "warn" : "ok"}
        />
        <StatCard
          label="Who can post"
          value={<span className="font-sans font-bold">Anyone</span>}
          hint="listeners + One Melody"
        />
      </StatRow>

      {tab === "shorts" ? (
        <ShortsTab tabs={tabs} search={search} emptyAction={uploadBtn} />
      ) : (
        <ReportsTab tabs={tabs} />
      )}

      <ShortUploadModal
        isOpen={uploadOpen}
        onClose={() => setUploadOpen(false)}
      />
    </PageShell>
  );
}

/** ShortsTab component (kaam upar file header me). */
function ShortsTab({
  tabs,
  search,
  emptyAction,
}: {
  tabs: React.ReactNode;
  search: string;
  emptyAction: React.ReactNode;
}) {
  const { can } = usePermissions();
  const confirm = useConfirm();
  const action = useShortAction();
  const ban = useBanFromShorts();
  const [preview, setPreview] = useState<ShortItem | null>(null);

  const table = useServerTable({
    initialFilters: {
      status: "ALL" as ShortStatusFilter,
      owner: "ALL" as ShortOwnerFilter,
      reported: "no",
    },
    initialPageSize: 10,
  });
  const { pagination, filters } = table;
  // Search page header se aata hai
  const { setSearch } = table;
  useEffect(() => setSearch(search), [search, setSearch]);
  const query = useShorts({
    page: pagination.pageIndex,
    size: pagination.pageSize,
    search: table.debouncedSearch,
    status: filters.status,
    owner: filters.owner,
    reported: filters.reported === "yes",
  });

  /** Short pe action (hide / unhide / delete) confirm ke baad. */
  const onAction = async (short: ShortItem, a: ShortAction) => {
    if (a === "delete") {
      const ok = await confirm({
        title: "Delete this short?",
        description:
          "It disappears from every feed and its video files are removed. This cannot be undone.",
        confirmLabel: "Delete short",
        destructive: true,
        typeToConfirm: "delete",
      });
      if (!ok) return;
    }
    action.mutate({
      short,
      action: a,
      reason: a === "hide" ? "Hidden by an admin" : undefined,
    });
  };

  /** Short ke owner ko ban (din chun ke). */
  const onBan = async (short: ShortItem) => {
    if (!short.userId) return;
    const ok = await confirm({
      title: "Stop this account posting shorts for 30 days?",
      description:
        "They can still listen and watch. Their existing shorts stay until you hide or delete them.",
      confirmLabel: "Ban for 30 days",
      destructive: true,
      typeToConfirm: "ban",
    });
    if (ok) ban.mutate({ userId: short.userId, days: 30 });
  };

  const pending =
    action.isPending && action.variables
      ? { id: action.variables.short.id, action: action.variables.action }
      : null;

  const columns = shortColumns({
    canModerate: can("short.moderate"),
    canBan: can("short.ban"),
    pending,
    onAction,
    onPreview: setPreview,
    onBan,
  });

  return (
    <>
      <DataTable<ShortItem>
        columns={columns}
        data={query.data?.rows ?? []}
        getRowId={(s) => s.id}
        rowCount={query.data?.total ?? 0}
        pagination={pagination}
        onPaginationChange={table.setPagination}
        loading={query.isPending}
        fetching={query.isFetching}
        error={query.error}
        onRetry={() => query.refetch()}
        exportFileName="shorts"
        storageKey="shorts"
        itemLabel="shorts"
        toolbar={tabs}
        actions={
          <SelectPill<ShortOwnerFilter>
            prefix="Posted by: "
            value={filters.owner}
            onChange={(o) => table.setFilter("owner", o)}
            options={[
              { value: "ALL", label: "Anyone" },
              { value: "ADMIN", label: "One Melody" },
              { value: "LISTENER", label: "Listeners" },
            ]}
          />
        }
        emptyState={
          <EmptyState
            icon={<Video className="w-8 h-8" />}
            title="No shorts yet"
            text="Upload an official clip linked to a song, or wait for listeners to post. Reported clips show up in the Reported tab."
            action={emptyAction}
          />
        }
      />
      {preview ? (
        <PreviewModal short={preview} onClose={() => setPreview(null)} />
      ) : null}
    </>
  );
}

/** ReportsTab component (kaam upar file header me). */
function ReportsTab({ tabs }: { tabs: React.ReactNode }) {
  const [page, setPage] = useState({ pageIndex: 0, pageSize: 20 });
  const reports = useShortReports({
    page: page.pageIndex,
    size: page.pageSize,
  });
  const resolve = useResolveReport();

  const columns = [
    {
      id: "short",
      header: "Short",
      cell: ({ row }: { row: { original: ShortReportItem } }) => (
        <div className="flex items-center gap-3">
          {row.original.thumbnailKey ? (
            <img
              src={shortMediaUrl(row.original.thumbnailKey)}
              alt=""
              className="w-8 h-14 rounded object-cover"
            />
          ) : null}
          <div>
            <div className="text-xs text-white">
              {row.original.shortCaption || "No caption"}
            </div>
            <div className="text-[11px] text-zinc-500">
              {row.original.shortStatus}
            </div>
          </div>
        </div>
      ),
    },
    { id: "reason", header: "Reason", accessorKey: "reason" },
    {
      id: "note",
      header: "Note",
      cell: ({ row }: { row: { original: ShortReportItem } }) => (
        <span className="text-xs text-zinc-400">
          {row.original.note || "–"}
        </span>
      ),
    },
    {
      id: "reporter",
      header: "Reported by",
      cell: ({ row }: { row: { original: ShortReportItem } }) => (
        <span className="text-xs text-zinc-400">
          {row.original.reporterEmail || row.original.reporterId}
        </span>
      ),
    },
    {
      id: "actions",
      header: "",
      cell: ({ row }: { row: { original: ShortReportItem } }) => (
        <div className="flex justify-end gap-1.5">
          <button
            type="button"
            className={select}
            onClick={() =>
              resolve.mutate({ report: row.original, action: "hide" })
            }
          >
            Hide short
          </button>
          <button
            type="button"
            className={select}
            onClick={() =>
              resolve.mutate({ report: row.original, action: "dismiss" })
            }
          >
            Dismiss
          </button>
        </div>
      ),
    },
  ];

  return (
    <DataTable<ShortReportItem>
      columns={columns}
      data={reports.data?.rows ?? []}
      getRowId={(r) => String(r.id)}
      rowCount={reports.data?.total ?? 0}
      pagination={page}
      onPaginationChange={setPage}
      loading={reports.isPending}
      fetching={reports.isFetching}
      error={reports.error}
      onRetry={() => reports.refetch()}
      storageKey="short-reports"
      itemLabel="open reports"
      toolbar={tabs}
      emptyState={
        <EmptyState
          icon={<Video className="w-8 h-8" />}
          title="No open reports"
          text="When a listener reports a short it shows up here, so you can hide it or dismiss the report."
        />
      }
    />
  );
}

/** PreviewModal component (kaam upar file header me). */
function PreviewModal({
  short,
  onClose,
}: {
  short: ShortItem;
  onClose: () => void;
}) {
  return (
    <div
      className="fixed inset-0 z-[100] flex items-center justify-center bg-black/80 p-4"
      role="dialog"
      aria-modal="true"
      aria-label="Short preview"
    >
      <div className="relative">
        <button
          type="button"
          onClick={onClose}
          className="absolute -top-10 right-0 text-zinc-300 hover:text-white cursor-pointer"
          aria-label="Close preview"
        >
          <X className="w-6 h-6" />
        </button>
        {/* Safari HLS khud bajata hai; baaki browsers poster aur link dikhate hain. */}
        {/* biome-ignore lint/a11y/useMediaCaption: shorts users ke video hain, caption tracks nahi */}
        <video
          src={shortMediaUrl(short.hlsKey)}
          poster={shortMediaUrl(short.thumbnailKey)}
          controls
          autoPlay
          playsInline
          className="h-[80vh] aspect-[9/16] rounded-2xl bg-background"
        />
        <a
          href={shortMediaUrl(short.hlsKey)}
          target="_blank"
          rel="noreferrer"
          className="block text-center text-xs text-zinc-400 mt-2 underline"
        >
          Open stream (HLS)
        </a>
      </div>
    </div>
  );
}
