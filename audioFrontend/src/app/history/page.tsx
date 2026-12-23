/** History page (server). */
import type { Metadata } from "next";
import { HistoryClientView } from "./HistoryClientView";

export const metadata: Metadata = {
  title: "Listening History",
  description: "View and replay your recently played songs, tracks, and listening history on One Melody.",
  robots: { index: false, follow: false },
};

/** HistoryPage component (kaam upar file header me). */
export default function HistoryPage() {
  return <HistoryClientView />;
}
