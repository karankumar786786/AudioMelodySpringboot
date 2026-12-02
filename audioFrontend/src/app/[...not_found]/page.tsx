/** Kisi bhi galat raaste (catch-all) pe 404 dikhao. */
import { notFound } from "next/navigation";

/** CatchAllNotFound component (kaam upar file header me). */
export default function CatchAllNotFound() {
  notFound();
}
