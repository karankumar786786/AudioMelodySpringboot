/** Session / login aur favourites ke actions. */
import { toast } from "sonner";
import { musicApi } from "@/lib/api";
import { playerStore } from "./index";

export const sessionActions = {
  /** Login hua: user state aur localStorage me save karo. */
  setSystemSession: (user: any) => {
    if (user) {
      if (typeof window !== "undefined") {
        localStorage.setItem("system_user", JSON.stringify(user));
      }
      playerStore.setState((s) => ({
        ...s,
        systemUser: user,
      }));
    }
  },

  /** User ki info update. */
  updateSystemUser: (updatedUser: any) => {
    const existing = playerStore.state.systemUser || {};
    const merged = { ...existing, ...updatedUser };
    if (typeof window !== "undefined") {
      localStorage.setItem("system_user", JSON.stringify(merged));
    }
    playerStore.setState((s) => ({
      ...s,
      systemUser: merged,
    }));
  },

  /** Logout: localStorage ki saved cheezein aur user / favourites / player state saaf. */
  clearSystemSession: () => {
    console.log(
      "[PlayerStore] clearSystemSession called - purging storage & state",
    );
    if (typeof window !== "undefined") {
      localStorage.removeItem("system_user");
      localStorage.removeItem("recently_played_songs");
      localStorage.removeItem("last_queue");
      localStorage.removeItem("last_queue_index");
      localStorage.removeItem("last_current_song");
      localStorage.removeItem("last_current_time");
    }
    playerStore.setState((s) => ({
      ...s,
      systemUser: null,
      favourites: new Set(),
      currentSong: null,
      isPlaying: false,
      currentTime: 0,
      duration: 0,
      queue: [],
      lastQueueIndex: -1,
      qualityTracks: [],
    }));
  },

  /** Server se liked gaane. */
  fetchFavourites: async () => {
    const { systemUser } = playerStore.state;
    if (!systemUser?.id) return;
    try {
      const res = await musicApi.users.getFavourites(1, 100);
      const ids = res.data.data.map((s: any) => String(s.id));
      playerStore.setState((s) => ({ ...s, favourites: new Set(ids) }));
    } catch (err: any) {
      console.error("[PlayerStore] Failed to fetch favourites:", err);
    }
  },

  /** Like / unlike - API safal hone ke BAAD state badlo. */
  toggleFavourite: async (songId: string) => {
    const { systemUser, favourites } = playerStore.state;
    if (!systemUser?.id) return { success: false, isFavourite: false };

    const sid = String(songId);
    const isFav = favourites.has(sid);

    try {
      if (isFav) {
        await musicApi.users.removeFavourite(sid);
      } else {
        await musicApi.users.addFavourite(sid);
      }
    } catch (err: any) {
      const status = err?.response?.status;

      // Ye cases safal hi maano (idempotent):
      // 409 = pehle se favourite (add bola par pehle se tha)
      // 404 = favourite nahi (remove bola par pehle hi hat chuka)
      if ((status === 409 && !isFav) || (status === 404 && isFav)) {
        console.warn(
          "[PlayerStore] Favourite already in desired state, ignoring:",
          status,
        );
      } else {
        console.error("[PlayerStore] Toggle favourite failed:", err);
        throw err;
      }
    }

    // State me favourites SIRF API safal hone ke BAAD badlo
    const nextFavourites = new Set<string>(
      Array.from(playerStore.state.favourites).map((id) => String(id)),
    );
    if (isFav) {
      nextFavourites.delete(sid);
    } else {
      nextFavourites.add(sid);
    }
    playerStore.setState((s) => ({ ...s, favourites: nextFavourites }));

    return { success: true, isFavourite: !isFav };
  },
  /** Login modal kholo. */
  openAuthModal: () => {
    playerStore.setState((s) => ({ ...s, isAuthModalOpen: true }));
  },
  /** Login modal band. */
  closeAuthModal: () => {
    playerStore.setState((s) => ({ ...s, isAuthModalOpen: false }));
  },
};

if (typeof window !== "undefined") {
  window.addEventListener("session:cleared", () => {
    sessionActions.clearSystemSession();
  });
}
