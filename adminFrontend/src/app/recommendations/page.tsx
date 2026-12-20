/** Recommendations evaluation dashboard (Phase 3): A/B variants, Fast-Skip@10s, Completion, Coverage, NDCG@10. */
"use client";

import { RefreshCw } from "lucide-react";
import { useState } from "react";
import {
  GhostButton,
  num,
  PageHeader,
  PageShell,
  SelectPill,
  StatCard,
  StatRow,
  Tag,
} from "@/components/studio/kit";
import { Toast, type ToastType } from "@/components/Toast";
import { adminFetch } from "@/lib/adminFetch";
import {
  type AnalyticsRange,
  useRecommendationMetrics,
} from "@/lib/queries/analytics";

function pct(rate: number | undefined): string {
  if (typeof rate !== "number" || !Number.isFinite(rate)) return "0.0%";
  return `${(rate * 100).toFixed(1)}%`;
}

export default function RecommendationsPage() {
  const [range, setRange] = useState<AnalyticsRange>("7d");
  const [rollingUp, setRollingUp] = useState(false);
  const [toast, setToast] = useState<{
    message: string;
    type: ToastType;
  } | null>(null);

  const metricsQuery = useRecommendationMetrics(range);
  const data = metricsQuery.data;
  const summary = data?.summary;
  const loading = metricsQuery.isFetching;

  const refreshRollup = async () => {
    setRollingUp(true);
    try {
      const res = await adminFetch("/admin/analytics/recommendations/rollup", {
        method: "POST",
      });
      const body = await res.json().catch(() => ({}));
      if (!res.ok) {
        throw new Error(body?.error || `Rollup failed (${res.status})`);
      }
      setToast({
        type: "success",
        message: `Refreshed daily metrics for ${body.day ?? "today"} (${body.rowsUpdated ?? 0} bucket(s)).`,
      });
      await metricsQuery.refetch();
    } catch (err) {
      setToast({
        type: "error",
        message: err instanceof Error ? err.message : "Failed to refresh rollup",
      });
    } finally {
      setRollingUp(false);
    }
  };

  const hasData = (summary?.impressions ?? 0) > 0;

  return (
    <PageShell>
      <PageHeader
        title="Recommendations"
        subtitle={`A/B split: ${data?.experiment.banditTrafficPct ?? 0}% mmr_bandit_v2 · ${100 - (data?.experiment.banditTrafficPct ?? 0)}% mmr_v1`}
      />

      <div className="flex items-center gap-3 flex-wrap">
        <SelectPill<AnalyticsRange>
          value={range}
          onChange={setRange}
          options={[
            { value: "7d", label: "Last 7 days" },
            { value: "30d", label: "Last 30 days" },
            { value: "90d", label: "Last 90 days" },
            { value: "all", label: "All time" },
          ]}
        />
        <div className="flex-1" />
        <GhostButton
          onClick={refreshRollup}
          disabled={rollingUp}
          icon={
            <RefreshCw
              className={`w-4 h-4 ${rollingUp ? "animate-spin" : ""}`}
            />
          }
        >
          {rollingUp ? "Rolling up…" : "Refresh rollup"}
        </GhostButton>
      </div>

      {metricsQuery.error ? (
        <div className="px-4 py-3 rounded-xl bg-danger/10 border border-danger/30 text-danger text-sm">
          {metricsQuery.error.message || "Failed to load recommendation metrics"}
        </div>
      ) : null}

      <StatRow>
        <StatCard
          label="Fast-Skip @10s"
          value={pct(summary?.fastSkipRate)}
          hint={`${num(summary?.fastSkips10s)} / ${num(summary?.plays)} plays`}
          tone={
            (summary?.fastSkipRate ?? 0) > 0.25
              ? "warn"
              : hasData
                ? "ok"
                : "muted"
          }
        />
        <StatCard
          label="Completion Rate"
          value={pct(summary?.completionRate)}
          hint={`${num(summary?.completions)} completed`}
          tone={hasData ? "ok" : "muted"}
        />
        <StatCard
          label="Catalog Coverage"
          value={`${(summary?.catalogCoveragePct ?? 0).toFixed(1)}%`}
          hint={`${num(summary?.uniqueItemsShown)} / ${num(summary?.activeSongs)} active songs`}
          tone={hasData ? "ok" : "muted"}
        />
        <StatCard
          label="NDCG@10"
          value={(summary?.ndcgAt10 ?? 0).toFixed(3)}
          hint={`Explore win ${pct(summary?.explorationWinRate)} vs ${pct(summary?.exploitWinRate)}`}
          tone={hasData ? "ok" : "muted"}
        />
      </StatRow>

      <div className="relative bg-card border border-white/8 rounded-[14px] px-5 pb-4">
        {loading ? (
          <div className="absolute top-0 left-0 right-0 h-0.5 bg-white/40 animate-pulse" />
        ) : null}
        <div className="pt-5 pb-3 flex items-center justify-between">
          <h2 className="text-sm font-medium text-white">
            Surface × Algorithm Version
          </h2>
          <span className="text-xs text-zinc-500">
            {num(summary?.impressions)} total impressions
          </span>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-white/8 text-zinc-500 uppercase font-medium tracking-[0.02em] text-xs">
              <tr>
                <th className="py-3 pr-3 font-medium">Surface</th>
                <th className="py-3 px-3 font-medium">Variant</th>
                <th className="py-3 px-3 font-medium text-right">Impressions</th>
                <th className="py-3 px-3 font-medium text-right">Fast-Skip@10s</th>
                <th className="py-3 px-3 font-medium text-right">Qualified</th>
                <th className="py-3 px-3 font-medium text-right">Completion</th>
                <th className="py-3 pl-3 font-medium text-right">NDCG@10</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/8">
              {!data?.byVariant?.length ? (
                <tr>
                  <td colSpan={7} className="py-12 text-center text-zinc-500">
                    {loading
                      ? "Loading recommendation metrics…"
                      : "No rolled-up impressions yet for this range. Play some tracks and click Refresh rollup."}
                  </td>
                </tr>
              ) : (
                data.byVariant.map((row) => (
                  <tr
                    key={`${row.surface}-${row.algorithmVersion}`}
                    className="hover:bg-white/2"
                  >
                    <td className="py-3 pr-3 text-zinc-200">{row.surface}</td>
                    <td className="py-3 px-3">
                      <Tag
                        tone={
                          row.algorithmVersion === "mmr_bandit_v2"
                            ? "live"
                            : "default"
                        }
                        dot
                      >
                        {row.algorithmVersion}
                      </Tag>
                    </td>
                    <td className="py-3 px-3 text-right font-mono text-zinc-300">
                      {num(row.impressions)}
                    </td>
                    <td className="py-3 px-3 text-right font-mono text-zinc-300">
                      {pct(row.fastSkipRate)}
                    </td>
                    <td className="py-3 px-3 text-right font-mono text-zinc-300">
                      {pct(row.qualifiedStreamRate)}
                    </td>
                    <td className="py-3 px-3 text-right font-mono text-zinc-300">
                      {pct(row.completionRate)}
                    </td>
                    <td className="py-3 pl-3 text-right font-mono text-zinc-200">
                      {row.ndcgAt10.toFixed(3)}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      <div className="bg-card border border-white/8 rounded-[14px] px-5 pb-4">
        <div className="pt-5 pb-3">
          <h2 className="text-sm font-medium text-white">
            Exploration vs Exploit Sources
          </h2>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-white/8 text-zinc-500 uppercase font-medium tracking-[0.02em] text-xs">
              <tr>
                <th className="py-3 pr-3 font-medium">Source</th>
                <th className="py-3 px-3 font-medium text-right">Impressions</th>
                <th className="py-3 px-3 font-medium text-right">Plays</th>
                <th className="py-3 px-3 font-medium text-right">Qualified Rate</th>
                <th className="py-3 px-3 font-medium text-right">Fast-Skip@10s</th>
                <th className="py-3 pl-3 font-medium text-right">Reward Sum</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/8">
              {!data?.bySource?.length ? (
                <tr>
                  <td colSpan={6} className="py-10 text-center text-zinc-500">
                    No source breakdown available yet.
                  </td>
                </tr>
              ) : (
                data.bySource.map((row) => (
                  <tr key={row.source} className="hover:bg-white/2">
                    <td className="py-3 pr-3">
                      <Tag
                        tone={
                          row.source === "explore_bandit" ? "warn" : "default"
                        }
                      >
                        {row.source}
                      </Tag>
                    </td>
                    <td className="py-3 px-3 text-right font-mono text-zinc-300">
                      {num(row.impressions)}
                    </td>
                    <td className="py-3 px-3 text-right font-mono text-zinc-300">
                      {num(row.plays)}
                    </td>
                    <td className="py-3 px-3 text-right font-mono text-zinc-300">
                      {pct(row.qualifiedStreamRate)}
                    </td>
                    <td className="py-3 px-3 text-right font-mono text-zinc-300">
                      {pct(row.fastSkipRate)}
                    </td>
                    <td className="py-3 pl-3 text-right font-mono text-zinc-200">
                      {row.rewardSum.toFixed(2)}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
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
