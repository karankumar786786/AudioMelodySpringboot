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

/** SignupsByMonth: Users page ka chautha stat card, pichhle 4 mahine ke bars. */
export function SignupsByMonth() {
  const { data: stats, isLoading } = useDashboardStats();
  const rows = (stats?.signupsByMonth ?? []).slice(-4);
  const max = Math.max(1, ...rows.map((r) => r.count));

  return (
    <div className="flex-1 min-w-0 bg-card border border-white/8 rounded-[14px] p-5 flex flex-col gap-1.5">
      <span className="text-xs font-medium tracking-[0.02em] uppercase text-zinc-500">
        Sign-ups by month
      </span>
      {isLoading ? (
        <div className="h-[110px] rounded-lg bg-surface-2 animate-pulse" />
      ) : rows.length === 0 ? (
        <span className="font-mono text-xs text-zinc-500">no sign-ups yet</span>
      ) : (
        <div className="flex items-end justify-around h-[110px]">
          {rows.map((r) => (
            <div
              key={r.month}
              className="flex flex-col items-center justify-end gap-1.5 h-full"
              title={`${r.month}: ${r.count}`}
            >
              <span className="font-mono text-xs text-zinc-300">{r.count}</span>
              <div
                className={`w-8 rounded-md ${r.count === max ? "bg-white" : "bg-lavender"}`}
                style={{ height: `${Math.max(14, (r.count / max) * 56)}px` }}
              />
              <span className="font-mono text-xs text-zinc-500">
                {monthLabel(r.month)}
              </span>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
