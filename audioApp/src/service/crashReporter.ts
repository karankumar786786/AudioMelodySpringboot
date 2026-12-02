/** Crash reporter (OpenTelemetry logs) - neeche detail. */
import { Platform } from "react-native";
import Constants from "expo-constants";

/**
 * Chhota crash reporter: screen render ke pakde errors aur bina sambhale JS errors ko OpenTelemetry
 * log records (OTLP/HTTP, JSON) bana ke EXPO_PUBLIC_CRASH_REPORT_URL pe bhejta hai,
 * jaise "https://collector.example.com/v1/logs".
 *
 * Variable set na ho to yahan ka har function kuch nahi karta. EXPO_PUBLIC_ values app ke bundle
 * me pak jaati hain (koi bhi padh sakta hai), isliye URL me kabhi secret mat daalo.
 */

/** Error kahan se aaya: ErrorBoundary, global handler, ya haath se report. */
export type CrashSource = "error-boundary" | "global-handler" | "manual";

/** Ek crash report ka data. */
export interface CrashReport {
  error: unknown;
  source: CrashSource;
  isFatal?: boolean;
  componentStack?: string | null;
}

/** fetch jaisa function (test me nakli de sakte hain). */
type FetchLike = (url: string, init: { method: string; headers: Record<string, string>; body: string }) => Promise<unknown>;

/** Reporter ki settings. */
export interface CrashReporterOptions {
  endpoint?: string | null;
  fetchImpl?: FetchLike;
  /** Ek app session me zyada se zyada itni reports - taaki baar baar render error collector ko na bhar de. */
  maxReports?: number;
  /** Ek hi error (type + message) is samay me sirf ek baar bheja jaata hai. */
  dedupeWindowMs?: number;
  now?: () => number;
  resource?: Record<string, string>;
}

/** OTel severity numbers: 17 = ERROR, 21 = FATAL. Stack 8000 akshar tak. */
const SEVERITY_ERROR = 17;
const SEVERITY_FATAL = 21;
const MAX_STACK_CHARS = 8000;

/** Kuch bhi (Error / string / object) -> { type, message, stack }. */
function normalizeError(error: unknown): { type: string; message: string; stack?: string } {
  if (error instanceof Error) {
    return { type: error.name || "Error", message: error.message, stack: error.stack };
  }
  if (typeof error === "string") return { type: "Error", message: error };
  try {
    return { type: "NonError", message: JSON.stringify(error) ?? String(error) };
  } catch {
    return { type: "NonError", message: String(error) };
  }
}

/** OTel ka string attribute { stringValue }. */
const str = (value: string) => ({ stringValue: value });

/** Report ko OTLP logs JSON me badlo (resource attributes, time, severity, message, stack). */
export function buildOtlpLogPayload(
  report: CrashReport,
  resource: Record<string, string>,
  timeMs: number,
) {
  const { type, message, stack } = normalizeError(report.error);
  const attributes = [
    { key: "exception.type", value: str(type) },
    { key: "exception.message", value: str(message) },
    { key: "crash.source", value: str(report.source) },
    { key: "crash.fatal", value: { boolValue: !!report.isFatal } },
  ];
  if (stack) attributes.push({ key: "exception.stacktrace", value: str(stack.slice(0, MAX_STACK_CHARS)) });
  if (report.componentStack) {
    attributes.push({ key: "react.component_stack", value: str(report.componentStack.slice(0, MAX_STACK_CHARS)) });
  }
  const timeUnixNano = `${Math.floor(timeMs)}000000`;
  return {
    resourceLogs: [
      {
        resource: {
          attributes: Object.entries(resource).map(([key, value]) => ({ key, value: str(value) })),
        },
        scopeLogs: [
          {
            scope: { name: "audioapp.crash-reporter" },
            logRecords: [
              {
                timeUnixNano,
                observedTimeUnixNano: timeUnixNano,
                severityNumber: report.isFatal ? SEVERITY_FATAL : SEVERITY_ERROR,
                severityText: report.isFatal ? "FATAL" : "ERROR",
                body: str(`${type}: ${message}`),
                attributes,
              },
            ],
          },
        ],
      },
    ],
  };
}

/** App ki pehchaan wale attributes: service naam / version, OS, environment. */
function defaultResource(): Record<string, string> {
  return {
    "service.name": "audioapp",
    "service.version": Constants.expoConfig?.version ?? "unknown",
    "os.type": Platform.OS,
    "os.version": String(Platform.Version ?? "unknown"),
    "deployment.environment": __DEV__ ? "development" : "production",
  };
}

/** Reporter banao. Output: { isEnabled, report, installGlobalHandler }. */
export function createCrashReporter(options: CrashReporterOptions = {}) {
  const endpoint = options.endpoint?.trim() || null;
  const fetchImpl: FetchLike | undefined = options.fetchImpl ?? (globalThis.fetch as FetchLike | undefined);
  const maxReports = options.maxReports ?? 20;
  const dedupeWindowMs = options.dedupeWindowMs ?? 60_000;
  const now = options.now ?? Date.now;
  const recent = new Map<string, number>();
  let sent = 0;
  let installed = false;

  /** URL aur fetch dono ho to hi chalu. */
  const isEnabled = () => !!endpoint && !!fetchImpl;

  /** Ek report bhejo - limit ya dedupe window me pehle bhej chuke ho to chhod do. Kabhi reject nahi hota. */
  function report(r: CrashReport): Promise<void> {
    if (!isEnabled() || sent >= maxReports) return Promise.resolve();
    const { type, message } = normalizeError(r.error);
    const key = `${type}:${message}`;
    const t = now();
    const last = recent.get(key);
    if (last !== undefined && t - last < dedupeWindowMs) return Promise.resolve();
    recent.set(key, t);
    sent += 1;

    const body = JSON.stringify(buildOtlpLogPayload(r, options.resource ?? defaultResource(), t));
    // Report karna khud kabhi error nahi phenke, warna ek aur crash report ban jaati.
    return Promise.resolve()
      .then(() => fetchImpl!(endpoint!, { method: "POST", headers: { "Content-Type": "application/json" }, body }))
      .then(
        () => undefined,
        () => undefined,
      );
  }

  /** React Native ke global JS error handler se judo (purana handler bhi chalta rahe); do baar call karna safe hai. */
  function installGlobalHandler() {
    if (installed || !isEnabled()) return;
    const errorUtils = (globalThis as { ErrorUtils?: typeof ErrorUtils }).ErrorUtils;
    if (!errorUtils?.getGlobalHandler || !errorUtils.setGlobalHandler) return;
    installed = true;
    const previous = errorUtils.getGlobalHandler();
    errorUtils.setGlobalHandler((error, isFatal) => {
      void report({ error, source: "global-handler", isFatal });
      previous?.(error, isFatal);
    });
  }

  return { isEnabled, report, installGlobalHandler };
}

// Seedha process.env.X likha hai taaki Expo build ke time value andar daal de (dynamic padhne se nahi hota).
/** App ka ek crash reporter (URL env se). */
export const crashReporter = createCrashReporter({
  endpoint: process.env.EXPO_PUBLIC_CRASH_REPORT_URL,
});
