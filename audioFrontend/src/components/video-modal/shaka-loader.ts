// any use karo - shaka-player ke type namespace ki gadbad se bachne ke liye
// eslint-disable-next-line @typescript-eslint/no-explicit-any
let shakaCache: any = null;

// eslint-disable-next-line @typescript-eslint/no-explicit-any
export async function loadShaka(): Promise<any> {
  if (shakaCache) return shakaCache;
  // shaka-player UMD / namespace build hai; any ki tarah import
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const mod = await import("shaka-player" as any);
  shakaCache = mod.default ?? mod;
  return shakaCache;
}
