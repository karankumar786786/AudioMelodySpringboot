/** Shorts modal route. */
import React from "react";
import { useLocalSearchParams } from "expo-router";
import { ShortsFeedScreen } from "@/components/shorts/ShortsFeedScreen";

/** /shorts (chahe to ?songId=...): feed poori screen ke modal me. */
export default function ShortsModalScreen() {
  const { songId } = useLocalSearchParams<{ songId?: string }>();
  return <ShortsFeedScreen songId={typeof songId === "string" && songId ? songId : undefined} />;
}
