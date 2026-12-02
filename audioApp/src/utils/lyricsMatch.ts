/**
 * Algolia song hits me lyrics match wale helpers.
 *
 * Song record me `lyrics` field hai jo search hota hai par wapas nahi aata;
 * Algolia uski jagah chhota `_snippetResult.lyrics` deta hai. Hum use tabhi dikhate hain
 * jab query lyrics se mili ho aur title / artist se poori na mili ho,
 * taaki row batave ki ye result *kyun* aaya.
 */

export const LYRICS_SNIPPET_PARAMS = {
  attributesToRetrieve: ["*", "-lyrics"],
  attributesToSnippet: ["lyrics:12"],
  snippetEllipsisText: "…",
};

/** Field kitna mila. */
type MatchLevel = "none" | "partial" | "full";

/** Algolia highlight se match level. */
function level(field: any): MatchLevel {
  return field?.matchLevel ?? "none";
}

/** Snippet (Algolia ke `<em>` tags ke saath) lautao, ya undefined. */
export function extractLyricsMatch(hit: any): string | undefined {
  const snippet = hit?._snippetResult?.lyrics;
  if (!snippet || level(snippet) === "none" || typeof snippet.value !== "string") {
    return undefined;
  }
  const hl = hit._highlightResult || {};
  if (level(hl.title) === "full" || level(hl.artistName) === "full" || level(hl.name) === "full") {
    return undefined;
  }
  const value = snippet.value.replace(/\s*\n\s*/g, " / ").trim();
  return value || undefined;
}

/** Text ka ek hissa: highlighted hai ya nahi. */
export interface HighlightPart {
  text: string;
  highlighted: boolean;
}

/** Highlight text ko `<em>` tags pe todo (highlighted / normal hisse); baaki HTML hatao. */
export function splitHighlight(value: string): HighlightPart[] {
  const parts: HighlightPart[] = [];
  const re = /<em>(.*?)<\/em>/g;
  let last = 0;
  let m: RegExpExecArray | null;
  const clean = (s: string) => s.replace(/<[^>]+>/g, "");
  while ((m = re.exec(value)) !== null) {
    if (m.index > last) parts.push({ text: clean(value.slice(last, m.index)), highlighted: false });
    parts.push({ text: clean(m[1]), highlighted: true });
    last = m.index + m[0].length;
  }
  if (last < value.length) parts.push({ text: clean(value.slice(last)), highlighted: false });
  return parts.filter((p) => p.text);
}
