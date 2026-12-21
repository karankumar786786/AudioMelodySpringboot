/** Home page ka SSE stream (saare sections ek connection pe). */
import { API_BASE_URL, WEB_CLIENT_HEADERS, refreshAccessToken, tokenStorage } from "./client";

export interface HomeStreamOptions {
  userId?: string;
  onSection: (section: string, data: any) => void;
  onComplete?: () => void;
  onError?: (error: any) => void;
  signal?: AbortSignal;
}

/**
 * Home page ke liye ek Server-Sent Events (SSE) stream suno.
 * Har home section ek hi HTTP connection pe ek-ek karke aata hai,
 * isliye shuru me 7 requests ek saath nahi jaati (bheed me server pe bojh kam).
 */
export function subscribeHomeStream({
  userId,
  onSection,
  onComplete,
  onError,
  signal,
}: HomeStreamOptions): () => void {
  if (typeof window === "undefined") return () => {};

  const controller = new AbortController();
  const activeSignal = signal || controller.signal;

  let isAborted = false;
  activeSignal.addEventListener("abort", () => {
    isAborted = true;
  });

  (async () => {
    try {
      const headers: Record<string, string> = {
        Accept: "text/event-stream",
        ...WEB_CLIENT_HEADERS,
      };

      const url = `${API_BASE_URL}/api/home/stream`;

      let response = await fetch(url, {
        method: "GET",
        headers,
        credentials: "include",
        signal: activeSignal,
      });

      // Token refresh chahiye to ek baar try (shared single-flight + Web Lock)
      if (response.status === 401) {
        try {
          const refreshed = await refreshAccessToken();
          if (refreshed?.success) {
            response = await fetch(url, {
              method: "GET",
              headers,
              credentials: "include",
              signal: activeSignal,
            });
          } else if (refreshed?.isAuthError) {
            tokenStorage.clearTokens();
          }
        } catch {
          // Refresh fail; neeche error handling pe chalo
        }
      }

      if (!response.ok || !response.body) {
        const err = new Error(`Failed to connect to home stream (HTTP ${response.status})`) as Error & { status?: number };
        err.status = response.status;
        throw err;
      }

      const reader = response.body.getReader();
      const decoder = new TextDecoder("utf-8");
      let buffer = "";

      while (!isAborted) {
        const { value, done } = await reader.read();
        if (done) break;

        buffer += decoder.decode(value, { stream: true });
        const blocks = buffer.split("\n\n");
        buffer = blocks.pop() || "";

        for (const block of blocks) {
          if (!block.trim()) continue;
          let eventName = "message";
          let dataStr = "";

          const lines = block.split("\n");
          for (const line of lines) {
            if (line.startsWith("event:")) {
              eventName = line.slice(6).trim();
            } else if (line.startsWith("data:")) {
              dataStr += line.slice(5).trim();
            }
          }

          if (dataStr) {
            try {
              const parsed = JSON.parse(dataStr);
              if (eventName === "complete") {
                onComplete?.();
              } else {
                onSection(eventName, parsed);
              }
            } catch (err) {
              console.warn(`[HomeStream] Failed to parse JSON for event '${eventName}':`, err);
            }
          }
        }
      }

      onComplete?.();
    } catch (err: any) {
      if (!isAborted && err.name !== "AbortError") {
        if (!err.message?.includes("401") && !err.message?.includes("Unauthenticated")) {
          console.warn("[HomeStream] Stream disconnected, falling back to standard queries:", err?.message);
        }
        onError?.(err);
      }
    }
  })();

  return () => {
    isAborted = true;
    controller.abort();
  };
}
