/** Artists (design/admin/04-artists): artist cards, followers chart. */
"use client";

import {
  ArrowRight,
  Plus,
  Star,
  StarOff,
  Trash2,
} from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { useServerTable } from "@/components/data-table/useServerTable";
import { useConfirm } from "@/components/feedback/ConfirmProvider";
import {
  num,
  PageHeader,
  Pager,
  PageShell,
  Panel,
  PrimaryButton,
  Tag,
} from "@/components/studio/kit";
import { RowMenu } from "@/components/studio/RowMenu";
import { getImageUrl } from "@/lib/image-utils";
import { usePermissions } from "@/lib/permissions";
import {
  useArtists,
  useDeleteArtist,
  useSetArtistFeatured,
} from "@/lib/queries/artists";
import { CreateArtistModal } from "./components/CreateArtistModal";
import type { Artist } from "./types";

/** ArtistsPage component. */
export default function ArtistsPage() {
  const { can } = usePermissions();
  const confirm = useConfirm();
  const table = useServerTable({
    initialFilters: { status: "ACTIVE" },
    initialPageSize: 20,
  });
  const { pagination } = table;
  const artistsQuery = useArtists({
    page: pagination.pageIndex,
    size: pagination.pageSize,
    search: table.debouncedSearch,
    status: table.filters.status,
    sort: "followers",
  });
  const artists = artistsQuery.data?.rows ?? [];
  const total = artistsQuery.data?.total ?? 0;
  const [isModalOpen, setIsModalOpen] = useState(false);
  const deleteArtist = useDeleteArtist();
  const setFeatured = useSetArtistFeatured();

  const totalFollowers = artists.reduce(
    (sum, a) => sum + (a.followersCount ?? 0),
    0,
  );
  const maxFollowers = Math.max(
    1,
    ...artists.map((a) => a.followersCount ?? 0),
  );

  /** Delete (confirm ke baad). */
  const handleDelete = async (artist: Artist) => {
    const ok = await confirm({
      title: `Delete artist "${artist.name}"?`,
      description: "This deletes the artist and may affect their songs.",
      confirmLabel: "Delete artist",
      destructive: true,
      typeToConfirm: artist.name,
    });
    if (ok) deleteArtist.mutate(artist);
  };

  return (
    <PageShell>
      <PageHeader
        title="Artists"
        subtitle={`${num(total)} artists · ${num(totalFollowers)} total followers · sorted by followers`}
        search={{
          placeholder: "Search artists…",
          value: table.search,
          onChange: table.setSearch,
        }}
        action={
          can("artist.create") ? (
            <PrimaryButton
              onClick={() => setIsModalOpen(true)}
              icon={<Plus className="w-[18px] h-[18px]" />}
            >
              Add artist
            </PrimaryButton>
          ) : null
        }
      />

      {artistsQuery.error ? (
        <div className="px-4 py-3 rounded-xl bg-danger/10 border border-danger/30 text-danger text-sm">
          Could not load artists.
        </div>
      ) : null}

      <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-4 gap-6">
        {artistsQuery.isPending
          ? ["a", "b", "c", "d"].map((k) => (
              <div
                key={k}
                className="h-[300px] rounded-[14px] bg-card border border-white/8 animate-pulse"
              />
            ))
          : artists.map((artist) => {
              return (
                <div
                  key={artist.id}
                  className="bg-card border border-white/8 rounded-[14px] p-5 flex flex-col gap-4"
                >
                  <div className="flex items-center gap-4">
                    {/* biome-ignore lint/performance/noImgElement: CDN avatar */}
                    <img
                      src={getImageUrl(artist.coverImageKey, {
                        width: 192,
                        height: 192,
                      })}
                      alt=""
                      className="w-20 h-20 rounded-full object-cover bg-surface-2 shrink-0"
                    />
                    <div className="min-w-0">
                      <p className="text-xl font-semibold text-foreground truncate">
                        {artist.name}
                      </p>
                      <p className="font-mono text-xs text-zinc-400">
                        {num(artist.followersCount ?? 0)} followers
                      </p>
                    </div>
                  </div>
                  <div className="flex items-center gap-2.5">
                    <Tag
                      tone={artist.status === "BLOCKED" ? "bad" : "live"}
                      dot
                    >
                      {artist.status === "BLOCKED" ? "Blocked" : "Active"}
                    </Tag>
                    <Tag>{num(artist.songCount ?? 0)} songs</Tag>
                    {artist.featured ? <Tag tone="brand">Home hero</Tag> : null}
                  </div>
                  <div className="flex items-center pt-3 border-t border-white/8 mt-auto">
                    <Link
                      href={`/artists/${artist.id}/songs`}
                      className="flex-1 inline-flex items-center gap-1.5 text-[15px] text-zinc-300 hover:text-white"
                    >
                      Discography <ArrowRight className="w-4 h-4" />
                    </Link>
                    <RowMenu
                      label={`Actions for ${artist.name}`}
                      items={[
                        {
                          label: "Open discography",
                          href: `/artists/${artist.id}/songs`,
                        },
                        can("artist.edit") && {
                          label: artist.featured
                            ? "Remove from home page"
                            : "Show on top of home page",
                          icon: artist.featured ? (
                            <StarOff className="w-4 h-4" />
                          ) : (
                            <Star className="w-4 h-4" />
                          ),
                          onClick: () =>
                            setFeatured.mutate({
                              artist,
                              featured: !artist.featured,
                            }),
                        },
                        can("artist.delete") && {
                          label: "Delete artist",
                          icon: <Trash2 className="w-4 h-4" />,
                          danger: true,
                          onClick: () => handleDelete(artist),
                        },
                      ]}
                    />
                  </div>
                </div>
              );
            })}
      </div>

      {total > pagination.pageSize ? (
        <Pager
          page={pagination.pageIndex + 1}
          totalPages={Math.ceil(total / pagination.pageSize)}
          total={total}
          pageSize={pagination.pageSize}
          onPage={(p) =>
            table.setPagination({ ...pagination, pageIndex: p - 1 })
          }
        />
      ) : null}

      {artists.length > 0 ? (
        <Panel className="flex flex-col gap-4">
          <div className="flex items-center">
            <h2 className="flex-1 text-base font-semibold">
              Followers by artist
            </h2>
            <span className="font-mono text-xs text-zinc-500">
              artist_metadata.followers_count
            </span>
          </div>
          {artists.map((a, i) => (
            <div key={a.id} className="flex items-center gap-4">
              <span className="w-56 text-[15px] text-zinc-300 truncate">
                {a.name}
              </span>
              <div className="flex-1 h-2.5 rounded-full bg-surface-2 overflow-hidden">
                <div
                  className={`h-full rounded-full ${i === 0 ? "bg-white" : "bg-lavender"}`}
                  style={{
                    width: `${((a.followersCount ?? 0) / maxFollowers) * 100}%`,
                  }}
                />
              </div>
              <span className="w-28 text-right font-mono text-sm text-zinc-300">
                {num(a.followersCount ?? 0)}
              </span>
            </div>
          ))}
        </Panel>
      ) : null}

      <CreateArtistModal
        isOpen={isModalOpen}
        onClose={() => setIsModalOpen(false)}
      />
    </PageShell>
  );
}
