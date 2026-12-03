/** player/zen-focus folder ke types. */
import type { TranscriptionEntry } from "../hooks/useLyrics";

/** ZenFocusOverlay ke props. */
export interface ZenFocusOverlayProps {
  analyser?: AnalyserNode | null;
  currentTime: number;
  duration: number;
  solidBgColor: string;
  onSeek: (time: number) => void;
  transcriptions?: TranscriptionEntry[];
  plainLyrics?: string | null;
  isLoading?: boolean;
  buffered?: number;
}
