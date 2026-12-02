/** Sleep timer: kuch minute baad (ya gaana khatam hone par) music rok do. */
/** Sleep timer ki wo value jiska matlab "abhi wala gaana khatam ho tab ruko". */
export const SLEEP_AT_END_OF_TRACK = -1;

/** Pure (sirf input se output): sleep timer "gaana khatam hone par" pe set hai to true. */
export function isEndOfTrackSleep(sleepTimer: number | null | undefined): boolean {
  return sleepTimer === SLEEP_AT_END_OF_TRACK;
}

/**
 * Minute wala sleep timer. "Gaana khatam hone par" (-1) timeout nahi hai: use
 * gaana-khatam wala logic check karta hai, isliye `set(-1)` sirf chal rahi ginti band karta hai.
 */
export class SleepTimer {
  private timeout: ReturnType<typeof setTimeout> | null = null;

  /** Timer lagao: minutes > 0 = itni der baad callback; baaki (null / -1) = sirf purana timer band. */
  public set(minutes: number | null, onFire: (minutes: number) => void): void {
    this.clear();
    if (typeof minutes === "number" && minutes > 0) {
      this.timeout = setTimeout(() => {
        this.timeout = null;
        onFire(minutes);
      }, minutes * 60 * 1000);
    }
  }

  /** Chal raha timer band. */
  public clear(): void {
    if (this.timeout) {
      clearTimeout(this.timeout);
      this.timeout = null;
    }
  }
}
