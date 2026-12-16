/** Job ke pipeline stages ka chhota segmented bar: ho gaya = hara, chal raha = amber, fail = laal. */
"use client";

import type { JobStage } from "@/lib/api";

/** Asli pipeline ke kaam wale stages, kram me (QUEUED se pehle, COMPLETED baad me). */
const STAGES: { key: JobStage; label: string }[] = [
  { key: "TRANSCODING" as JobStage, label: "Transcode" },
  { key: "RECOMMENDATION_INDEXING" as JobStage, label: "Recommendations" },
  { key: "SEARCH_INDEXING" as JobStage, label: "Search index" },
  { key: "FINALIZING" as JobStage, label: "Finalize" },
];

/** PipelineSteps ke props. */
interface PipelineStepsProps {
  status: string;
  currentStage?: JobStage | string | null;
}

/** PipelineSteps component (kaam upar file header me). */
export function PipelineSteps({ status, currentStage }: PipelineStepsProps) {
  const stage = String(currentStage || "");
  const idx = STAGES.findIndex((s) => s.key === stage);
  const isDone = status === "COMPLETED" || stage === "COMPLETED";
  const isFailed = status === "FAILED" || stage === "FAILED";

  /** Har segment ka rang. */
  const colorFor = (i: number) => {
    if (isDone) return "bg-success";
    if (idx === -1) return isFailed && i === 0 ? "bg-danger" : "bg-surface-3";
    if (i < idx) return "bg-success";
    if (i === idx) return isFailed ? "bg-danger" : "bg-warning animate-pulse";
    return "bg-surface-3";
  };

  const doneCount = isDone ? STAGES.length : Math.max(idx, 0);

  return (
    <div
      className="flex items-center gap-2"
      title={STAGES.map((s) => s.label).join(" → ")}
    >
      <div className="flex gap-1">
        {STAGES.map((s, i) => (
          <span
            key={s.key}
            className={`h-1.5 w-5 rounded-full ${colorFor(i)}`}
          />
        ))}
      </div>
      <span className="font-mono text-[10px] text-zinc-500">
        {doneCount}/{STAGES.length}
      </span>
    </div>
  );
}
