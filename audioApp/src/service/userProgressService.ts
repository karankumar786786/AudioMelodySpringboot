/** "Jahan chhoda tha wahan se" (resume) - kaunsa gaana kahan tak suna, server pe save / load. */
import { api } from "./baseApi";
import { Song } from "@/types";

/** Server pe save hui progress. */
export interface UserProgress {
  songId: string;
  currentTime: number;
  duration: number;
  progressPercent: number;
  contextType?: string;
  contextId?: string;
  updatedAt: string;
  song?: Song;
}

/** Progress save karne ke liye data. */
export interface UpdateProgressParams {
  songId: string;
  currentTime: number;
  duration?: number;
  contextType?: string;
  contextId?: string;
}

export const userProgressService = {
  /** Progress save karo. Fail ho to null (chhoti cheez hai, user ko error nahi dikhate). */
  async saveProgress(params: UpdateProgressParams): Promise<UserProgress | null> {
    try {
      const response = await api.post<UserProgress>("/user/progress", params);
      return response.data;
    } catch {
      return null;
    }
  },

  /** Pichhli baar ki progress lao (app khulne pe resume ke liye). Fail = null. */
  async getResumeState(): Promise<UserProgress | null> {
    try {
      const response = await api.get<UserProgress>("/user/progress/resume");
      return response.status === 200 && response.data?.songId ? response.data : null;
    } catch {
      return null;
    }
  },

  /** Saved progress mita do. Fail chupchap ignore. */
  async clearProgress(): Promise<void> {
    try {
      await api.delete("/user/progress");
    } catch {}
  },
};

