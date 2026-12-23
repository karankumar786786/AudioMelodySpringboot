/** Artists page (server). */
import type { Metadata } from "next";
import { ArtistsClientView } from "./ArtistsClientView";

export const metadata: Metadata = {
  title: "Artists & Creators",
  description:
    "Explore top music artists, creators, and discographies on One Melody. Lossless audio streaming.",
  robots: { index: false, follow: false },
  openGraph: {
    siteName: "One Melody",
    title: "Top Artists on One Melody",
    description: "Discover the best music creators and albums on One Melody.",
    images: [{ url: "/icon-512.png" }],
  },
  twitter: {
    card: "summary_large_image",
    title: "Artists & Creators on One Melody",
    description: "Discover top artists and creators on One Melody.",
  },
};

/** ArtistsPage component (kaam upar file header me). */
export default function ArtistsPage() {
  return <ArtistsClientView />;
}
