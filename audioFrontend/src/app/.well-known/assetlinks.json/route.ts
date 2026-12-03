/**
 * One Melody app ke Android App Links (https://<ye host>/song/* links verify).
 * Sirf tab jab ANDROID_SHA256_CERT_FINGERPRINTS set ho (comma se alag
 * signing certificate ke SHA-256 fingerprints); warna 404.
 */
export const dynamic = "force-dynamic";

const ANDROID_PACKAGE = process.env.ANDROID_PACKAGE || "com.karan.audioapp";

/** GET component (kaam upar file header me). */
export function GET() {
  const fingerprints = (process.env.ANDROID_SHA256_CERT_FINGERPRINTS || "")
    .split(",")
    .map((f) => f.trim())
    .filter(Boolean);
  if (fingerprints.length === 0) return new Response("Not found", { status: 404 });

  return Response.json([
    {
      relation: ["delegate_permission/common.handle_all_urls"],
      target: {
        namespace: "android_app",
        package_name: ANDROID_PACKAGE,
        sha256_cert_fingerprints: fingerprints,
      },
    },
  ]);
}
