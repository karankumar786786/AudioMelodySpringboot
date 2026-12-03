/**
 * Telemetry queue: har interaction ek event banta hai (apna id + device ka time), storage me
 * tab tak rehta hai jab tak server maan na le, aur 50 tak ke batch me jaata hai (POST /interaction/batch):
 * har 10 second, gaana badalne par, aur app background me jaane / wapas aane par.
 *
 * - 202: batch maan liya (server eventId se duplicate hatata hai, isliye dobara bhejna safe).
 * - 503 / 429 / network: events queue me rehte hain, agli baar jaate hain.
 * - baaki 4xx: ye batch kabhi nahi maana jaayega, isliye phenk do.
 */

/** Event ke types. */
export type TelemetryType =
  | "play"
  | "skip"
  | "search-play"
  | "search-click"
  | "queue-add"
  | "queue-remove"
  | "dislike"
  | "share";

/** Ek telemetry event. */
export interface TelemetryEvent {
  type: TelemetryType;
  eventId: string;
  occurredAt: number;
  songId?: string;
  percentage?: number;
  durationMs?: number;
  entityType?: string;
  entityId?: string;
  // "play" pe optional listening detail (dekho player/listenTracker.ts); "skip" positionMs bhejta hai.
  ranges?: [number, number][];
  exitMs?: number;
  skipped?: boolean;
  seeks?: [number, number][];
  quality?: string;
  platform?: string;
  startupMs?: number;
  rebufferCount?: number;
  rebufferMs?: number;
  positionMs?: number;
}

/** Storage (AsyncStorage jaisa) - test me nakli. */
export interface QueueStorage {
  getItem(key: string): Promise<string | null>;
  setItem(key: string, value: string): Promise<void>;
}

/** Axios jaisa error (status ke liye). */
export interface HttpError {
  response?: { status?: number };
  code?: string;
  message?: string;
}

/** Queue ki zaroorat ki cheezein (post, storage, time, random) - test me nakli. */
export interface TelemetryQueueDeps {
  post: (url: string, body: unknown) => Promise<unknown>;
  storage: QueueStorage;
  now?: () => number;
  random?: () => number;
}

/** Storage key, max events, batch size aur flush interval. */
export const STORAGE_KEY = "audiomelody_telemetry_events_v2";
export const MAX_QUEUE = 500;
export const BATCH_SIZE = 50;
export const FLUSH_INTERVAL_MS = 10_000;

/** RFC 9562 UUID v7: shuru me time hota hai, isliye ids lagbhag banne ke order me sort hoti hain. */
export function uuidv7(now: number, random: () => number = Math.random): string {
  const hex = (n: number, width: number) => Math.floor(n).toString(16).padStart(width, "0");
  const ms = hex(now, 12);
  const rand = (bits: number) => Math.floor(random() * 2 ** bits);
  const variant = (0x8 | rand(2)).toString(16);
  return (
    `${ms.slice(0, 8)}-${ms.slice(8, 12)}-7${hex(rand(12), 3)}-` +
    `${variant}${hex(rand(12), 3)}-${hex(rand(24), 6)}${hex(rand(24), 6)}`
  );
}

/** Error ka HTTP status (na ho to undefined). */
function status(err: unknown): number | undefined {
  return (err as HttpError)?.response?.status;
}

/** Baad me dobara bhejne layak? Network error / timeout, 429, 500, 502, 503, 504 = haan. */
function isRetryable(err: unknown): boolean {
  const s = status(err);
  if (s === undefined) return true; // network error / timeout - baad me phir try
  return s === 503 || s === 429 || s === 502 || s === 504 || s === 500;
}

/** Queue banao. Output: { enqueue, flush, size }. */
export function createTelemetryQueue(deps: TelemetryQueueDeps) {
  const now = deps.now ?? Date.now;
  let queue: TelemetryEvent[] | null = null;
  let flushing: Promise<void> | null = null;

  /** Storage se queue ek baar padho (phir memory me). Galat JSON = khaali. */
  async function load(): Promise<TelemetryEvent[]> {
    if (queue) return queue;
    try {
      const raw = await deps.storage.getItem(STORAGE_KEY);
      queue = raw ? (JSON.parse(raw) as TelemetryEvent[]) : [];
    } catch {
      queue = [];
    }
    return queue;
  }

  /** Queue storage me likho (max 500, sabse naye). Fail = memory me rehne do. */
  async function save(): Promise<void> {
    if (!queue) return;
    if (queue.length > MAX_QUEUE) queue = queue.slice(-MAX_QUEUE); // sabse naye rakho (purane phenko)
    try {
      await deps.storage.setItem(STORAGE_KEY, JSON.stringify(queue));
    } catch {
      // storage bhari / band: events app restart tak memory me rehte hain
    }
  }

  /** Naya event (id + time ke saath) queue me daalo aur save. */
  async function enqueue(event: Omit<TelemetryEvent, "eventId" | "occurredAt">): Promise<TelemetryEvent> {
    const q = await load();
    const full: TelemetryEvent = { ...event, eventId: uuidv7(now(), deps.random), occurredAt: now() };
    q.push(full);
    await save();
    return full;
  }

  /** Queue khaali hone tak batch bhejo (upar ke rules ke hisaab se). */
  async function flushOnce(): Promise<void> {
    const q = await load();
    while (q.length > 0) {
      const batch = q.slice(0, BATCH_SIZE);
      try {
        await deps.post("/interaction/batch", { events: batch });
        q.splice(0, batch.length);
        await save();
      } catch (err) {
        if (isRetryable(err)) return; // sab rakho, agli baar bhejenge
        q.splice(0, batch.length); // 400/401/403/...: kabhi safal nahi hoga, phenk do
        await save();
      }
    }
  }

  /** Flush karo - pehle se chal raha ho to wahi promise lautao (do flush ek saath nahi). */
  function flush(): Promise<void> {
    if (!flushing) {
      flushing = flushOnce().finally(() => {
        flushing = null;
      });
    }
    return flushing;
  }

  return {
    enqueue,
    flush,
    async size(): Promise<number> {
      return (await load()).length;
    },
  };
}
