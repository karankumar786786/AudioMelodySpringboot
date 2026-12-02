/** ImageKit (image / video CDN) ke URL banane ke helpers. */
const IMAGEKIT_URL_ENDPOINT = "https://ik.imagekit.io/hc29ms4ul";

/**
 * Key (ya poora ImageKit URL) ko ImageKit ka encoded path banao, jaise "/songs/my%20cover.jpg".
 * - Poora ImageKit URL ho: endpoint id aur purana "/tr:..." transformation hata ke sirf path.
 * - Bahar ka (non-ImageKit) URL ho, ya URL parse na ho: null (caller key waisi hi lautata hai).
 * - Har path segment encodeURIComponent se (spaces wagairah safe).
 */
function encodeImageKitPath(key: string): string | null {
  let pathKey = key;

  if (pathKey.startsWith("http://") || pathKey.startsWith("https://")) {
    if (!pathKey.includes("ik.imagekit.io")) {
      return null;
    }
    try {
      const urlObj = new URL(pathKey);
      let pathname = urlObj.pathname;
      const endpointId = IMAGEKIT_URL_ENDPOINT.replace("https://ik.imagekit.io", "");
      if (endpointId && pathname.startsWith(endpointId)) {
        pathname = pathname.slice(endpointId.length);
      }
      // Pehle se laga path wala transformation (jaise /tr:.../) hatao
      pathname = pathname.replace(/\/tr:[^\/]+/, "");
      pathKey = pathname;
    } catch {
      return null;
    }
  }

  // Shuru ka "/" hatao, phir har hissa encode karke "/" se jodo
  const cleanKey = pathKey.startsWith("/") ? pathKey.slice(1) : pathKey;
  return (
    "/" +
    cleanKey
      .split("/")
      .map((segment) => encodeURIComponent(segment))
      .join("/")
  );
}

/** Image ke transformations (size, quality, blur, crop...). */
export type ImageTransformation = {
  width?: number;
  height?: number;
  quality?: number;
  format?: "auto" | "webp" | "jpg" | "png" | "mp4";
  blur?: number;
  focus?: "auto" | "face" | "center" | "top" | "left" | "right" | "bottom";
  crop?: "at_max" | "at_least" | "force" | "pad_resize" | "pad_extract";
  aspectRatio?: string; // jaise "1-1", "16-9"
};

/**
 * Key se poora ImageKit image URL banao, size / quality wale transformations ke saath.
 * Web app jaisa hi - transformations URL ke ?tr= query me jaate hain.
 * Poora ImageKit URL diya ho to uska path nikaal ke naye transformations lagata hai.
 */
export function getImageUrl(
  key?: string | null,
  transformations: ImageTransformation = {},
): string | undefined {
  if (!key) return undefined;

  const encodedPath = encodeImageKitPath(key);
  // null = bahar ka (non-ImageKit) URL ya galat URL - waisa hi lautao
  if (encodedPath === null) return key;

  const {
    width,
    height,
    quality = 80,
    format = "auto",
    blur,
    focus,
    crop,
    aspectRatio,
  } = transformations;

  const tr: string[] = [];

  // Size
  if (width) tr.push(`w-${width}`);
  if (height) tr.push(`h-${height}`);

  // Aspect ratio
  if (aspectRatio) tr.push(`ar-${aspectRatio}`);

  // Crop / fit mode
  if (crop === "pad_resize") {
    tr.push("cm-pad_resize");
    tr.push("bg-000000"); // padding me kaala background
  } else if (crop) {
    tr.push(`c-${crop}`);
  } else if (!focus && !aspectRatio) {
    tr.push("c-at_max");
  }

  // Focus
  if (focus) tr.push(`fo-${focus}`);

  // Quality aur format
  if (quality) tr.push(`q-${quality}`);
  if (format) tr.push(`f-${format}`);

  // Effects
  if (blur) tr.push(`bl-${blur}`);

  const transformationQuery = tr.length > 0 ? `?tr=${tr.join(",")}` : "";

  return `${IMAGEKIT_URL_ENDPOINT}${encodedPath}${transformationQuery}`;
}

/** Video ke transformations. */
export type VideoTransformation = {
  width?: number;
  height?: number;
  quality?: number;
  aspectRatio?: string;
  format?: "mp4" | "webm" | "auto";
};

/**
 * ImageKit video URL banao (video wale transformations ke saath).
 */
export function getVideoUrl(
  key?: string | null,
  transformations: VideoTransformation = {},
): string | undefined {
  if (!key) return undefined;

  const encodedPath = encodeImageKitPath(key);
  // null = bahar ka (non-ImageKit) URL ya galat URL - waisa hi lautao
  if (encodedPath === null) return key;

  const { width, height, quality, format, aspectRatio } = transformations;
  const tr: string[] = [];

  if (width) tr.push(`w-${width}`);
  if (height) tr.push(`h-${height}`);
  if (aspectRatio) tr.push(`ar-${aspectRatio}`);
  if (quality) tr.push(`q-${quality}`);
  if (format && format !== "auto") tr.push(`f-${format}`);

  // Transformations hon to wahi; warna ?tr=orig - seedha asli video (200 OK) chale
  const transformationQuery = tr.length > 0 ? `?tr=${tr.join(",")}` : "?tr=orig";

  return `${IMAGEKIT_URL_ENDPOINT}${encodedPath}${transformationQuery}`;
}

/**
 * ImageKit ka ABR / HLS URL (net ke hisaab se quality badalne wala video).
 * ImageKit master HLS yahan deta hai: {endpoint}/{video_path}/ik-master.m3u8?tr=sr-360_480_720
 */
export function getVideoABRUrl(
  key?: string | null,
  resolutions: string = "360_480_720",
): string | undefined {
  if (!key) return undefined;

  const encodedPath = encodeImageKitPath(key);
  // null = bahar ka (non-ImageKit) URL ya galat URL - waisa hi lautao
  if (encodedPath === null) return key;

  return `${IMAGEKIT_URL_ENDPOINT}${encodedPath}/ik-master.m3u8?tr=sr-${resolutions}`;
}

