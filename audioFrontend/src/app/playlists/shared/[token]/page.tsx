/** Shared playlist page (server). */
import type { Metadata } from "next";
import { SharedPlaylistClientView } from "./SharedPlaylistClientView";

/** SharedPlaylistPage ke props. */
interface SharedPlaylistPageProps {
  params: Promise<{ token: string }>;
}

/** Page metadata. */
export async function generateMetadata(): Promise<Metadata> {
  return {
    title: "Shared Playlist",
    description: "Listen to shared playlists on One Melody.",
    robots: { index: false, follow: false },
    openGraph: {
      siteName: "One Melody",
      title: "Shared Playlist on One Melody",
      description: "Listen to shared playlists on One Melody.",
      images: [{ url: "/icon-512.png" }],
    },
    twitter: {
      card: "summary_large_image",
      title: "Shared Playlist on One Melody",
      description: "Listen to shared playlists on One Melody.",
      images: ["/icon-512.png"],
    },
  };
}

/** Shared playlist page. */
export default async function SharedPlaylistPage({
  params,
}: SharedPlaylistPageProps) {
  const { token } = await params;
  return <SharedPlaylistClientView token={token} />;
}
