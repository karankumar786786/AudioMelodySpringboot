import type { MetadataRoute } from "next";

const SITE_URL = (
  process.env.NEXT_PUBLIC_APP_URL || "https://one-melody.one-org.me"
).replace(/\/$/, "");

export default function robots(): MetadataRoute.Robots {
  return {
    rules: [
      {
        userAgent: "*",
        allow: [
          "/",
          "/song/",
          "/favicon.ico",
          "/favicon.png",
          "/icon-192.png",
          "/icon-512.png",
          "/manifest.webmanifest",
          "/opengraph-image",
        ],
        disallow: [
          "/api/",
          "/callback",
          "/home",
          "/library",
          "/history",
          "/my-playlists",
        ],
      },
    ],
    sitemap: `${SITE_URL}/sitemap.xml`,
    host: SITE_URL,
  };
}
