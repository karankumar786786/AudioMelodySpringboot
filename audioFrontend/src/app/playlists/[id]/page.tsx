/** Playlist page (server). */
import type { Metadata } from "next";
import { PlaylistClientView } from "./PlaylistClientView";

/** PlaylistPage ke props. */
interface PlaylistPageProps {
  params: Promise<{ id: string }>;
}

/** Page metadata. */
export async function generateMetadata(): Promise<Metadata> {
  return {
    title: "Playlist",
    description: "Listen to featured playlists and collections on One Melody.",
    robots: { index: false, follow: false },
    openGraph: {
      siteName: "One Melody",
      title: "Playlist on One Melody",
      description: "Listen to curated playlists on One Melody.",
      images: [{ url: "/icon-512.png" }],
    },
    twitter: {
      card: "summary_large_image",
      title: "Playlist on One Melody",
      description: "Stream playlists on One Melody.",
      images: ["/icon-512.png"],
    },
  };
}

/** Playlist page. */
export default async function PlaylistPage({ params }: PlaylistPageProps) {
  const { id } = await params;
  return <PlaylistClientView id={id} />;
}
