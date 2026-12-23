/** Your library page (server). */
import type { Metadata } from "next";
import { LibraryClientView } from "./LibraryClientView";

export const metadata: Metadata = {
  title: "Your library",
  description: "Your liked songs, playlists and the artists you follow.",
  robots: { index: false, follow: false },
};

/** LibraryPage component (kaam upar file header me). */
export default function LibraryPage() {
  return <LibraryClientView />;
}
