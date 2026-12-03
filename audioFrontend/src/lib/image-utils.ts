/** ImageKit URLs banane ke helpers. */
const IMAGEKIT_URL_ENDPOINT = "https://ik.imagekit.io/hc29ms4ul";

export type ImageTransformation = {
  width?: number;
  height?: number;
  quality?: number;
  format?: "auto" | "webp" | "jpg" | "png" | "mp4";
  blur?: number;
  focus?: "auto" | "face" | "center" | "top" | "left" | "right" | "bottom";
  crop?: "at_max" | "at_least" | "force" | "pad_resize" | "pad_extract";
  aspectRatio?: string; // e.g., "1-1", "16-9"
};

/**
 * Key se poora ImageKit image URL (size / quality ke saath).
 */
export function getImageUrl(
  key: string | undefined | null,
  transformations: ImageTransformation = {},
): string | undefined {
  if (!key) return undefined;

  // Poora URL pehle se ho to wahi
  if (key.startsWith("http")) return key;

  // Shuru me / ho aur har hissa encode (spaces safe)
  const cleanKey = key.startsWith("/") ? key.slice(1) : key;
  const encodedPath = "/" + cleanKey.split("/").map((segment) => encodeURIComponent(segment)).join("/");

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

  // Dimensions
  if (width) tr.push(`w-${width}`);
  if (height) tr.push(`h-${height}`);

  // Aspect Ratio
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

export type VideoTransformation = {
  width?: number;
  height?: number;
  quality?: number;
  aspectRatio?: string;
  format?: "mp4" | "webm" | "auto";
};

/**
 * ImageKit video URL banao.
 */
export function getVideoUrl(
  key: string | undefined | null,
  transformations: VideoTransformation = {},
): string | undefined {
  if (!key) return undefined;

  // Poora URL pehle se ho to wahi
  if (key.startsWith("http")) return key;

  // Shuru me / ho aur har hissa encode (spaces safe)
  const cleanKey = key.startsWith("/") ? key.slice(1) : key;
  const encodedPath = "/" + cleanKey.split("/").map((segment) => encodeURIComponent(segment)).join("/");

  const { width, height, quality, format, aspectRatio } = transformations;

  const tr: string[] = [];

  if (width) tr.push(`w-${width}`);
  if (height) tr.push(`h-${height}`);
  if (aspectRatio) tr.push(`ar-${aspectRatio}`);
  if (quality) tr.push(`q-${quality}`);
  if (format && format !== "auto") tr.push(`f-${format}`);

  // Transformations hon to wahi; warna ?tr=orig - asli video seedha
  const transformationQuery = tr.length > 0 ? `?tr=${tr.join(",")}` : "?tr=orig";

  return `${IMAGEKIT_URL_ENDPOINT}${encodedPath}${transformationQuery}`;
}

/**
 * ImageKit ka ABR / HLS URL (net ke hisaab se quality).
 * ImageKit master HLS yahan deta hai: {endpoint}/{video_path}/ik-master.m3u8?tr=sr-360_480_720
 * Isse net ke hisaab se quality apne aap badalti hai.
 */
export function getVideoABRUrl(
  key: string | undefined | null,
  resolutions: string = "360_480_720",
): string | undefined {
  if (!key) return undefined;

  // Poora URL (ImageKit ka nahi) ho to waisa hi
  if (key.startsWith("http")) return key;

  const cleanKey = key.startsWith("/") ? key.slice(1) : key;
  const encodedPath =
    "/" +
    cleanKey
      .split("/")
      .map((segment) => encodeURIComponent(segment))
      .join("/");

  // ImageKit ka HLS ABR path aur resolutions
  return `${IMAGEKIT_URL_ENDPOINT}${encodedPath}/ik-master.m3u8?tr=sr-${resolutions}`;
}

