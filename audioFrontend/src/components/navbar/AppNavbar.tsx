/** Upar ka navbar: logo, search, profile, devices. */
"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useStore } from "@tanstack/react-store";
import { Keyboard } from "lucide-react";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import {
  musicApi,
  type Artist,
  type Playlist,
  type SaveSearchHistoryPayload,
  type Song,
  type UserPlaylist,
} from "@/lib/api";
import { mapToPlayerSong } from "@/lib/player-utils";
import { previewPlayer } from "@/lib/preview-player";
import { useAppDispatch, useAppSelector } from "@/store/hooks";
import { playerActions, playerStore } from "@/store/player.store";
import { closeModal, openModal } from "@/store/slices/uiSlice";
import { ConnectedDevicesModal } from "../ConnectedDevicesModal";
import { EditProfileModal } from "../EditProfileModal";
import { KeyboardShortcutsModal } from "../player/KeyboardShortcutsModal";
import { NavbarBrand } from "./NavbarBrand";
import { NavbarProfileMenu } from "./NavbarProfileMenu";
import { NavbarSearch } from "./NavbarSearch";

/** AppNavbar component (kaam upar file header me). */
export function AppNavbar() {
  const dispatch = useAppDispatch();
  const activeModal = useAppSelector((s) => s.ui.activeModal);
  const systemUser = useStore(playerStore, (s) => s.systemUser);
  const [query, setQuery] = useState("");
  const [debouncedQuery, setDebouncedQuery] = useState("");
  const [isFocused, setIsFocused] = useState(false);
  const [isDevicesModalOpen, setIsDevicesModalOpen] = useState(false);
  const [isProfileModalOpen, setIsProfileModalOpen] = useState(false);
  const [isScrolled, setIsScrolled] = useState(false);
  const pathname = usePathname();
  const queryClient = useQueryClient();
  const router = useRouter();

  useEffect(() => {
    /** Event: scroll hua. */
    const handleScroll = () => {
      const mainEl = document.querySelector("main");
      const scrollY = mainEl ? mainEl.scrollTop : window.scrollY;
      setIsScrolled(scrollY > 10);
    };

    const mainEl = document.querySelector("main");
    if (mainEl) {
      mainEl.addEventListener("scroll", handleScroll, { passive: true });
    }
    window.addEventListener("scroll", handleScroll, { capture: true, passive: true });
    handleScroll();

    const t = setTimeout(handleScroll, 100);

    return () => {
      clearTimeout(t);
      if (mainEl) {
        mainEl.removeEventListener("scroll", handleScroll);
      }
      window.removeEventListener("scroll", handleScroll, { capture: true } as any);
    };
  }, [pathname]);

  // Debounce query
  useEffect(() => {
    const timer = setTimeout(() => setDebouncedQuery(query), 300);
    return () => clearTimeout(timer);
  }, [query]);

  const saveHistory = useMutation({
    mutationFn: (payload: SaveSearchHistoryPayload) =>
      musicApi.users.saveSearchHistory(payload),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["search-history"] });
      queryClient.invalidateQueries({ queryKey: ["command-palette-history"] });
    },
  });

  /** Song bajao. */
  const handlePlaySong = async (song: Song) => {
    previewPlayer.stopPreview(true);
    let songToPlay: Song = song;

    if (!song.songKey && song.id) {
      try {
        const res = await musicApi.songs.getById(song.id);
        if (res?.data) {
          songToPlay = { ...song, ...res.data };
        }
      } catch (err) {
        console.warn("Failed to load song details from backend:", err);
      }
    }

    playerActions.playWithRadio(mapToPlayerSong(songToPlay));
    toast.success("Playing Song Radio", {
      description: `Starting infinite radio for "${songToPlay.title}"...`,
    });
    if (systemUser?.id && songToPlay.id) {
      saveHistory.mutate({ type: "SONG", songId: songToPlay.id });
    }
    // Search se play note karo (>= 15 second sunne ke baad hi pakka)
    playerActions.stageSearchPlay(songToPlay.id);
    setIsFocused(false);
  };

  /** Artist page kholo. */
  const handleArtistClick = (artist: Artist) => {
    router.push(`/artists/${artist.id}`);
    if (systemUser?.id && artist.id) {
      saveHistory.mutate({ type: "ARTIST", artistId: artist.id });
    }
    playerActions.recordSearchClick("ARTIST", artist.id, debouncedQuery || query);
    setIsFocused(false);
  };

  /** Playlist kholo. */
  const handlePlaylistClick = (playlist: Playlist) => {
    router.push(`/playlists/${playlist.id}`);
    if (systemUser?.id && playlist.id) {
      saveHistory.mutate({ type: "PLAYLIST", playlistId: playlist.id });
    }
    playerActions.recordSearchClick("PLAYLIST", playlist.id, debouncedQuery || query);
    setIsFocused(false);
  };

  /** User playlist kholo. */
  const handleUserPlaylistClick = (playlist: UserPlaylist) => {
    router.push(`/my-playlists/${playlist.id}`);
    if (systemUser?.id && playlist.id) {
      saveHistory.mutate({ type: "USER_PLAYLIST", userPlaylistId: playlist.id });
    }
    playerActions.recordSearchClick("PLAYLIST", playlist.id, debouncedQuery || query);
    setIsFocused(false);
  };

  return (
    <header
      className={`fixed top-0 left-0 right-0 h-16 z-50 flex items-center select-none pointer-events-auto transition-all duration-300 ease-out ${
        isScrolled
          ? "bg-black/60 backdrop-blur-xl border-b border-white/8 shadow-lg shadow-black/40"
          : "bg-transparent backdrop-blur-sm border-b border-white/3"
      }`}
    >
      {/* 1. Left: logo */}
      <NavbarBrand />

      {/* 2. Beech: search aur user controls */}
      <div className="flex-1 flex items-center justify-between min-w-0 px-4 sm:px-6 md:px-8 xl:px-10 h-full">
        <NavbarSearch
          query={query}
          setQuery={setQuery}
          debouncedQuery={debouncedQuery}
          isFocused={isFocused}
          setIsFocused={setIsFocused}
          isScrolled={isScrolled}
          onPlaySong={handlePlaySong}
          onArtistClick={handleArtistClick}
          onPlaylistClick={handlePlaylistClick}
          onUserPlaylistClick={handleUserPlaylistClick}
        />

        <div className="flex items-center gap-3 shrink-0">
          <KeyboardShortcutsModal
            isOpen={activeModal === "shortcuts"}
            onOpenChange={(open) =>
              open ? dispatch(openModal("shortcuts")) : dispatch(closeModal())
            }
            trigger={
              <button
                type="button"
                title="Keyboard shortcuts (?)"
                aria-label="Keyboard shortcuts"
                className="inline-flex items-center gap-1.5 text-xs sm:text-[13px] font-medium text-zinc-400 opacity-75 hover:opacity-100 hover:text-white transition-all shrink-0 cursor-pointer"
              >
                <Keyboard className="w-5 h-5 shrink-0" />
                <span className="hidden md:inline whitespace-nowrap">
                  Shortcuts
                </span>
              </button>
            }
          />
          <a
            href="https://github.com/karankumar786786/AudioMelodySpringboot"
            target="_blank"
            rel="noopener noreferrer"
            title="GitHub repository"
            aria-label="Star on GitHub"
            className="inline-flex items-center gap-2 text-xs sm:text-[13px] font-medium text-zinc-400 opacity-75 hover:opacity-100 hover:text-white transition-all shrink-0"
          >
            <svg
              viewBox="0 0 24 24"
              className="w-6 h-6 fill-current shrink-0"
              aria-hidden="true"
            >
              <path d="M12 .297c-6.63 0-12 5.373-12 12 0 5.303 3.438 9.8 8.205 11.385.6.113.82-.258.82-.577 0-.285-.01-1.04-.015-2.04-3.338.724-4.042-1.61-4.042-1.61C4.422 18.07 3.633 17.7 3.633 17.7c-1.087-.744.084-.729.084-.729 1.205.084 1.838 1.236 1.838 1.236 1.07 1.835 2.809 1.305 3.495.998.108-.776.417-1.305.76-1.605-2.665-.3-5.466-1.332-5.466-5.93 0-1.31.465-2.38 1.235-3.22-.135-.303-.54-1.523.105-3.176 0 0 1.005-.322 3.3 1.23.96-.267 1.98-.399 3-.405 1.02.006 2.04.138 3 .405 2.28-1.552 3.285-1.23 3.285-1.23.645 1.653.24 2.873.12 3.176.765.84 1.23 1.91 1.23 3.22 0 4.61-2.805 5.625-5.475 5.92.42.36.81 1.096.81 2.22 0 1.606-.015 2.896-.015 3.286 0 .315.21.69.825.57C20.565 22.092 24 17.592 24 12.297c0-6.627-5.373-12-12-12" />
            </svg>
            <span className="hidden md:inline whitespace-nowrap">
              Star on GitHub
            </span>
          </a>
          <NavbarProfileMenu
            onOpenProfileModal={() => setIsProfileModalOpen(true)}
            onOpenDevicesModal={() => setIsDevicesModalOpen(true)}
          />
        </div>
      </div>

      {/* Login devices ka modal */}
      <ConnectedDevicesModal
        isOpen={isDevicesModalOpen}
        onClose={() => setIsDevicesModalOpen(false)}
      />

      {/* Profile edit modal */}
      <EditProfileModal
        isOpen={isProfileModalOpen}
        onClose={() => setIsProfileModalOpen(false)}
      />
    </header>
  );
}
