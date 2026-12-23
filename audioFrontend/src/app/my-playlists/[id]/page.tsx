/** Meri playlist page (server). */
import type { Metadata } from "next";
import { MyPlaylistClientView } from "./MyPlaylistClientView";

/** MyPlaylistPage ke props. */
interface MyPlaylistPageProps {
  params: Promise<{ id: string }>;
}

/** Page metadata. */
export async function generateMetadata({
  params,
}: MyPlaylistPageProps): Promise<Metadata> {
  const { id } = await params;

  if (id === "favourites") {
    return {
      title: "Favourites",
      description: "Your saved collection of favourite songs and tracks on One Melody.",
      robots: { index: false, follow: false },
    };
  }

  return {
    title: "Playlist",
    description: "Listen to this playlist on One Melody in high definition lossless audio.",
    robots: { index: false, follow: false },
  };
}

/** Meri playlist page. */
export default async function MyPlaylistPage({ params }: MyPlaylistPageProps) {
  const { id } = await params;
  return <MyPlaylistClientView id={id} />;
}