/**
 * /song/* ke iOS universal links (share kiye gaane One Melody app me khulein).
 * Sirf tab jab APPLE_TEAM_ID set ho; warna 404 - isliye kuch nahi badalta jab tak
 * app me sahi associated domain set na ho.
 */
export const dynamic = "force-dynamic";

const IOS_BUNDLE_ID = process.env.IOS_BUNDLE_ID || "com.karan.audioapp";

/** GET component (kaam upar file header me). */
export function GET() {
  const teamId = process.env.APPLE_TEAM_ID?.trim();
  if (!teamId) return new Response("Not found", { status: 404 });

  return Response.json({
    applinks: {
      details: [
        {
          appIDs: [`${teamId}.${IOS_BUNDLE_ID}`],
          components: [{ "/": "/song/*", comment: "Shared songs" }],
        },
      ],
    },
  });
}
