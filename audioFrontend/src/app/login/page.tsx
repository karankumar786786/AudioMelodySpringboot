/** Login page. */
import type { Metadata } from "next";
import { AuthPage } from "@/components/AuthPage";

export const metadata: Metadata = {
  title: "Log In",
  description: "Sign in to your One Melody account to access your library, playlists, and lossless streaming.",
  alternates: { canonical: "/" },
  robots: { index: false, follow: true },
};

/** LoginPage component (kaam upar file header me). */
export default function LoginPage() {
  return <AuthPage initialMode="login" />;
}
