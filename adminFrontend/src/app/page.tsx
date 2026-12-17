/** Dashboard (design/admin/01-dashboard): 4 KPI, Recent uploads (stage bars), Most streamed. */
"use client";

import { AlertOctagon, Upload } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import {
  JobStatusTag,
  JobSteps,
  STAGE_SHORT,
} from "@/components/studio/JobSteps";
import {
  ColLabel,
  fmtMs,
  num,
  PageHeader,
  PageShell,
  Panel,
  PrimaryButton,
  SongCell,
  StatCard,
  StatRow,
  Tag,
} from "@/components/studio/kit";
import { getImageUrl } from "@/lib/image-utils";
import { useDashboardStats } from "@/lib/queries/dashboard";

/** DashboardPage component. */
export default function DashboardPage() {
  const router = useRouter();
  const { data: stats, isPending, error } = useDashboardStats();
  const [search, setSearch] = useState("");

  const uploads = stats?.recentUploads ?? [];
  const top = stats?.topSongs ?? [];
  const maxStreams = Math.max(1, ...top.map((s) => s.streams ?? 0));
  const failed = stats?.failedJobs ?? 0;
  const running = (stats?.processingJobs ?? 0) + (stats?.pendingJobs ?? 0);
  const dlq = stats?.queueStats?.mailDlqSize ?? 0;
  // Panel header me asli stage naam (design jaisa "fetch · audio · ...")
  const stageNames = (uploads[0]?.stages ?? [])
    .map((s) => STAGE_SHORT[s.stageName] ?? s.stageName.toLowerCase())
    .join(" · ");

  return (
    <PageShell>
      <PageHeader
        title="Catalog overview"
        subtitle={
          stats
            ? `Live numbers from Neon · ${num(stats.totalSongs)} songs, ${num(stats.totalArtists)} artists, ${num(stats.totalPlaylists)} playlists`
            : "Live numbers from Neon"
        }
        search={{
          placeholder: "Search songs, artists, jobs…",
          value: search,
          onChange: setSearch,
          onSubmit: () =>
            router.push(`/songs?q=${encodeURIComponent(search.trim())}`),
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

      {error ? (
        <div className="px-4 py-3 rounded-xl bg-warning/10 border border-warning/30 text-warning text-sm">
          Unable to load the latest numbers. Check that the admin backend is
          running.
        </div>
      ) : null}

      {/* Sirf tab jab kuch toota ho: fail hui emails */}
      {dlq > 0 ? (
        <div className="px-4 py-3 rounded-xl bg-danger/10 border border-danger/30 text-sm flex items-center gap-3">
          <AlertOctagon className="w-5 h-5 text-danger shrink-0" />
          <span className="flex-1 text-foreground">
            {dlq} message{dlq > 1 ? "s" : ""} failed and are in the dead-letter
            queue.
          </span>
          <Link href="/jobs" className="text-danger underline">
            Review
          </Link>
        </div>
      ) : null}

      <StatRow>
        <StatCard
          label="Total streams"
          value={isPending ? "…" : num(stats?.totalStreams ?? 0)}
          hint={`across ${num(stats?.totalSongs)} songs`}
        />
        <StatCard
          label="Most played"
          value={isPending ? "…" : num(stats?.mostPlayedSong?.streams ?? 0)}
          hint={stats?.mostPlayedSong?.title ?? "no streams yet"}
        />
        <StatCard
          label="Upload jobs"
          value={isPending ? "…" : num(stats?.totalJobs)}
          hint={
            running > 0
              ? `${num(running)} running`
              : failed > 0
                ? `${num(stats?.completedJobs)} completed`
                : "all completed"
          }
          tone={running > 0 ? "warn" : failed > 0 ? "muted" : "ok"}
        />
        <StatCard
          label="Failed jobs"
          value={isPending ? "…" : num(failed)}
          hint={failed > 0 ? "needs a retry" : "pipeline healthy"}
          tone={failed > 0 ? "bad" : "ok"}
        />
      </StatRow>

      <div className="flex gap-4 items-stretch flex-1 min-h-[480px]">
        {/* Recent uploads */}
        <Panel className="flex-1 min-w-0 flex flex-col">
          <div className="flex items-center gap-2 pb-3.5">
            <h2 className="text-base font-semibold">Recent uploads</h2>
            <Tag>Inngest</Tag>
            <div className="flex-1" />
            <span className="font-mono text-xs text-zinc-500 truncate">
              {stageNames}
            </span>
          </div>
          <div className="flex items-center gap-4 py-2 border-b border-white/8">
            <ColLabel className="w-[290px]">Song</ColLabel>
            <ColLabel className="flex-1">Steps</ColLabel>
            <ColLabel className="w-[90px]">Took</ColLabel>
            <ColLabel className="w-[90px]">Status</ColLabel>
          </div>
          {isPending ? (
            <p className="py-10 text-center text-sm text-zinc-500">Loading…</p>
          ) : uploads.length === 0 ? (
            <p className="py-10 text-center text-sm text-zinc-500">
              No uploads yet.
            </p>
          ) : (
            uploads.map((job) => (
              <Link
                key={job.id}
                href="/jobs"
                className="flex items-center gap-4 py-3 border-b border-white/8 last:border-b-0 hover:bg-white/2 transition-colors"
              >
                <div className="w-[290px] min-w-0">
                  <SongCell
                    cover={getImageUrl(job.imageKey, { width: 80, height: 80 })}
                    title={job.title}
                    subtitle={job.artistName}
                  />
                </div>
                <div className="flex-1 min-w-0">
                  <JobSteps job={job} />
                </div>
                <span className="w-[90px] font-mono text-xs text-zinc-400">
                  {fmtMs(job.totalDurationMs ?? job.elapsedTotalMs)}
                </span>
                <span className="w-[90px]">
                  <JobStatusTag status={job.status} />
                </span>
              </Link>
            ))
          )}
        </Panel>

        {/* Most streamed */}
        <Panel className="w-[380px] shrink-0 flex flex-col gap-4">
          <h2 className="text-base font-semibold">Most streamed</h2>
          {top.length === 0 ? (
            <p className="py-10 text-center text-sm text-zinc-500">
              {isPending ? "Loading…" : "No streams yet."}
            </p>
          ) : (
            top.map((song, i) => (
              <Link
                key={song.id}
                href={`/songs/${song.id}`}
                className="flex items-center gap-3 group"
              >
                {/* biome-ignore lint/performance/noImgElement: CDN thumbnail */}
                <img
                  src={getImageUrl(song.imageKey, { width: 80, height: 80 })}
                  alt=""
                  className="w-12 h-12 rounded-lg object-cover bg-surface-2 shrink-0"
                />
                <div className="flex-1 min-w-0 flex flex-col gap-2">
                  <div className="flex items-center gap-3">
                    <span className="flex-1 text-[15px] truncate group-hover:underline">
                      {song.title}
                    </span>
                    <span className="font-mono text-xs text-zinc-400">
                      {num(song.streams)}
                    </span>
                  </div>
                  <div className="h-1 rounded-full bg-surface-3 overflow-hidden">
                    <div
                      className={`h-full rounded-full ${i === 0 ? "bg-white" : "bg-lavender"}`}
                      style={{
                        width: `${((song.streams ?? 0) / maxStreams) * 100}%`,
                      }}
                    />
                  </div>
                </div>
              </Link>
            ))
          )}
        </Panel>
      </div>
    </PageShell>
  );
}
