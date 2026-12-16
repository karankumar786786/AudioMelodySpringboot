/** Shorts page (server). */
import type { Metadata } from "next";
import { ShortsClientView } from "./ShortsClientView";

export const metadata: Metadata = {
  title: "Shorts - One Melody",
  description: "Short vertical clips linked to songs on One Melody.",
};

/** ShortsPage component (kaam upar file header me). */
export default function ShortsPage() {
  return <ShortsClientView />;
}
