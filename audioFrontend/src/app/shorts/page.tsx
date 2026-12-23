/** Shorts page (server). */
import type { Metadata } from "next";
import { ShortsClientView } from "./ShortsClientView";

export const metadata: Metadata = {
  title: "Shorts",
  description: "Short vertical clips linked to songs on One Melody.",
  robots: { index: false, follow: false },
};

/** ShortsPage component. ?start=<id> ho to wahi short sabse pehle (home ki line aur share link). */
export default async function ShortsPage({
  searchParams,
}: {
  searchParams: Promise<{ [key: string]: string | string[] | undefined }>;
}) {
  const { start } = await searchParams;
  const startId = typeof start === "string" ? start : undefined;
  return <ShortsClientView key={startId} startId={startId} />;
}
