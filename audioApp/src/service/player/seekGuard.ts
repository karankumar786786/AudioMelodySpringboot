/** Seek guard: seek ke beech seek bar ko idhar-udhar kudne se bachana. */
/** Native time seek target se itne second ke andar ho to "pahunch gaya" maano. */
const SEEK_ARRIVAL_TOLERANCE_SECONDS = 2.5;
/** seekTo() poora hone ke baad itna time beet jaaye to native time maan hi lo. */
const SEEK_SETTLE_MS = 400;
/** Itni der me seek poora na ho to guard chhod do. */
const SEEK_GUARD_TIMEOUT_MS = 1500;

/**
 * Pure: native position dekh ke batao ki seek poora hua ya nahi.
 */
export function isSeekSettled(params: {
  reportedTime: number;
  targetTime: number;
  seekResolved: boolean;
  msSinceResolve: number;
}): boolean {
  const diff = Math.abs(params.reportedTime - params.targetTime);
  return (
    params.seekResolved &&
    (diff <= SEEK_ARRIVAL_TOLERANCE_SECONDS || params.msSinceResolve > SEEK_SETTLE_MS)
  );
}

/**
 * Seek chal raha ho tab purane native time updates rok do, taaki seek bar
 * player ke pahunchne se pehle purani position pe wapas na kude.
 */
export class SeekGuard {
  private seeking = false;
  private targetTime: number | null = null;
  private resolved = false;
  private resolvedTimestamp = 0;
  private currentSeekId = 0;
  private timeout: ReturnType<typeof setTimeout> | null = null;

  /** Abhi seek chal raha hai? */
  public get isSeeking(): boolean {
    return this.seeking;
  }

  /** Naye seek ka guard shuru karo; uska id lautao (purane seek ke late jawab pehchanne ke liye). */
  public begin(targetTime: number): number {
    const seekId = ++this.currentSeekId;
    this.seeking = true;
    this.targetTime = targetTime;
    this.resolved = false;
    this.resolvedTimestamp = 0;

    if (this.timeout) {
      clearTimeout(this.timeout);
    }
    this.timeout = setTimeout(() => {
      if (this.currentSeekId === seekId) {
        this.seeking = false;
        this.targetTime = null;
        this.resolved = false;
        this.timeout = null;
      }
    }, SEEK_GUARD_TIMEOUT_MS);
    return seekId;
  }

  /** Native seekTo() poora hua (sirf isi id ke liye). */
  public markResolved(seekId: number): void {
    if (this.currentSeekId === seekId) {
      this.resolved = true;
      this.resolvedTimestamp = Date.now();
    }
  }

  /** Seek fail - guard hatao (sirf isi id ke liye). */
  public fail(seekId: number): void {
    if (this.currentSeekId === seekId) {
      this.clear();
    }
  }

  /**
   * `reportedTime` UI ko dikhana hai to true.
   * Seek chal raha ho to seek poora hone tak false.
   */
  public acceptTime(reportedTime: number): boolean {
    if (!this.seeking || this.targetTime === null) return true;
    const msSinceResolve =
      this.resolvedTimestamp > 0 ? Date.now() - this.resolvedTimestamp : 0;
    if (
      isSeekSettled({
        reportedTime,
        targetTime: this.targetTime,
        seekResolved: this.resolved,
        msSinceResolve,
      })
    ) {
      this.clear();
      return true;
    }
    return false;
  }

  /** Guard aur timer saaf. */
  public clear(): void {
    this.seeking = false;
    this.targetTime = null;
    this.resolved = false;
    if (this.timeout) {
      clearTimeout(this.timeout);
      this.timeout = null;
    }
  }
}
