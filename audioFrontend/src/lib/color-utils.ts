/**
 * Gaane ki image ke main rang se ek gehra, contrast wala background rang banao ya nikalo -
 * Spotify ke "Now Playing" background jaisa.
 */

/**
 * HSL rang ko hex (#rrggbb) me badlo.
 */
export function hslToHex(h: number, s: number, l: number): string {
  l /= 100;
  const a = (s * Math.min(l, 1 - l)) / 100;
  const f = (n: number) => {
    const k = (n + h / 30) % 12;
    const color = l - a * Math.max(Math.min(k - 3, 9 - k, 1), -1);
    return Math.round(255 * color)
      .toString(16)
      .padStart(2, "0");
  };
  return `#${f(0)}${f(8)}${f(4)}`;
}

// Text ka hash bana ke chamakdaar HEX rang (kabhi gandla kaala nahi) - fallback
export function stringToSolidDarkColor(str: string): string {
  if (!str) return "#1e3a8a";
  let hash = 0;
  for (let i = 0; i < str.length; i++) {
    hash = str.charCodeAt(i) + ((hash << 5) - hash);
  }
  const hue = Math.abs(hash) % 360;
  return hslToHex(hue, 75, 26);
}

/**
 * RGB rang ko HSL me badlo
 */
function rgbToHsl(r: number, g: number, b: number) {
  r /= 255;
  g /= 255;
  b /= 255;
  const max = Math.max(r, g, b);
  const min = Math.min(r, g, b);
  let h = 0;
  let s = 0;
  const l = (max + min) / 2;

  if (max !== min) {
    const d = max - min;
    s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
    switch (max) {
      case r:
        h = (g - b) / d + (g < b ? 6 : 0);
        break;
      case g:
        h = (b - r) / d + 2;
        break;
      case b:
        h = (r - g) / d + 4;
        break;
    }
    h /= 6;
  }

  return { h: Math.round(h * 360), s: Math.round(s * 100), l: Math.round(l * 100) };
}

/** Ek rang ka bucket: kitne pixels aur unka jod. */
type Bucket = { count: number; r: number; g: number; b: number };

/**
 * Chamak ka score SIRF barabar wale main rangon me se chunne ke liye -
 * kitne pixels hain usse upar kabhi nahi. Gehre / beech ke rangeen tones ko pasand karta hai taaki
 * upar ke kuch main rangon me se sabse bhara hua rang chune, jaise
 * Spotify ka background saaf art ka hi rang hota hai, koi alag-thalag rang nahi.
 */
function vibrancyScore(bucket: Bucket): number {
  const { r, g, b } = bucket;
  const maxChannel = Math.max(r, g, b);
  const minChannel = Math.min(r, g, b);
  const saturation = maxChannel > 0 ? (maxChannel - minChannel) / maxChannel : 0;
  const lightness = (maxChannel + minChannel) / 2 / 255; // 0..1

  const saturationWeight = 1 + saturation * 3.0;

  let darknessWeight: number;
  if (lightness <= 0.4) {
    darknessWeight = 1.0;
  } else {
    const overshoot = (lightness - 0.4) / 0.6;
    darknessWeight = Math.max(0.2, 1 - overshoot * overshoot);
  }

  return saturationWeight * darknessWeight;
}

/**
 * Asli majority rang chuno: buckets ko pixels ki ginti se sort karo,
 * sabse zyada wale kuch chuno, aur chamak sirf
 * UNHI me se chunne ke liye - taaki result hamesha image me sach me
 * bahut saara dikhne wala rang ho, koi ikka-dukka rangeen pixel nahi.
 */
function pickMajorityColor(buckets: Record<string, Bucket>): Bucket | null {
  const all = Object.values(buckets);
  if (all.length === 0) return null;

  all.sort((a, b) => b.count - a.count);

  const topCount = all[0].count;
  // Shortlist: sabse bada bucket, aur har wo bucket jo
  // sabse bade ka kam se kam 60% ho (yaani sach me
  // main rang ka daavedar, chhota accent nahi).
  const shortlist = all.filter((bucket) => bucket.count >= topCount * 0.6).slice(0, 6);

  let best = shortlist[0];
  let bestScore = -Infinity;
  shortlist.forEach((bucket) => {
    const score = vibrancyScore(bucket);
    if (score > bestScore) {
      bestScore = score;
      best = bucket;
    }
  });

  return best;
}

/**
 * Gaane ki image se gehra, contrast wala main rang nikalo,
 * Spotify ke Now Playing background jaisa.
 */
export async function getSolidBgFromImage(
  imageUrl?: string | null,
  fallbackKey?: string
): Promise<string> {
  const fallbackColor = stringToSolidDarkColor(fallbackKey || "default");
  if (!imageUrl || typeof window === "undefined") {
    return fallbackColor;
  }

  return new Promise((resolve) => {
    const img = new Image();
    img.crossOrigin = "anonymous";

    const timeout = setTimeout(() => {
      resolve(fallbackColor);
    }, 1500);

    img.onload = () => {
      clearTimeout(timeout);
      try {
        const canvas = document.createElement("canvas");
        const ctx = canvas.getContext("2d", { willReadFrequently: true });
        if (!ctx) {
          resolve(fallbackColor);
          return;
        }

        canvas.width = 64;
        canvas.height = 64;
        ctx.drawImage(img, 0, 0, 64, 64);

        const imageData = ctx.getImageData(0, 0, 64, 64);
        const data = imageData.data;

        // Do histograms: ek sakht "rangeen" wala (grey jaise pixels nahi)
        // aur ek naram fallback (grey bhi) - agar art zyadatar
        // black-white ho aur sakht wale ko kuch na mile.
        const colorBuckets: Record<string, Bucket> = {};
        const fallbackBuckets: Record<string, Bucket> = {};

        for (let i = 0; i < data.length; i += 4) {
          const r = data[i];
          const g = data[i + 1];
          const b = data[i + 2];
          const a = data[i + 3];

          if (a < 128) continue;

          const sum = r + g + b;
          // Dono me lagbhag kaale / safed chhodo
          if (sum < 30 || (r > 240 && g > 240 && b > 240)) continue;

          const maxChannel = Math.max(r, g, b);
          const minChannel = Math.min(r, g, b);
          const saturation = maxChannel > 0 ? (maxChannel - minChannel) / maxChannel : 0;

          // 16-step quantization
          const qR = Math.floor(r / 16) * 16 + 8;
          const qG = Math.floor(g / 16) * 16 + 8;
          const qB = Math.floor(b / 16) * 16 + 8;
          const key = `${qR},${qG},${qB}`;

          if (!fallbackBuckets[key]) {
            fallbackBuckets[key] = { count: 0, r: qR, g: qG, b: qB };
          }
          fallbackBuckets[key].count += 1;

          // Sakht histogram: thoda asli rang chahiye (feeke grey nahi)
          if (saturation < 0.15) continue;

          if (!colorBuckets[key]) {
            colorBuckets[key] = { count: 0, r: qR, g: qG, b: qB };
          }
          colorBuckets[key].count += 1;
        }

        const majorityBucket = pickMajorityColor(colorBuckets) || pickMajorityColor(fallbackBuckets);

        if (!majorityBucket) {
          resolve(fallbackColor);
          return;
        }

        const { r: majR, g: majG, b: majB } = majorityBucket;
        const hsl = rgbToHsl(majR, majG, majB);

        // Spotify jaisa solid background: gehra chamakdaar rang
        // jispe safed lyrics saaf dikhein, gandla grey nahi.
        let targetLightness: number;
        if (hsl.l < 18) {
          targetLightness = Math.round(hsl.l * 1.3 + 22);
        } else if (hsl.l <= 48) {
          targetLightness = Math.max(24, hsl.l);
        } else {
          const saturationFactor = hsl.s / 100;
          const pulledDown = 48 - (hsl.l - 48) * 0.4;
          targetLightness = Math.round(pulledDown * (0.7 + saturationFactor * 0.3));
        }

        targetLightness = Math.min(42, Math.max(22, targetLightness));
        const targetSaturation = Math.min(92, Math.max(68, hsl.s));
        const hexColor = hslToHex(hsl.h, targetSaturation, targetLightness);
        resolve(hexColor);
      } catch {
        resolve(fallbackColor);
      }
    };

    img.onerror = () => {
      clearTimeout(timeout);
      resolve(fallbackColor);
    };

    // cors query param jodo - <img> tags ke disk cache se takrav (tainted canvas) na ho
    const safeUrl = imageUrl.includes("?")
      ? `${imageUrl}&cors=1`
      : `${imageUrl}?cors=1`;
    img.src = safeUrl;
  });
}