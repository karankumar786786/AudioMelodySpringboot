/** Next.js proxy (pehle "middleware"): abhi har request ko bina badle aage jaane deta hai. */
import { NextResponse } from "next/server";
import type { NextRequest } from "next/server";

/** Kuch nahi badalta - NextResponse.next(). */
export function proxy(_request: NextRequest) {
  return NextResponse.next();
}

/** Kin raaston pe chale (api, static files chhod ke). */
export const config = {
  matcher: [
    "/((?!api|_next/static|_next/image|favicon.ico|favicon.png|icon.png|apple-icon.png|icon-192.png|icon-512.png|opengraph-image|twitter-image|robots.txt|sitemap.xml|manifest.webmanifest|sw.js).*)",
  ],
};
