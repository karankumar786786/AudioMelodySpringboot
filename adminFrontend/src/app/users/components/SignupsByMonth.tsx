/** Users page: har mahine kitne users jude (dashboard stats ka signupsByMonth). */
"use client";

import { useDashboardStats } from "@/lib/queries/dashboard";

const MONTHS = [
  "Jan",
  "Feb",
  "Mar",
  "Apr",
  "May",
  "Jun",
  "Jul",
  "Aug",
  "Sep",
  "Oct",
  "Nov",
  "Dec",
];

/** "2026-08" -> "Aug". */
function monthLabel(key: string): string {
  const m = Number(key.split("-")[1]);
  return MONTHS[m - 1] ?? key;
}

/** SignupsByMonth component (kaam upar file header me). */
export function SignupsByMonth() {
  const { data: stats, isLoading } = useDashboardStats();
  const rows = (stats?.signupsByMonth ?? []).slice(-8);
  const max = Math.max(1, ...rows.map((r) => r.count));

  if (isLoading) {
    return (
      <div className="h-36 rounded-2xl bg-card border border-white/8 animate-pulse" />
    );
  }
  if (rows.length === 0) return null;

  return (
    <div className="rounded-2xl bg-card border border-white/8 p-5">
      <div className="flex items-baseline justify-between mb-4">
        <h2 className="text-xs font-bold uppercase tracking-wider text-zinc-400">
          Sign-ups by month
        </h2>
        <span className="font-mono text-xs text-zinc-500">
          {stats?.totalUsers?.toLocaleString("en-IN")} total
        </span>
      </div>
      <div className="flex items-end gap-3 h-24">
        {rows.map((r, i) => (
          <div
            key={r.month}
            className="flex-1 flex flex-col items-center justify-end gap-1.5 h-full"
            title={`${r.month}: ${r.count}`}
          >
            <span className="font-mono text-[11px] text-zinc-300">
              {r.count}
            </span>
            <div
              className={`w-full max-w-8 rounded-md ${i === rows.length - 1 ? "bg-white" : "bg-lavender"}`}
              style={{ height: `${Math.max(6, (r.count / max) * 64)}px` }}
            />
            <span className="font-mono text-[10px] text-zinc-500">
              {monthLabel(r.month)}
            </span>
          </div>
        ))}
      </div>
    </div>
  );
}
