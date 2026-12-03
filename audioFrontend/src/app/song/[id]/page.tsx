/** Public song page (server) - link preview metadata. */
import type { Metadata } from "next";
import { getImageUrl } from "@/lib/image-utils";
import { SongShareClientView } from "./SongShareClientView";

/**
 * Public song page: /song/<id>?t=<title>&a=<artist>&c=<imageKey>
 *
 * Mobile app ke share links yahan aate hain. Song API ko login chahiye, isliye
 * link preview banate waqt server gaana nahi dhoond sakta; title, artist
 * aur cover key share link ki query string se aate hain. Login wale visitors
 * ko asli gaana (browser se laaya) milta hai aur bajta hai.
 */

type SearchParams = Promise<{ [key: string]: string | string[] | undefined }>;

/** SongPage ke props. */
interface SongPageProps {
  params: Promise<{ id: string }>;
  searchParams: SearchParams;
}

const MAX_LENGTH = 120;

/** Query param ki pehli value. */
function readParam(value: string | string[] | undefined): string | undefined {
  const raw = Array.isArray(value) ? value[0] : value;
  const trimmed = raw?.trim();
  return trimmed ? trimmed.slice(0, MAX_LENGTH) : undefined;
}

/** Sirf storage key chalti hai - koi bana-banaya link preview ko kisi bhi URL pe nahi le ja sakta. */
function readCoverKey(value: string | string[] | undefined): string | undefined {
  const key = readParam(value);
  if (!key || /^[a-z][a-z0-9+.-]*:/i.test(key) || key.startsWith("//")) return undefined;
  return key;
}

/** Share link se title / artist / cover (cover sirf storage key ho to). */
async function readShareMeta(searchParams: SearchParams) {
  const sp = await searchParams;
  return {
    title: readParam(sp.t),
    artist: readParam(sp.a),
    coverKey: readCoverKey(sp.c),
  };
}

/** Link preview ke liye metadata (Open Graph, music tags). */
export async function generateMetadata({
  params,
  searchParams,
}: SongPageProps): Promise<Metadata> {
  const { id } = await params;
  const { title, artist, coverKey } = await readShareMeta(searchParams);

  const heading = title ? (artist ? `${title} by ${artist}` : title) : "Listen on One Melody";
  const description = artist
    ? `Listen to "${title ?? "this song"}" by ${artist} on One Melody. Lossless audio streaming.`
    : "Listen on One Melody. Lossless audio streaming.";
  const cover =
    getImageUrl(coverKey, { width: 1200, height: 1200, aspectRatio: "1-1" }) ?? "/icon-512.png";

  return {
    title: heading,
    description,
    alternates: { canonical: `/song/${encodeURIComponent(id)}` },
    openGraph: {
      type: "music.song",
      title: heading,
      description,
      siteName: "One Melody",
      url: `/song/${encodeURIComponent(id)}`,
      images: [{ url: cover, width: 1200, height: 1200, alt: title ?? "One Melody" }],
    },
    twitter: {
      card: "summary_large_image",
      title: heading,
      description,
      images: [cover],
    },
    other: {
      // Music metadata samajhne wale link previews padhte hain.
      ...(artist ? { "music:musician_description": artist } : {}),
      // Custom scheme ka hint - page se app khul sake.
      "al:ios:url": `audioapp://song/${encodeURIComponent(id)}`,
      "al:android:url": `audioapp://song/${encodeURIComponent(id)}`,
      "al:android:package": "com.karan.audioapp",
      "al:ios:app_name": "One Melody",
      "al:android:app_name": "One Melody",
    },
  };
}

/** Song page. */
export default async function SongPage({ params, searchParams }: SongPageProps) {
  const { id } = await params;
  const meta = await readShareMeta(searchParams);
  return <SongShareClientView id={id} {...meta} />;
}
