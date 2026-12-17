/** Player ke saare modals ek jagah. */
"use client";

import React from "react";
import dynamic from "next/dynamic";
import { useAppDispatch, useAppSelector } from "@/store/hooks";
import { closeModal } from "@/store/slices/uiSlice";
import { playerActions } from "@/store/player.store";
import { getImageUrl } from "@/lib/image-utils";
import { getFullVideoHlsUrl, getFullVideoDashUrl, type PlayerSong } from "@/lib/player-utils";
import { PlayerHudOverlay } from "../PlayerHudOverlay";

const PlaylistPickerModal = dynamic(
  () => import("@/components/PlaylistPickerModal").then((m) => m.PlaylistPickerModal),
  { ssr: false },
);
const FullVideoModal = dynamic(
  () => import("@/components/FullVideoModal").then((m) => m.FullVideoModal),
  { ssr: false },
);
const SleepTimerModal = dynamic(
  () => import("../SleepTimerModal").then((m) => m.SleepTimerModal),
  { ssr: false },
);
const EqualizerModal = dynamic(
  () => import("../EqualizerModal").then((m) => m.EqualizerModal),
  { ssr: false },
);
const KeyboardShortcutsModal = dynamic(
  () => import("../KeyboardShortcutsModal").then((m) => m.KeyboardShortcutsModal),
  { ssr: false },
);
const CommandPaletteModal = dynamic(
  () => import("@/components/CommandPaletteModal").then((m) => m.CommandPaletteModal),
  { ssr: false },
);
const ShareSongModal = dynamic(
  () => import("@/components/ShareSongModal").then((m) => m.ShareSongModal),
  { ssr: false },
);
const PlayerQueuePanel = dynamic(
  () => import("../PlayerQueuePanel").then((m) => m.PlayerQueuePanel),
  { ssr: false },
);

/** PlayerModalsPortal ke props. */
export interface PlayerModalsPortalProps {
  currentSong: PlayerSong;
  isPlaying: boolean;
  isFullVideoOpen?: boolean;
  showEqualizerModal?: boolean;
  setShowEqualizerModal?: (show: boolean) => void;
  showSleepTimerModal?: boolean;
  setShowSleepTimerModal?: (show: boolean) => void;
  showShortcutsModal?: boolean;
  setShowShortcutsModal?: (show: boolean) => void;
  isPlaylistModalOpen?: boolean;
  setIsPlaylistModalOpen?: (show: boolean) => void;
  showQueuePanel?: boolean;
  setShowQueuePanel?: (show: boolean) => void;
  showCommandPalette?: boolean;
  setShowCommandPalette?: (show: boolean) => void;
  showShareModal?: boolean;
  setShowShareModal?: (show: boolean) => void;
  webAudio: {
    analyser: AnalyserNode | null;
    gains: number[];
    selectedPreset: string;
    setBandGain: (band: number, val: number) => void;
    applyPreset: (preset: any) => void;
    resetEq: () => void;
    isNormalizationEnabled: boolean;
    toggleNormalization: () => void;
  };
}

export const PlayerModalsPortal: React.FC<PlayerModalsPortalProps> = ({
  currentSong,
  isPlaying,
  isFullVideoOpen = false,
  webAudio,
}) => {
  const dispatch = useAppDispatch();
  const { activeModal, modalPayload } = useAppSelector((s) => s.ui);

  // Video me next/prev se aisa gaana aaya jiska video nahi - modal sahi se band karo,
  // warna "open" flag atka rehta aur agle video wale gaane pe khud khul jaata.
  const hasVideo = Boolean(currentSong.fullVideoKey);
  React.useEffect(() => {
    if (isFullVideoOpen && !hasVideo) playerActions.closeFullVideo();
  }, [isFullVideoOpen, hasVideo]);

  return (
    <>
      {/* Equalizer modal */}
      {activeModal === "equalizer" && (
        <EqualizerModal
          isOpen={true}
          onClose={() => dispatch(closeModal())}
          analyser={webAudio.analyser}
          isPlaying={isPlaying}
          gains={webAudio.gains}
          selectedPreset={webAudio.selectedPreset}
          setBandGain={webAudio.setBandGain}
          applyPreset={webAudio.applyPreset}
          resetEq={webAudio.resetEq}
          isNormalizationEnabled={webAudio.isNormalizationEnabled}
          toggleNormalization={webAudio.toggleNormalization}
        />
      )}

      {/* Sleep timer modal */}
      {activeModal === "sleepTimer" && (
        <SleepTimerModal
          isOpen={true}
          onClose={() => dispatch(closeModal())}
        />
      )}

      {/* Shortcuts modal */}
      {activeModal === "shortcuts" && (
        <KeyboardShortcutsModal
          isOpen={true}
          onClose={() => dispatch(closeModal())}
        />
      )}

      {/* Playlist chunne ka modal */}
      {activeModal === "playlistPicker" && (
        <PlaylistPickerModal
          isOpen={true}
          onClose={() => dispatch(closeModal())}
          songId={modalPayload?.songId ?? currentSong.id}
          songTitle={modalPayload?.songTitle ?? currentSong.title}
        />
      )}

      {/* Poora video modal */}
      {isFullVideoOpen && (currentSong.fullVideoKey) && (
        <FullVideoModal
          songId={currentSong.id}
          hlsUrl={getFullVideoHlsUrl(currentSong)!}
          dashUrl={getFullVideoDashUrl(currentSong)}
          title={currentSong.title}
          artistName={currentSong.artistName}
          posterUrl={getImageUrl(currentSong.imageKey, { width: 1280, height: 720, aspectRatio: "16-9" }) || undefined}
          onClose={() => playerActions.closeFullVideo()}
        />
      )}

      {/* Queue Drawer */}
      {activeModal === "queue" && (
        <PlayerQueuePanel
          open={true}
          onClose={() => dispatch(closeModal())}
        />
      )}

      {/* Command palette (jaldi search) */}
      {activeModal === "commandPalette" && (
        <CommandPaletteModal
          isOpen={true}
          onClose={() => dispatch(closeModal())}
        />
      )}

      {/* Volume / seek ka tairta message */}
      <PlayerHudOverlay />

      {/* Share story card modal */}
      {activeModal === "shareSong" && (
        <ShareSongModal
          isOpen={true}
          onClose={() => dispatch(closeModal())}
          song={modalPayload?.song ?? currentSong}
        />
      )}
    </>
  );
};
