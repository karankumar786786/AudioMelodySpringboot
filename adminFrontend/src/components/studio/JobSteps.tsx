/** Job ke asli stages se patle step bars + "5/5 steps · 11 Nov" line. */
"use client";

import type { JobProgress } from "@/lib/api";
import { type BarState, StepBars, shortDate } from "./kit";

/** Stage ka chhota naam (panel header me dikhane ke liye). */
export const STAGE_SHORT: Record<string, string> = {
  QUEUED: "queue",
  TRANSCODING: "transcode",
  RECOMMENDATION_INDEXING: "recommend",
  SEARCH_INDEXING: "search",
  FINALIZING: "finalize",
};

/** Kitne stage hue, kaunsa chal raha, kaunsa fail, aur har bar ka apna rang. */
export function stepState(job: Pick<JobProgress, "stages" | "status">) {
  const stages = job.stages ?? [];
  const total = stages.length || 5;
  const finished = job.status === "COMPLETED";
  const runningAt = stages.findIndex((s) => s.status === "IN_PROGRESS");
  const failedAt = stages.findIndex((s) => s.status === "FAILED");
  // Pehla stage jo abhi chal raha / atka hai; iske baad wale SKIPPED abhi "ho gaye" nahi maane jaate
  const activeAt = [runningAt, failedAt]
    .filter((i) => i >= 0)
    .sort((a, b) => a - b)[0];

  // Har bar apne hi stage ke status se rangta hai (pehle sirf ginti se rangte the, to retry pe
  // SKIPPED Recommend/Search peele Transcode ke baad hare dikhte the)
  const bars: BarState[] = Array.from({ length: total }, (_, i) => {
    if (finished) return "done";
    const st = stages[i]?.status;
    if (i === runningAt) return "running";
    if (i === failedAt) return "failed";
    if (st === "COMPLETED") return "done";
    if (st === "SKIPPED")
      return activeAt === undefined || i < activeAt ? "done" : "todo";
    return "todo";
  });

  return {
    total,
    done: bars.filter((b) => b === "done").length,
    failedAt: failedAt >= 0 ? failedAt : undefined,
    bars,
  };
}

/** JobSteps component: bars + neeche mono line. */
export function JobSteps({
  job,
  caption = "date",
  width,
}: {
  job: JobProgress;
  /** date = "5/5 steps · 11 Nov", stage = abhi ka stage naam (Upload jobs table). */
  caption?: "date" | "stage";
  width?: number;
}) {
  const st = stepState(job);
  const text =
    caption === "stage"
      ? String(job.currentStage || job.status).replaceAll("_", " ")
      : `${st.done}/${st.total} steps · ${shortDate(job.completedAt || job.createdAt)}`;
  return (
    <div
      className="flex flex-col gap-1.5 min-w-0"
      style={width ? { width } : undefined}
    >
      <StepBars bars={st.bars} />
      <span
        className={`font-mono text-xs truncate ${
          st.failedAt !== undefined ? "text-danger" : "text-zinc-500"
        } ${caption === "stage" ? "uppercase" : ""}`}
      >
        {text}
      </span>
    </div>
  );
}

/** Job status ka tag: COMPLETED = Live (dashboard) ya Completed (jobs). */
export function JobStatusTag({
  status,
  completedLabel = "Live",
}: {
  status: string;
  completedLabel?: string;
}) {
  const map: Record<string, { label: string; cls: string }> = {
    COMPLETED: { label: completedLabel, cls: "bg-success/14 text-success" },
    PROCESSING: { label: "Processing", cls: "bg-warning/14 text-warning" },
    PENDING: { label: "Queued", cls: "bg-surface-2 text-zinc-400" },
    FAILED: { label: "Failed", cls: "bg-danger/14 text-danger" },
  };
  const m = map[status] ?? map.PENDING;
  return (
    <span
      className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-[13px] leading-[18px] whitespace-nowrap ${m.cls}`}
    >
      <span className="w-1.5 h-1.5 rounded-full bg-current" />
      {m.label}
    </span>
  );
}
