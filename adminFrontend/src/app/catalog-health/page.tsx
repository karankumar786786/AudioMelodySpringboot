/** Catalog health page: kami wale gaane (genre / cover / lyrics / features / index) dhoondo aur theek karo. */
"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import {
  AudioWaveform,
  FileText,
  ImageOff,
  RotateCcw,
  SearchX,
  Tag as TagIcon,
  UploadCloud,
} from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import { useConfirm } from "@/components/feedback/ConfirmProvider";
import {
  Chip,
  GhostButton,
  num,
  PageHeader,
  Pager,
  PageShell,
  PrimaryButton,
  SelectPill,
  SongCell,
  StatCard,
  StatRow,
  Tag,
} from "@/components/studio/kit";
import { RowMenu } from "@/components/studio/RowMenu";
import { Toast, type ToastType } from "@/components/Toast";
import { adminFetch } from "@/lib/adminFetch";
import { apiGet, withQuery } from "@/lib/http";
import { getImageUrl } from "@/lib/image-utils";
import { useSongs } from "@/lib/queries/songs";
import { queryKeys } from "@/lib/query/keys";

/** IssueKey ka shape. */
type IssueKey =
  | "missingGenre"
  | "missingCover"
  | "missingAudioFeatures"
  | "missingLyrics"
  | "notIndexed";

/** HealthSong ka shape. */
interface HealthSong {
  id: string;
  title: string;
  artistName: string;
  album?: string | null;
  genre?: string | null;
  imageKey?: string | null;
  lrclibId?: string | null;
  jobId?: string | null;
  status: string;
  createdAt: string;
  issues: IssueKey[];
}

/** HealthSummary ka shape. */
type HealthSummary = Record<IssueKey, number> & {
  totalSongs: number;
  songsWithIssues: number;
};

/** HealthResponse ka shape. */
interface HealthResponse {
  summary: HealthSummary;
  content: HealthSong[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

/** SkippedItem ka shape. */
interface SkippedItem {
  songId: string;
  reason: string;
}

const ISSUE_META: Record<
  IssueKey,
  {
    label: string;
    short: string;
    icon: React.ComponentType<{ className?: string }>;
    variant: "warning" | "danger" | "indigo" | "purple" | "cyan";
    hint: string;
  }
> = {
  missingGenre: {
    label: "Missing genre",
    short: "Genre",
    icon: TagIcon,
    variant: "warning",
    hint: "Edit the song in Songs Studio",
  },
  missingCover: {
    label: "Missing cover",
    short: "Cover",
    icon: ImageOff,
    variant: "danger",
    hint: "Edit the song in Songs Studio",
  },
  missingAudioFeatures: {
    label: "No audio features",
    short: "Features",
    icon: AudioWaveform,
    variant: "purple",
    hint: "No linked job has tempo/energy/valence/danceability",
  },
  missingLyrics: {
    label: "No lyrics",
    short: "Lyrics",
    icon: FileText,
    variant: "cyan",
    hint: "No LRCLIB id; set it in Songs Studio",
  },
  notIndexed: {
    label: "Not indexed",
    short: "Index",
    icon: SearchX,
    variant: "indigo",
    hint: "No job recorded both search and recommendation sync; use Re-sync",
  },
};

const ISSUE_KEYS = Object.keys(ISSUE_META) as IssueKey[];

/** Skip hue gaano ki wajah ka chhota text. */
function describeSkipped(skipped: SkippedItem[]): string {
  if (skipped.length === 0) return "";
  const first = skipped[0];
  const more = skipped.length > 1 ? ` (+${skipped.length - 1} more)` : "";
  return ` Skipped ${skipped.length}: ${first.reason}${more}.`;
}

/** CatalogHealthPage component (kaam upar file header me). */
export default function CatalogHealthPage() {
  const confirm = useConfirm();
  const [issues, setIssues] = useState<IssueKey[]>([]);
  const [match, setMatch] = useState<"any" | "all">("any");
  // Design sirf active gaane dikhata hai
  const statusFilter = "ACTIVE";
  const [searchInput, setSearchInput] = useState("");
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(0);
  const pageSize = 10;

  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [busyAction, setBusyAction] = useState<"resync" | "reprocess" | null>(
    null,
  );
  const [toast, setToast] = useState<{
    message: string;
    type: ToastType;
  } | null>(null);

  // Search debounce
  useEffect(() => {
    const t = setTimeout(() => {
      setSearch(searchInput.trim());
      setPage(0);
    }, 300);
    return () => clearTimeout(t);
  }, [searchInput]);

  const params = {
    page,
    size: pageSize,
    status: statusFilter,
    match,
    issue: issues.join(","),
    search,
  };
  const healthQuery = useQuery({
    queryKey: queryKeys.catalogHealth.list(params),
    queryFn: ({ signal }) =>
      apiGet<HealthResponse>(
        withQuery("/admin/catalog/health", params),
        signal,
      ),
    placeholderData: keepPreviousData,
  });
  const data = healthQuery.data ?? null;
  const loading = healthQuery.isFetching;
  const error = healthQuery.error
    ? healthQuery.error.message || "Failed to load catalog health"
    : null;
  /** Health dobara lao. */
  const fetchHealth = () => healthQuery.refetch();

  // Chunav sirf dikhte page ka; results badlein to saaf.
  // biome-ignore lint/correctness/useExhaustiveDependencies: dependencies trigger hain, padhi gayi values nahi
  useEffect(() => {
    setSelected(new Set());
  }, [page, pageSize, statusFilter, match, issues, search]);

  const rows = useMemo(() => data?.content ?? [], [data]);
  const allSelected = rows.length > 0 && rows.every((r) => selected.has(r.id));

  /** Issue filter on / off. */
  const toggleIssue = (key: IssueKey) => {
    setIssues((prev) =>
      prev.includes(key) ? prev.filter((k) => k !== key) : [...prev, key],
    );
    setPage(0);
  };

  /** Row chuno / hatao. */
  const toggleRow = (id: string) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  /** Page ki saari rows chuno / hatao. */
  const toggleAll = () => {
    setSelected(allSelected ? new Set() : new Set(rows.map((r) => r.id)));
  };

  /** Chune gaano pe resync ya reprocess chalao aur result dikhao. */
  const runAction = async (action: "resync" | "reprocess") => {
    const songIds = Array.from(selected);
    if (songIds.length === 0) return;
    if (
      action === "reprocess" &&
      !(await confirm({
        title: `Retry the failed ingestion job for ${songIds.length} song(s)?`,
        description:
          "Songs whose latest job already completed are skipped (they need a new upload via Reprocess audio).",
        confirmLabel: "Retry jobs",
      }))
    ) {
      return;
    }
    setBusyAction(action);
    try {
      const res = await adminFetch(`/admin/catalog/health/${action}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ songIds }),
      });
      const body = await res.json().catch(() => ({}));
      if (action === "resync") {
        if (!res.ok && !body?.errors)
          throw new Error(body?.error || `Re-sync failed (${res.status})`);
        const errs = body.errors
          ? Object.entries(body.errors)
              .map(([k, v]) => `${k}: ${v}`)
              .join("; ")
          : "";
        setToast({
          type: errs ? "error" : "success",
          message: errs
            ? `Re-sync partly failed — ${errs}`
            : `Re-synced ${body.algolia ?? 0} to Algolia, ${body.recombee ?? 0} to Recombee.${describeSkipped(body.skipped ?? [])}`,
        });
      } else {
        if (!res.ok)
          throw new Error(body?.error || `Reprocess failed (${res.status})`);
        setToast({
          type: body.queued?.length ? "success" : "info",
          message: `Queued ${body.queued?.length ?? 0} job(s).${describeSkipped(body.skipped ?? [])}`,
        });
      }
      setSelected(new Set());
      fetchHealth();
    } catch (err) {
      setToast({
        type: "error",
        message: err instanceof Error ? err.message : "Action failed",
      });
    } finally {
      setBusyAction(null);
    }
  };

  const summary = data?.summary;
  const total = summary?.totalSongs ?? 0;
  const withIssues = summary?.songsWithIssues ?? 0;
  const healthy = Math.max(total - withIssues, 0);
  const pct = (n: number) => (total ? Math.round((n / total) * 100) : 0);
  // Canvas coverage health summary me nahi; songs list se ginti
  const canvas = useSongs({
    page: 0,
    size: 1,
    search: "",
    genre: "ALL",
    preset: "CANVAS",
  }).data?.total;
  const totalPages = data?.totalPages ?? 1;

  return (
    <PageShell>
      <PageHeader
        title="Catalog health"
        subtitle={`${num(withIssues)} issues across ${num(total)} songs · checked live against Neon`}
        search={{
          placeholder: "Search songs…",
          value: searchInput,
          onChange: setSearchInput,
        }}
      />

      {error ? (
        <div className="px-4 py-3 rounded-xl bg-danger/10 border border-danger/30 text-danger text-sm">
          {error}
        </div>
      ) : null}

      <StatRow>
        <StatCard
          label="Healthy songs"
          value={num(healthy)}
          hint={`${pct(healthy)}% of catalog`}
          tone="ok"
        />
        <StatCard
          label="No audio features"
          value={num(summary?.missingAudioFeatures)}
          hint="ranker falls back to genre"
          tone={summary?.missingAudioFeatures ? "muted" : "ok"}
        />
        <StatCard
          label="Missing genre"
          value={num(summary?.missingGenre)}
          hint={summary?.missingGenre ? "fix in Songs" : "all tagged"}
          tone={summary?.missingGenre ? "warn" : "ok"}
        />
        <StatCard
          label="Canvas coverage"
          value={num(canvas)}
          hint={`${pct(canvas ?? 0)}% have a loop`}
        />
      </StatRow>

      <div className="flex items-center gap-2.5 flex-wrap">
        {ISSUE_KEYS.map((key) => (
          <Chip
            key={key}
            active={issues.includes(key)}
            onClick={() => toggleIssue(key)}
          >
            {ISSUE_META[key].label} · {num(summary?.[key] ?? 0)}
          </Chip>
        ))}
        <div className="flex-1" />
        <SelectPill<"any" | "all">
          value={match}
          onChange={(m) => {
            setMatch(m);
            setPage(0);
          }}
          options={[
            { value: "any", label: "Match: any issue" },
            { value: "all", label: "Match: all issues" },
          ]}
        />
      </div>

      {selected.size > 0 ? (
        <div className="flex items-center gap-4 bg-card border border-white/8 rounded-[14px] px-6 py-4">
          <span className="text-[15px] flex-1">{selected.size} selected</span>
          <GhostButton
            onClick={() => runAction("reprocess")}
            disabled={busyAction !== null}
            icon={<RotateCcw className="w-4 h-4" />}
          >
            {busyAction === "reprocess" ? "Retrying…" : "Retry failed jobs"}
          </GhostButton>
          <PrimaryButton
            onClick={() => runAction("resync")}
            disabled={busyAction !== null}
            icon={<UploadCloud className="w-4 h-4" />}
          >
            {busyAction === "resync"
              ? "Re-indexing…"
              : "Re-index in Algolia + Recombee"}
          </PrimaryButton>
        </div>
      ) : null}

      <div className="relative bg-card border border-white/8 rounded-[14px] px-5 pb-4">
        {loading ? (
          <div className="absolute top-0 left-0 right-0 h-0.5 bg-white/40 animate-pulse" />
        ) : null}
        <table className="w-full text-left text-sm">
          <thead className="border-b border-white/8 text-zinc-500 uppercase font-medium tracking-[0.02em] text-xs">
            <tr>
              <th className="pt-5 pb-3 w-12 font-medium">
                <input
                  type="checkbox"
                  aria-label="Select all on this page"
                  checked={allSelected}
                  onChange={toggleAll}
                  className="w-5 h-5 accent-white cursor-pointer"
                />
              </th>
              <th className="pt-5 pb-3 px-3 font-medium">Song</th>
              <th className="pt-5 pb-3 px-3 font-medium">Genre</th>
              <th className="pt-5 pb-3 px-3 font-medium">Issues</th>
              <th className="pt-5 pb-3 px-3 font-medium">Status</th>
              <th className="pt-5 pb-3 w-12" />
            </tr>
          </thead>
          <tbody className="divide-y divide-white/8">
            {rows.length === 0 ? (
              <tr>
                <td colSpan={6} className="py-16 text-center text-zinc-500">
                  {loading ? "Loading…" : "No songs match these filters."}
                </td>
              </tr>
            ) : (
              rows.map((song) => {
                const isSel = selected.has(song.id);
                return (
                  <tr
                    key={song.id}
                    className={isSel ? "bg-white/4" : "hover:bg-white/2"}
                  >
                    <td className="py-3">
                      <input
                        type="checkbox"
                        aria-label={`Select ${song.title}`}
                        checked={isSel}
                        onChange={() => toggleRow(song.id)}
                        className="w-5 h-5 accent-white cursor-pointer"
                      />
                    </td>
                    <td className="py-3 px-3">
                      <SongCell
                        size={56}
                        cover={getImageUrl(song.imageKey, {
                          width: 112,
                          height: 112,
                        })}
                        title={song.title}
                        subtitle={song.artistName}
                      />
                    </td>
                    <td className="py-3 px-3 text-[15px] text-zinc-300">
                      {song.genre || <span className="text-zinc-500">—</span>}
                    </td>
                    <td className="py-3 px-3">
                      <div className="flex flex-wrap gap-1.5">
                        {song.issues.map((k) => (
                          <span key={k} title={ISSUE_META[k].hint}>
                            <Tag tone="warn">{ISSUE_META[k].label}</Tag>
                          </span>
                        ))}
                      </div>
                    </td>
                    <td className="py-3 px-3">
                      <Tag
                        tone={song.status === "ACTIVE" ? "live" : "default"}
                        dot
                      >
                        {song.status.charAt(0) +
                          song.status.slice(1).toLowerCase()}
                      </Tag>
                    </td>
                    <td className="py-3 text-right">
                      <RowMenu
                        label={`Actions for ${song.title}`}
                        items={[
                          {
                            label: "Edit in Songs",
                            href: `/songs?edit=${song.id}`,
                          },
                          {
                            label: "Analytics",
                            href: `/songs/${song.id}`,
                          },
                        ]}
                      />
                    </td>
                  </tr>
                );
              })
            )}
          </tbody>
        </table>
        <Pager
          page={page + 1}
          totalPages={Math.max(1, totalPages)}
          total={data?.totalElements ?? 0}
          pageSize={pageSize}
          onPage={(p) => setPage(p - 1)}
        />
      </div>

      {toast && (
        <Toast
          message={toast.message}
          type={toast.type}
          onClose={() => setToast(null)}
        />
      )}
    </PageShell>
  );
}
