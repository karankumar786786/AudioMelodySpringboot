/** React Query ka client + disk pe cache (AsyncStorage). App band karke kholo to bhi data turant dikhe. */
import AsyncStorage from "@react-native-async-storage/async-storage";
import Constants from "expo-constants";
import { Query, QueryClient } from "@tanstack/react-query";
import { createAsyncStoragePersister } from "@tanstack/query-async-storage-persister";
import type { PersistQueryClientOptions } from "@tanstack/react-query-persist-client";

const ONE_DAY = 24 * 60 * 60 * 1000;

/**
 * Cache wale API data ka shape badle to ise badhao - purana cache phenk diya jaayega.
 * App version bhi buster me hai, isliye har release naye cache se shuru hoti hai.
 */
const CACHE_SCHEMA_VERSION = "1";
const CACHE_BUSTER = `${Constants.expoConfig?.version ?? "dev"}-${CACHE_SCHEMA_VERSION}`;

const CACHE_STORAGE_KEY = "one-melody-query-cache";

/**
 * Sirf yeh query roots disk pe save hote hain. Jaan boojh ke "allowlist" hai: nayi queries (sessions,
 * favourites, playlists, search, auth wali cheezein) sirf memory me rehti hain, jab tak koi soch samajh ke
 * unhe safe na maane.
 *
 * Home ki do personal rows (recently played, recommendations) shamil hain taaki home turant dikhe;
 * logout pe poora cache mita diya jaata hai.
 */
const PERSISTED_QUERY_ROOTS = new Set<string>([
  "home-recently-played",
  "home-recommendations",
  "home-trending",
  "home-featured",
  "home-artists",
  "song",
  "artist",
  "artist-songs",
  "album-songs",
  "all-albums",
  "playlist",
  "playlist-songs",
]);

/** Ye query disk pe save karni hai? (allowlist me ho aur safal ho) */
function shouldPersistQuery(query: Query): boolean {
  if (query.state.status !== "success") return false;
  const root = query.queryKey[0];
  return typeof root === "string" && PERSISTED_QUERY_ROOTS.has(root);
}

/** 4xx error hai? (retry ka faayda nahi) */
function isClientError(error: unknown): boolean {
  const status = (error as any)?.response?.status;
  return typeof status === "number" && status >= 400 && status < 500;
}

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      // Kam se kam maxAge jitna ho, warna disk se laayi queries turant garbage collect ho jaati hain.
      gcTime: ONE_DAY,
      // baseApi pehle hi GET ko network error / 5xx pe retry karta hai, isliye yahan kam rakho
      // aur 4xx (auth, not found, validation) pe kabhi retry nahi.
      retry: (failureCount, error) => !isClientError(error) && failureCount < 1,
    },
    mutations: {
      retry: false,
    },
  },
});

/** AsyncStorage me cache likhne / padhne wala persister. */
export const queryPersister = createAsyncStoragePersister({
  storage: AsyncStorage,
  key: CACHE_STORAGE_KEY,
  throttleTime: 2000,
});

export const persistOptions: Omit<PersistQueryClientOptions, "queryClient"> = {
  persister: queryPersister,
  maxAge: ONE_DAY,
  buster: CACHE_BUSTER,
  dehydrateOptions: {
    shouldDehydrateQuery: shouldPersistQuery,
    shouldDehydrateMutation: () => false,
  },
};

/** Saari cached queries hatao - memory aur disk dono se. Logout pe call hota hai. */
export async function clearQueryCache(): Promise<void> {
  queryClient.cancelQueries().catch(() => {});
  queryClient.clear();
  try {
    await queryPersister.removeClient();
  } catch {}
  try {
    await AsyncStorage.removeItem(CACHE_STORAGE_KEY);
  } catch {}
}
