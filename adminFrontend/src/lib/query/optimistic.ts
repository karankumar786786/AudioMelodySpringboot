/** Optimistic update helpers (rollback ke saath). */
import type { QueryClient, QueryKey } from "@tanstack/react-query";
import type { Page } from "@/lib/http";

/** Snapshot ka shape. */
export type Snapshot = Array<[QueryKey, unknown]>;

/**
 * `prefix` ke har cache page pe `update` lagao aur rollback ke liye snapshot lautao.
 * Pehle chal rahi fetches cancel - purana jawab optimistic state ko na mitaye.
 */
export async function patchPages<T>(
  qc: QueryClient,
  prefix: QueryKey,
  update: (rows: T[]) => T[],
  totalDelta = 0,
): Promise<Snapshot> {
  await qc.cancelQueries({ queryKey: prefix });
  const snapshot = qc.getQueriesData({ queryKey: prefix });
  qc.setQueriesData<Page<T>>({ queryKey: prefix }, (old) => {
    if (!old || !Array.isArray(old.rows)) return old;
    return {
      ...old,
      rows: update(old.rows),
      total: Math.max(0, old.total + totalDelta),
    };
  });
  return snapshot;
}

/** Snapshot se cache wapas (rollback). */
export function restore(qc: QueryClient, snapshot: Snapshot | undefined): void {
  if (!snapshot) return;
  for (const [key, data] of snapshot) qc.setQueryData(key, data);
}
