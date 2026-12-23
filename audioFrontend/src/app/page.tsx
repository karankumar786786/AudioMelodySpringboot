/** "/" page. */
import type { Metadata } from "next";
import { AuthPage } from "@/components/AuthPage";

const SITE_URL = (
  process.env.NEXT_PUBLIC_APP_URL || "https://one-melody.one-org.me"
).replace(/\/$/, "");

export const metadata: Metadata = {
  title: {
    absolute: "One Melody — Lossless Audio & Music Streaming",
  },
  description:
    "Stream high definition lossless audio, albums, smart radio, synced lyrics, and curated playlists on One Melody.",
  alternates: {
    canonical: `${SITE_URL}/`,
  },
  openGraph: {
    type: "website",
    siteName: "One Melody",
    title: "One Melody — Lossless Audio & Music Streaming",
    description:
      "Stream high definition lossless audio, albums, smart radio, synced lyrics, and curated playlists on One Melody.",
    url: `${SITE_URL}/`,
  },
  twitter: {
    card: "summary_large_image",
    title: "One Melody — Lossless Audio & Music Streaming",
    description:
      "Stream high definition lossless audio, albums, smart radio, synced lyrics, and curated playlists on One Melody.",
  },
};

const structuredData = {
  "@context": "https://schema.org",
  "@graph": [
    {
      "@type": "WebSite",
      "@id": `${SITE_URL}/#website`,
      name: "One Melody",
      alternateName: ["One Melody Music", "one-melody.one-org.me"],
      url: `${SITE_URL}/`,
    },
    {
      "@type": "Organization",
      "@id": `${SITE_URL}/#organization`,
      name: "One Melody",
      url: `${SITE_URL}/`,
      logo: {
        "@type": "ImageObject",
        url: `${SITE_URL}/icon-512.png`,
        width: 512,
        height: 512,
      },
      sameAs: ["https://github.com/karankumar786786/AudioMelodySpringboot"],
    },
    {
      "@type": "WebApplication",
      name: "One Melody",
      url: `${SITE_URL}/`,
      applicationCategory: "MusicApplication",
      operatingSystem: "Web, Android",
      offers: {
        "@type": "Offer",
        price: "0",
        priceCurrency: "USD",
      },
    },
  ],
};

/** RootPage component (kaam upar file header me). */
export default function RootPage() {
  return (
    <>
      <script
        type="application/ld+json"
        // biome-ignore lint/security/noDangerouslySetInnerHtml: static JSON-LD metadata for Google site name
        dangerouslySetInnerHTML={{ __html: JSON.stringify(structuredData) }}
      />
      <AuthPage initialMode="signup" />
    </>
  );
}
