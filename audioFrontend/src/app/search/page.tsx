/** Search page (server). Query `?q=` se aata hai - client view Suspense ke andar. */
import type { Metadata } from "next";
import { Suspense } from "react";
import { SearchClientView } from "./SearchClientView";

export const metadata: Metadata = {
  title: "Search - One Melody",
  description: "Search songs, artists and playlists on One Melody.",
};

/** SearchPage component (kaam upar file header me). */
export default function SearchPage() {
  return (
    <Suspense
      fallback={
        <div className="px-4 sm:px-6 md:px-8 xl:px-10 pt-(--app-content-pt,5rem)" />
      }
    >
      <SearchClientView />
    </Suspense>
  );
}
