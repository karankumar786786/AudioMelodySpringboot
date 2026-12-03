/** Player bar ke right side ke buttons. */
"use client";

import React from "react";
import { Mic2, ListMusic, TvMinimalPlay, Sparkles } from "lucide-react";
import { useStore } from "@tanstack/react-store";
import { playerStore, playerActions } from "@/store/player.store";
import { type PlayerSong } from "@/lib/player-utils";
import { toast } from "sonner";
import { useAppDispatch, useAppSelector } from "@/store/hooks";
import { toggleModal } from "@/store/slices/uiSlice";
import { PlayerTooltip } from "./PlayerTooltip";
import { PlayerVolumeSlider } from "./PlayerVolumeSlider";
import { PlayerMoreMenu } from "./PlayerMoreMenu";
import { PlayerQualitySelector, type QualityTrack } from "./PlayerQualitySelector";

/** PlayerRightControls ke props. */
interface PlayerRightControlsProps {
  currentSong: PlayerSong;
  isLyricsOpen: boolean;
  showQueuePanel?: boolean;
  setShowQueuePanel?: React.Dispatch<React.SetStateAction<boolean>>;
  showEqualizerModal?: boolean;
  setShowEqualizerModal?: React.Dispatch<React.SetStateAction<boolean>>;
  setShowSleepTimerModal?: React.Dispatch<React.SetStateAction<boolean>>;
  sleepTimerMode?: "minutes" | "end_of_track" | null;
  selectedQuality: "auto" | number;
  qualityTracks: QualityTrack[];
  volume: number;
  isMuted: boolean;
  isBassBoostEnabled?: boolean;
  toggleBassBoost?: () => void;
  isSpatialAudioEnabled?: boolean;
  toggleSpatialAudio?: () => void;
  currentTime?: number;
  bufferedTime?: number;
  onOpenShare?: () => void;
}

export const PlayerRightControls: React.FC<PlayerRightControlsProps> = ({
  currentSong,
  isLyricsOpen,
  showQueuePanel,
  setShowQueuePanel,
  showEqualizerModal,
  setShowEqualizerModal,
  setShowSleepTimerModal,
  sleepTimerMode,
  selectedQuality,
  qualityTracks,
  volume,
  isMuted,
  isBassBoostEnabled = false,
  toggleBassBoost = () => {},
  isSpatialAudioEnabled = false,
  toggleSpatialAudio = () => {},
  currentTime = 0,
  bufferedTime = 0,
  onOpenShare,
}) => {
  const dispatch = useAppDispatch();
  const activeModal = useAppSelector((s) => s.ui.activeModal);
  const isQueueOpen = showQueuePanel ?? (activeModal === "queue");
  const hasLyrics = useStore(playerStore, (s) => s.hasLyrics);
  const hasFullVideo = Boolean(
    currentSong.fullVideoKey || (currentSong as any).full_video_key,
  );

  return (
    <div className="flex items-center justify-end gap-1.5 sm:gap-2 md:gap-2.5 w-[34%] md:w-[38%] max-w-100">
      {/* Poora video button */}
      <PlayerTooltip
        content={hasFullVideo ? "Watch Full Video" : "Watch Full Video (Not available)"}
        shortcut={hasFullVideo ? "V" : undefined}
      >
        <button
          type="button"
          disabled={!hasFullVideo}
          onClick={() => {
            if (!hasFullVideo) {
              toast.info("Video unavailable", {
                description: "Music video is not available for this track.",
              });
              return;
            }
            playerActions.openFullVideo();
          }}
          className={`p-1.5 rounded-md transition-colors ${
            hasFullVideo
              ? "text-zinc-400 hover:text-white hover:bg-[#282828] cursor-pointer"
              : "text-zinc-600 opacity-40 cursor-not-allowed hover:text-zinc-600"
          }`}
          aria-label={hasFullVideo ? "Watch Full Video" : "Watch Full Video (Not available)"}
        >
          <TvMinimalPlay size={16} />
        </button>
      </PlayerTooltip>

      {/* Zen mode button (lyrics na hon to band) */}
      <PlayerTooltip
        content={hasLyrics ? "Zen Focus Mode" : "Zen Focus Mode (Lyrics not available)"}
        shortcut={hasLyrics ? "Z" : undefined}
      >
        <button
          type="button"
          disabled={!hasLyrics}
          onClick={() => {
            if (!hasLyrics) return;
            playerActions.toggleZenMode();
          }}
          className={`p-1.5 rounded-md transition-colors ${
            hasLyrics
              ? "text-zinc-400 hover:text-yellow-400 cursor-pointer"
              : "text-zinc-600 opacity-40 cursor-not-allowed hover:text-zinc-600"
          }`}
          aria-label={hasLyrics ? "Zen Focus Mode" : "Zen Focus Mode (Lyrics not available)"}
        >
          <Sparkles size={16} />
        </button>
      </PlayerTooltip>

      {/* Lyrics Button */}
      <PlayerTooltip content="Lyrics" shortcut="L">
        <button
          type="button"
          onClick={() => playerActions.toggleLyrics()}
          className={`p-1.5 rounded-md transition-colors cursor-pointer ${
            isLyricsOpen
              ? "text-primary bg-[#282828]"
              : "text-zinc-400 hover:text-white"
          }`}
          aria-label="Lyrics"
        >
          <Mic2 size={16} />
        </button>
      </PlayerTooltip>

      {/* Queue button */}
      <PlayerTooltip content="Queue" shortcut="Q">
        <button
          type="button"
          data-queue-toggle="true"
          onClick={() => {
            setShowQueuePanel?.((v) => !v);
            dispatch(toggleModal("queue"));
          }}
          className={`p-1.5 rounded-md transition-colors cursor-pointer ${
            isQueueOpen
              ? "text-primary bg-[#282828]"
              : "text-zinc-400 hover:text-white"
          }`}
          aria-label="Queue"
        >
          <ListMusic size={16} />
        </button>
      </PlayerTooltip>

      {/* Quality chunne ka button */}
      <PlayerQualitySelector
        selectedQuality={selectedQuality}
        qualityTracks={qualityTracks}
        onSelectQuality={(q) => playerActions.setSelectedQuality(q)}
      />

      {/* Volume slider aur mute */}
      <PlayerVolumeSlider volume={volume} isMuted={isMuted} />

      {/* 3-dot menu (audio FX, equalizer, sleep timer, speed, share) */}
      <PlayerMoreMenu
        showEqualizerModal={showEqualizerModal}
        setShowEqualizerModal={setShowEqualizerModal}
        setShowSleepTimerModal={setShowSleepTimerModal}
        sleepTimerMode={sleepTimerMode}
        isBassBoostEnabled={isBassBoostEnabled}
        toggleBassBoost={toggleBassBoost}
        isSpatialAudioEnabled={isSpatialAudioEnabled}
        toggleSpatialAudio={toggleSpatialAudio}
        bufferedTime={bufferedTime}
        currentTime={currentTime}
        onOpenShare={onOpenShare}
      />
    </div>
  );
};


