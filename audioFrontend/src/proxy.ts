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
    "/((?!api|_next/static|_next/image|favicon.ico|manifest.webmanifest|sw.js).*)",
  ],
};
