/**
 * Browser (IndexedDB) me audio chunks ka cache, LRU limit ke saath
 * HLS audio chunks (.ts / .m4s) browser me rakhta hai taaki dobara bajane pe turant chale.
 */

const DB_NAME = "AudioMelodyAudioCache";
const DB_VERSION = 1;
const STORE_NAME = "audio_segments";

// Zyada se zyada kitna store karein
export const MAX_CACHE_BYTES = 80 * 1024 * 1024; // 80 MB
export const MAX_CACHE_SEGMENTS = 250; // Zyada se zyada 250 chunks

/** IndexedDB me ek chunk ki row. */
interface AudioSegmentRecord {
  url: string;
  data: ArrayBuffer;
  size: number;
  timestamp: number;
  songId?: string;
}

/** Audio chunks ka cache (memory + IndexedDB, LRU). */
class AudioCache {
  private dbPromise: Promise<IDBDatabase | null> | null = null;
  // Abhi bajte gaane ke chunks ka tez memory cache
  private hotMemoryCache: Map<string, ArrayBuffer> = new Map();
  private maxHotMemoryItems = 12;

  private isAvailable(): boolean {
    return typeof window !== "undefined" && typeof indexedDB !== "undefined";
  }

  private async getDB(): Promise<IDBDatabase | null> {
    if (!this.isAvailable()) return null;
    if (this.dbPromise) return this.dbPromise;

    this.dbPromise = new Promise<IDBDatabase | null>((resolve) => {
      try {
        const req = indexedDB.open(DB_NAME, DB_VERSION);

        req.onupgradeneeded = (e) => {
          const db = (e.target as IDBOpenDBRequest).result;
          if (!db.objectStoreNames.contains(STORE_NAME)) {
            const store = db.createObjectStore(STORE_NAME, { keyPath: "url" });
            store.createIndex("timestamp", "timestamp", { unique: false });
          }
        };

        req.onsuccess = () => resolve(req.result);
        req.onerror = () => {
          console.warn("[AudioCache] Failed to open IndexedDB:", req.error);
          resolve(null);
        };
        req.onblocked = () => {
          console.warn("[AudioCache] IndexedDB open blocked");
          resolve(null);
        };
      } catch (err) {
        console.warn("[AudioCache] IndexedDB initialization error:", err);
        resolve(null);
      }
    });

    return this.dbPromise;
  }

  /**
   * URL se chunk lao.
   * Pehle memory cache, phir IndexedDB.
   * LRU ke liye 'aakhri use' time update.
   */
  public async getSegment(url: string): Promise<ArrayBuffer | null> {
    if (!url) return null;

    // 1. Memory cache me mila (0ms)
    if (this.hotMemoryCache.has(url)) {
      return this.hotMemoryCache.get(url)!;
    }

    const db = await this.getDB();
    if (!db) return null;

    return new Promise((resolve) => {
      try {
        const tx = db.transaction(STORE_NAME, "readonly");
        const store = tx.objectStore(STORE_NAME);
        const req = store.get(url);

        req.onsuccess = () => {
          const record = req.result as AudioSegmentRecord | undefined;
          if (record && record.data) {
            // Memory cache me daalo
            this.setHotMemory(url, record.data);
            // IndexedDB me time update (async, LRU ke liye)
            this.touchSegment(url).catch(() => {});
            resolve(record.data);
          } else {
            resolve(null);
          }
        };

        req.onerror = () => resolve(null);
      } catch {
        resolve(null);
      }
    });
  }

  /**
   * Chunk IndexedDB aur memory dono me save.
   * Size / ginti limit paar ho to sabse purane (LRU) hatao.
   */
  public async putSegment(
    url: string,
    data: ArrayBuffer,
    songId?: string,
  ): Promise<void> {
    if (!url || !data) return;

    // Memory me save
    this.setHotMemory(url, data);

    const db = await this.getDB();
    if (!db) return;

    const size = data.byteLength;
    const record: AudioSegmentRecord = {
      url,
      data,
      size,
      timestamp: Date.now(),
      songId,
    };

    try {
      // Jodne se pehle dekho kuch hatana hai kya
      await this.enforceEvictionLimits(db, size);

      const tx = db.transaction(STORE_NAME, "readwrite");
      const store = tx.objectStore(STORE_NAME);
      store.put(record);
    } catch (err) {
      console.warn("[AudioCache] Failed to store segment:", err);
    }
  }

  private setHotMemory(url: string, data: ArrayBuffer) {
    if (this.hotMemoryCache.size >= this.maxHotMemoryItems) {
      const firstKey = this.hotMemoryCache.keys().next().value;
      if (firstKey) this.hotMemoryCache.delete(firstKey);
    }
    this.hotMemoryCache.set(url, data);
  }

  private async touchSegment(url: string): Promise<void> {
    const db = await this.getDB();
    if (!db) return;

    try {
      const tx = db.transaction(STORE_NAME, "readwrite");
      const store = tx.objectStore(STORE_NAME);
      const req = store.get(url);

      req.onsuccess = () => {
        const record = req.result as AudioSegmentRecord | undefined;
        if (record) {
          record.timestamp = Date.now();
          store.put(record);
        }
      };
    } catch {}
  }

  /**
   * LRU size aur ginti ki limit lagao.
   * Limit paas ho to sabse purane chunks hatao.
   */
  private async enforceEvictionLimits(
    db: IDBDatabase,
    incomingBytes: number,
  ): Promise<void> {
    return new Promise((resolve) => {
      try {
        const tx = db.transaction(STORE_NAME, "readwrite");
        const store = tx.objectStore(STORE_NAME);
        const index = store.index("timestamp");

        let totalSize = 0;
        let count = 0;
        const recordsToEvict: string[] = [];

        // Time ke order me cursor (sabse purana pehle)
        const cursorReq = index.openCursor();

        cursorReq.onsuccess = (e) => {
          const cursor = (e.target as IDBRequest<IDBCursorWithValue>).result;
          if (cursor) {
            count++;
            totalSize += cursor.value.size || 0;

            // Limit paar ho to purane ko hatane ke liye mark karo
            if (
              count > MAX_CACHE_SEGMENTS - 20 ||
              totalSize + incomingBytes > MAX_CACHE_BYTES * 0.85
            ) {
              recordsToEvict.push(cursor.value.url);
            }

            cursor.continue();
          } else {
            // Mark kiye hatao
            if (recordsToEvict.length > 0) {
              recordsToEvict.forEach((url) => {
                store.delete(url);
                this.hotMemoryCache.delete(url);
              });
            }
            resolve();
          }
        };

        cursorReq.onerror = () => resolve();
      } catch {
        resolve();
      }
    });
  }

  /**
   * IndexedDB aur memory dono cache poore saaf.
   */
  public async clearCache(): Promise<void> {
    this.hotMemoryCache.clear();
    const db = await this.getDB();
    if (!db) return;

    return new Promise((resolve) => {
      try {
        const tx = db.transaction(STORE_NAME, "readwrite");
        const store = tx.objectStore(STORE_NAME);
        const req = store.clear();

        req.onsuccess = () => resolve();
        req.onerror = () => resolve();
      } catch {
        resolve();
      }
    });
  }

  /**
   * Cache ki ginti aur kitne bytes use hue.
   */
  public async getCacheStats(): Promise<{
    count: number;
    totalSizeBytes: number;
    maxBytes: number;
  }> {
    const db = await this.getDB();
    if (!db) {
      return { count: 0, totalSizeBytes: 0, maxBytes: MAX_CACHE_BYTES };
    }

    return new Promise((resolve) => {
      try {
        const tx = db.transaction(STORE_NAME, "readonly");
        const store = tx.objectStore(STORE_NAME);
        let totalSize = 0;
        let count = 0;

        const cursorReq = store.openCursor();
        cursorReq.onsuccess = (e) => {
          const cursor = (e.target as IDBRequest<IDBCursorWithValue>).result;
          if (cursor) {
            count++;
            totalSize += cursor.value.size || 0;
            cursor.continue();
          } else {
            resolve({
              count,
              totalSizeBytes: totalSize,
              maxBytes: MAX_CACHE_BYTES,
            });
          }
        };
        cursorReq.onerror = () =>
          resolve({ count: 0, totalSizeBytes: 0, maxBytes: MAX_CACHE_BYTES });
      } catch {
        resolve({ count: 0, totalSizeBytes: 0, maxBytes: MAX_CACHE_BYTES });
      }
    });
  }
}

export const audioCache = new AudioCache();
