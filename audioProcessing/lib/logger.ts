/**
 * Logger: har log line me time, level aur service ka naam jodo.
 * setupConsoleLogger() global console.* ko badal deta hai, taaki libraries ke logs bhi isi format me aayein.
 */
const SERVICE_NAME = "audio-processing";

/** Ek argument ko text banao: Error = stack trace, object = JSON (fail ho to String), baaki = String. */
function stringifyArg(arg: any): string {
  if (arg instanceof Error) {
    return arg.stack || `${arg.name}: ${arg.message}`;
  }
  if (typeof arg === "object" && arg !== null) {
    try {
      return JSON.stringify(arg);
    } catch {
      return String(arg);
    }
  }
  return String(arg);
}

/** Saare arguments ko space se jod ke ek message. */
function formatArgs(args: any[]): string {
  return args.map(stringifyArg).join(" ");
}

// Asli console methods sambhal ke rakho - patch ke baad bhi inhi se terminal pe likhenge (warna infinite loop)
const originalConsole = {
  log: console.log.bind(console),
  info: console.info.bind(console),
  warn: console.warn.bind(console),
  error: console.error.bind(console),
  debug: console.debug.bind(console),
};

/** Ek log line likho: terminal pe "time [LEVEL] [service] message". */
function logRecord(level: "INFO" | "WARN" | "ERROR" | "DEBUG", args: any[]) {
  const message = formatArgs(args);
  const timestamp = new Date().toISOString();

  // Terminal (stdout / stderr) pe likho - Render / Docker logs yahin se padhte hain
  const prefix = `${timestamp} [${level}] [${SERVICE_NAME}]`;
  if (level === "ERROR") {
    originalConsole.error(`${prefix} ${message}`);
  } else if (level === "WARN") {
    originalConsole.warn(`${prefix} ${message}`);
  } else {
    originalConsole.log(`${prefix} ${message}`);
  }
}

/** Seedha use karne wala logger: logger.info(...), logger.warn(...), wagairah. */
export const logger = {
  info(...args: any[]) {
    logRecord("INFO", args);
  },
  warn(...args: any[]) {
    logRecord("WARN", args);
  },
  error(...args: any[]) {
    logRecord("ERROR", args);
  },
  debug(...args: any[]) {
    logRecord("DEBUG", args);
  },
};

let isPatched = false;

/**
 * Global console.* methods ko logger se badal do, taaki saari libraries aur purana code bhi
 * apne aap formatted logs likhe. Do baar call karne par bhi ek hi baar patch hota hai.
 */
export function setupConsoleLogger() {
  if (isPatched) return;
  isPatched = true;

  console.log = (...args: any[]) => logger.info(...args);
  console.info = (...args: any[]) => logger.info(...args);
  console.warn = (...args: any[]) => logger.warn(...args);
  console.error = (...args: any[]) => logger.error(...args);
  console.debug = (...args: any[]) => logger.debug(...args);
}
