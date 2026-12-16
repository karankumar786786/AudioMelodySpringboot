/** Page load hote waqt Next.js ye loading UI dikhata hai. */
import { PlaylistSkeleton } from "@/app/playlists/[id]/components/PlaylistSkeleton";

/** LoadingMyPlaylistPage component (kaam upar file header me). */
export default function LoadingMyPlaylistPage() {
  return <PlaylistSkeleton hero="cover" inset />;
}
