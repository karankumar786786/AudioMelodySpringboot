/** React Query client ki setting (retry, refetch). */
import { QueryClient } from "@tanstack/react-query";
import { ApiError } from "@/lib/http";

const MAX_QUERY_RETRIES = 2;

/** Network fail aur 5xx / 429 pe retry; baaki 4xx (auth, validation, not found) pe kabhi nahi. */
export function shouldRetry(
  failureCount: number,
  error: unknown,
  max = MAX_QUERY_RETRIES,
): boolean {
  if (failureCount >= max) return false;
  if (error instanceof ApiError)
    return error.status >= 500 || error.status === 429;
  return true;
}

/** Idempotent mutations (PUT / DELETE / toggle): network error / 5xx pe ek retry. */
export const retryIdempotent = (failureCount: number, error: Error) =>
  shouldRetry(failureCount, error, 1);

/** Query client banao (retry / refetch rules). */
export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 30_000,
        gcTime: 5 * 60_000,
        retry: shouldRetry,
        retryDelay: (attempt) => Math.min(1000 * 2 ** attempt, 8000),
        // Har request Redis me admin session renew karti hai (har command ka paisa),
        // isliye focus pe refetch sirf jo screen maange (jobs monitor).
        refetchOnWindowFocus: false,
      },
      mutations: {
        // Banana idempotent nahi; hooks `retryIdempotent` se khud chunte hain.
        retry: false,
      },
    },
  });
}

declare module "@tanstack/react-query" {
  /** Register ka shape. */
  interface Register {
    defaultError: Error;
  }
}
