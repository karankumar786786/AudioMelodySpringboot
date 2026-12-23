/** Keyboard shortcuts ki list ka popover card. */
"use client";

import React from "react";
import { Keyboard } from "lucide-react";
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from "@/components/ui/popover";

/** KeyboardShortcutsModal ke props. */
interface KeyboardShortcutsModalProps {
  isOpen: boolean;
  onOpenChange: (open: boolean) => void;
  trigger: React.ReactNode;
}

/** ShortcutItem ka shape. */
interface ShortcutItem {
  keys: string[];
  label: string;
}

/** ShortcutCategory ka shape. */
interface ShortcutCategory {
  category: string;
  items: ShortcutItem[];
}

const SHORTCUT_GROUPS: ShortcutCategory[] = [
  {
    category: "Playback",
    items: [
      { keys: ["Space", "K"], label: "Play / Pause" },
      { keys: ["Ctrl", "→"], label: "Next track" },
      { keys: ["Ctrl", "←"], label: "Previous track" },
      { keys: ["→"], label: "Seek forward 10 seconds" },
      { keys: ["←"], label: "Seek rewind 10 seconds" },
      { keys: ["0 - 9"], label: "Jump to percentage (0% - 90%)" },
    ],
  },
  {
    category: "Volume & Sound",
    items: [
      { keys: ["M"], label: "Mute / Unmute" },
      { keys: ["↑"], label: "Increase volume 5%" },
      { keys: ["↓"], label: "Decrease volume 5%" },
      { keys: ["Scroll Wheel"], label: "Adjust volume on slider" },
    ],
  },
  {
    category: "Search & Navigation",
    items: [
      { keys: ["⌘ / Ctrl", "K"], label: "Quick-Search Command Palette" },
      { keys: ["/"], label: "Focus search / Open palette" },
    ],
  },
  {
    category: "Panels & Views",
    items: [
      { keys: ["V"], label: "Watch Full Video (if available)" },
      { keys: ["L"], label: "Spotify Synced Lyrics" },
      { keys: ["Q"], label: "Queue Drawer" },
      { keys: ["E"], label: "Equalizer & Visualizer" },
      { keys: ["R"], label: "Resync lyrics scroll" },
      { keys: ["?"], label: "Toggle keyboard shortcuts" },
      { keys: ["Esc"], label: "Close active modal / panel" },
    ],
  },
];

export const KeyboardShortcutsModal: React.FC<KeyboardShortcutsModalProps> = ({
  isOpen,
  onOpenChange,
  trigger,
}) => {
  return (
    <Popover open={isOpen} onOpenChange={onOpenChange}>
      <PopoverTrigger asChild>{trigger}</PopoverTrigger>
      <PopoverContent
        align="end"
        side="bottom"
        sideOffset={10}
        className="flex flex-col w-80 sm:w-96 max-h-[min(70vh,calc(100vh-88px))] bg-zinc-950/95 border border-white/10 backdrop-blur-xl p-3 shadow-2xl rounded-xl"
      >
        {/* Header */}
        <div className="flex items-center gap-2 pb-2.5 mb-1 border-b border-white/10 shrink-0">
          <Keyboard size={16} className="text-primary shrink-0" />
          <div className="min-w-0">
            <h3 className="text-sm font-bold text-white tracking-tight leading-tight">
              Keyboard Shortcuts
            </h3>
            <p className="text-[11px] text-zinc-400">
              Control your music playback effortlessly
            </p>
          </div>
        </div>

        {/* Shortcuts ki list (scroll) */}
        <div className="flex-1 min-h-0 overflow-y-auto overscroll-contain pr-2">
          <div className="space-y-4 py-1.5">
            {SHORTCUT_GROUPS.map((group) => (
              <div key={group.category} className="space-y-1.5">
                <h4 className="text-[10px] font-bold text-primary uppercase tracking-wider px-1">
                  {group.category}
                </h4>
                <div className="space-y-0.5">
                  {group.items.map((item) => (
                    <div
                      key={item.label}
                      className="flex items-center justify-between py-1 px-1.5 rounded-md hover:bg-white/5 transition-colors gap-2"
                    >
                      <span className="text-xs font-medium text-zinc-300 truncate">
                        {item.label}
                      </span>
                      <div className="flex items-center gap-1 shrink-0">
                        {item.keys.map((k) => (
                          <kbd
                            key={k}
                            className="px-1.5 py-0.5 rounded bg-white/10 border border-white/15 text-[10px] font-mono font-semibold text-zinc-200"
                          >
                            {k}
                          </kbd>
                        ))}
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            ))}
          </div>
        </div>
      </PopoverContent>
    </Popover>
  );
};
