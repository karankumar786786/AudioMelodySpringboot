/** PWA manifest (app ka naam, icons, rang). */
import type { MetadataRoute } from "next";

/** PWA manifest object. Maskable icons kaale bg wale hain - Android transparent icon ko safed circle pe rakhta hai, safed cloud gayab ho jaata. */
export default function manifest(): MetadataRoute.Manifest {
  return {
    name: "One Melody",
    short_name: "One Melody",
    description: "Stream in lossless clarity. Every beat, everywhere.",
    start_url: "/",
    display: "standalone",
    background_color: "#000000",
    theme_color: "#000000",
    icons: [
      {
        src: "/icon-192.png",
        sizes: "192x192",
        type: "image/png",
        purpose: "any",
      },
      {
        src: "/icon-512.png",
        sizes: "512x512",
        type: "image/png",
        purpose: "any",
      },
      {
        src: "/icon-maskable-192.png",
        sizes: "192x192",
        type: "image/png",
        purpose: "maskable",
      },
      {
        src: "/icon-maskable-512.png",
        sizes: "512x512",
        type: "image/png",
        purpose: "maskable",
      },
    ],
  };
}
