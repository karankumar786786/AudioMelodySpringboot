/** Album page (server): metadata + AlbumClientView. */
import type { Metadata } from "next";
import { AlbumClientView } from "./AlbumClientView";

/** AlbumPage ke props. */
interface AlbumPageProps {
  params: Promise<{ name: string }>;
}

/** URL decode (galat ho to waisa hi). */
function safeDecode(val: string): string {
  if (!val) return "";
  try {
    return decodeURIComponent(val);
  } catch {
    return val;
  }
}

/** Page ka title / description. */
export async function generateMetadata({
  params,
}: AlbumPageProps): Promise<Metadata> {
  const resolvedParams = await params;
  const albumName = safeDecode(resolvedParams?.name || "");

  return {
    title: albumName || "Album",
    description: `Listen to "${albumName}" on One Melody in high definition lossless audio.`,
    robots: { index: false, follow: false },
    openGraph: {
      siteName: "One Melody",
      title: `${albumName} on One Melody`,
      description: `Stream ${albumName} in high definition audio.`,
      images: [{ url: "/icon-512.png" }],
    },
    twitter: {
      card: "summary_large_image",
      title: `${albumName} on One Melody`,
      description: `Stream album ${albumName} on One Melody.`,
      images: ["/icon-512.png"],
    },
  };
}

/** Album page. */
export default async function AlbumPage({ params }: AlbumPageProps) {
  const resolvedParams = await params;
  const albumName = safeDecode(resolvedParams?.name || "");
  return <AlbumClientView albumName={albumName} />;
}
