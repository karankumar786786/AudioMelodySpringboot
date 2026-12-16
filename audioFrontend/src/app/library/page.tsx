/** Your library page (server). */
import type { Metadata } from "next";
import { LibraryClientView } from "./LibraryClientView";

export const metadata: Metadata = {
  title: "Your library - One Melody",
  description: "Your liked songs, playlists and the artists you follow.",
};

/** LibraryPage component (kaam upar file header me). */
export default function LibraryPage() {
  return <LibraryClientView />;
}
