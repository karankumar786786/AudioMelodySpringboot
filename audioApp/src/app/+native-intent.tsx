/**
 * Aane wale links ko expo-router se pehle badal deta hai.
 *
 * Ye song links chalte hain (sab song screen kholte hain):
 *   audioapp://song/<id>
 *   https://<web player>/song/<id>?t=...&a=...&c=...   (share links; query sirf preview ke liye)
 *   https://<web player>/songs/<id>                    (purane web share links)
 *   https://<web player>/home?song=<id>                (web player ka share modal)
 *
 * Haath se parse karte hain, `URL` se nahi - React Native me `URL` adhoora hai.
 */
const SONG_ID = /^[A-Za-z0-9_-]{1,128}$/;

/** Song id ko "/song/<id>" route banao; id galat ho to null. */
function songRoute(rawId: string | undefined): string | null {
  if (!rawId) return null;
  let id = rawId;
  try {
    id = decodeURIComponent(rawId);
  } catch {}
  return SONG_ID.test(id) ? `/song/${id}` : null;
}

/** Expo router ka hook: aaya path song link ho to song screen ka route, warna waisa hi. */
export function redirectSystemPath({ path }: { path: string; initial: boolean }): string {
  try {
    // Scheme + host hatao: "https://host/a/b?x" -> "/a/b?x", "audioapp://song/1" -> "song/1".
    let rest = path.replace(/^[a-z][a-z0-9+.-]*:\/\//i, (scheme) =>
      /^https?:\/\//i.test(scheme) ? "" : "/",
    );
    if (/^https?:\/\//i.test(path)) rest = rest.replace(/^[^/?#]*/, "");

    const [pathPart, queryPart = ""] = rest.split("#")[0].split("?");
    const segments = pathPart.split("/").filter(Boolean);

    if (segments[0] === "song" || segments[0] === "songs") {
      const route = songRoute(segments[1]);
      if (route) return route;
    }

    if (segments[0] === "home") {
      const match = queryPart.match(/(?:^|&)song=([^&]+)/);
      const route = songRoute(match?.[1]);
      if (route) return route;
    }
  } catch {
    // Baaki expo-router ke normal tareeke se.
  }
  return path;
}
