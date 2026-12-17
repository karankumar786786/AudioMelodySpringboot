/** Root layout: fonts, metadata, preconnect, providers. */
import type { Metadata } from "next";
import { Plus_Jakarta_Sans, Geist_Mono } from "next/font/google";
import "./globals.css";
import { Provider } from "@/components/Provider";
import { ClientLayout } from "@/components/ClientLayout";

const plusJakartaSans = Plus_Jakarta_Sans({
  variable: "--font-spotify",
  subsets: ["latin"],
  display: "swap",
  fallback: ["system-ui", "-apple-system", "sans-serif"],
});

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
});

export const metadata: Metadata = {
  metadataBase: new URL(process.env.NEXT_PUBLIC_APP_URL || "http://localhost:3000"),
  applicationName: "One Melody",
  title: {
    default: "One Melody",
    template: "%s - One Melody",
  },
  description: "Stream in lossless clarity. Every beat, everywhere.",
  manifest: "/manifest.webmanifest",
  appleWebApp: {
    capable: true,
    statusBarStyle: "black-translucent",
    title: "One Melody",
  },
  icons: {
    icon: [
      { url: "/favicon.ico" },
      { url: "/favicon.png", type: "image/png" },
      { url: "/icon-192.png", sizes: "192x192", type: "image/png" },
      { url: "/icon-512.png", sizes: "512x512", type: "image/png" },
    ],
    apple: [{ url: "/icon-512.png", sizes: "512x512", type: "image/png" }],
    shortcut: "/favicon.png",
  },
};

console.log("[Layout] 🧬 RootLayout module loaded");

/** RootLayout component (kaam upar file header me). */
export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html
      lang="en"
      className={`${plusJakartaSans.variable} ${geistMono.variable} h-full antialiased dark`}
      suppressHydrationWarning
    >
      <head>
        {/* Preconnect / DNS-prefetch - audio, video aur images jaldi load hon */}
        <link rel="preconnect" href="https://ik.imagekit.io" crossOrigin="anonymous" />
        <link rel="dns-prefetch" href="https://ik.imagekit.io" />
        <link rel="preconnect" href="https://d2je6vsnsi1pie.cloudfront.net" crossOrigin="anonymous" />
        <link rel="dns-prefetch" href="https://d2je6vsnsi1pie.cloudfront.net" />
        <link rel="preconnect" href="https://br-fancy-forest-bixci2t8.storage.c-5.ap-southeast-1.aws.neon.tech" crossOrigin="anonymous" />
        <link rel="dns-prefetch" href="https://br-fancy-forest-bixci2t8.storage.c-5.ap-southeast-1.aws.neon.tech" />
        <link rel="preconnect" href="https://api.one-org.me" crossOrigin="anonymous" />
        <link rel="dns-prefetch" href="https://api.one-org.me" />
      </head>
      <body className="min-h-full flex h-screen bg-background text-white selection:bg-primary/30 overflow-hidden font-sans">
        <Provider>
          <ClientLayout>{children}</ClientLayout>
        </Provider>
      </body>
    </html>
  );
}
