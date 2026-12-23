/** Playlists page (server). */
import type { Metadata } from "next";
import { PlaylistsClientView } from "./PlaylistsClientView";

export const metadata: Metadata = {
  title: "Playlists",
  description: "Explore curated playlists for every mood and genre on One Melody. Lossless audio quality.",
  robots: { index: false, follow: false },
  openGraph: {
    siteName: "One Melody",
    title: "Curated Playlists on One Melody",
    description: "Stream curated playlists in high fidelity audio.",
  },
};

/** PlaylistsPage component (kaam upar file header me). */
export default function PlaylistsPage() {
  return <PlaylistsClientView />;
}
