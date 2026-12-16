/** Page load hote waqt Next.js ye loading UI dikhata hai. */
import { PlaylistSkeleton } from "@/app/playlists/[id]/components/PlaylistSkeleton";

/** LoadingSharedPlaylistPage component (kaam upar file header me). */
export default function LoadingSharedPlaylistPage() {
  return <PlaylistSkeleton hero="cover" />;
}
