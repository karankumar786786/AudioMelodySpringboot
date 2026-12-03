/** video-modal folder ke types. */
export interface FullVideoModalProps {
  /** Shaka ka HLS URL, jaise https://…/videos/<songId>/master.m3u8 */
  hlsUrl: string;
  dashUrl?: string;
  title: string;
  artistName: string;
  posterUrl?: string;
  songId?: string;
  /** Kholte waqt audio player ka time (sync ke liye) */
  initialTime?: number;
  onClose: (finalTime?: number) => void;
}

/** QualityLevel ka shape. */
export interface QualityLevel {
  label: string;
  bandwidth: number;
  height: number;
}
