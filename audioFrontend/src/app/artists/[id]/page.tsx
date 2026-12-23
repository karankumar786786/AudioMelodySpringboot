/** Artist page (server). */
import type { Metadata } from "next";
import { ArtistClientView } from "./ArtistClientView";

/** ArtistPage ke props. */
interface ArtistPageProps {
  params: Promise<{ id: string }>;
}

/** Page metadata. */
export async function generateMetadata(): Promise<Metadata> {
  return {
    title: "Artist",
    description: "Explore artists and top hits on One Melody. Lossless audio streaming.",
    robots: { index: false, follow: false },
    openGraph: {
      siteName: "One Melody",
      title: "Artist on One Melody",
      description: "Stream top hits in high definition audio.",
      images: [{ url: "/icon-512.png" }],
    },
    twitter: {
      card: "summary_large_image",
      title: "Artist on One Melody",
      description: "Listen to artist discography on One Melody.",
      images: ["/icon-512.png"],
    },
  };
}

/** Artist page. */
export default async function ArtistPage({ params }: ArtistPageProps) {
  const { id } = await params;
  return <ArtistClientView id={id} />;
}
