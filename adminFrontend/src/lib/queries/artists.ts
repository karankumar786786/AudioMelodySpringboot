/** Artists ke React Query hooks. */
"use client";

import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import type { Artist } from "@/app/artists/types";
import { useToast } from "@/components/feedback/ToastProvider";
import { apiGet, apiRequest, fetchPage } from "@/lib/http";
import { retryIdempotent } from "@/lib/query/client";
import { queryKeys } from "@/lib/query/keys";
import { patchPages, restore } from "@/lib/query/optimistic";

/** ArtistListParams ka shape. */
export interface ArtistListParams {
  page: number;
  size: number;
  search: string;
  status: string;
  /** "followers" = sabse zyada followers pehle. */
  sort?: "followers";
}

/** useArtists hook. */
export function useArtists(params: ArtistListParams) {
  return useQuery({
    queryKey: queryKeys.artists.list({ ...params }),
    queryFn: ({ signal }) =>
      fetchPage<Artist>("/admin/artist", { ...params }, signal),
    placeholderData: keepPreviousData,
  });
}

/** useArtist hook. */
export function useArtist(id: string) {
  return useQuery({
    queryKey: queryKeys.artists.detail(id),
    queryFn: ({ signal }) => apiGet<Artist>(`/admin/artist/${id}`, signal),
  });
}

/** Artist ke gaane. */
export function useArtistSongs<T>(
  id: string,
  params: { page: number; size: number },
) {
  return useQuery({
    queryKey: queryKeys.artists.songs(id, params),
    queryFn: ({ signal }) =>
      fetchPage<T>(`/admin/artist/${id}/songs`, params, signal),
    placeholderData: keepPreviousData,
  });
}

/** CreateArtistInput ka shape. */
export interface CreateArtistInput {
  name: string;
  about?: string;
  dob?: string | null;
  coverImageKey?: string;
}

/** useCreateArtist hook. */
export function useCreateArtist() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: CreateArtistInput) =>
      apiRequest<Artist>("/admin/artist", {
        method: "POST",
        body: input,
        errorMessage: "Failed to create artist",
      }),
    onSettled: () => {
      qc.invalidateQueries({ queryKey: queryKeys.artists.all });
      qc.invalidateQueries({ queryKey: queryKeys.dashboard.all });
    },
  });
}

/** useDeleteArtist hook. */
export function useDeleteArtist() {
  const qc = useQueryClient();
  const toast = useToast();
  return useMutation({
    mutationFn: (artist: Pick<Artist, "id" | "name">) =>
      apiRequest(`/admin/artist/${artist.id}`, {
        method: "DELETE",
        errorMessage: "Delete failed",
      }),
    retry: retryIdempotent,
    onMutate: async (artist) => ({
      snapshot: await patchPages<Artist>(
        qc,
        queryKeys.artists.lists(),
        (rows) => rows.filter((a) => a.id !== artist.id),
        -1,
      ),
    }),
    onError: (err, _a, ctx) => {
      restore(qc, ctx?.snapshot);
      toast(err.message, "error");
    },
    onSuccess: (_d, artist) => toast(`Artist "${artist.name}" deleted`),
    onSettled: () => {
      qc.invalidateQueries({ queryKey: queryKeys.artists.all });
      qc.invalidateQueries({ queryKey: queryKeys.dashboard.all });
    },
  });
}

/** Home hero ke liye artist chuno ya hatao. Ek time pe ek hi featured, isliye poori list refresh. */
export function useSetArtistFeatured() {
  const qc = useQueryClient();
  const toast = useToast();
  return useMutation({
    mutationFn: ({ artist, featured }: { artist: Artist; featured: boolean }) =>
      apiRequest<Artist>(`/admin/artist/${artist.id}`, {
        method: "PUT",
        body: { featured },
        errorMessage: "Could not update the home page artist",
      }),
    onError: (err) => toast(err.message, "error"),
    onSuccess: (_d, { artist, featured }) =>
      toast(
        featured
          ? `"${artist.name}" is now on top of the home page`
          : `"${artist.name}" removed from the home page`,
      ),
    onSettled: () => qc.invalidateQueries({ queryKey: queryKeys.artists.all }),
  });
}
