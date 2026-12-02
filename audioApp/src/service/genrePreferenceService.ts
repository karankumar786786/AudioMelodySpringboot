/** Genre pasand (onboarding) ki API. */
import { api } from "./baseApi";

/** Backend se aane wali genre pasand. */
export interface GenrePreferences {
  genres: string[];
}

/**
 * Naye user ki pasand ke genres (onboarding, "cold start" - jab user ka koi history nahi hota).
 * Backend me genres save / fetch karta hai, taaki shuru se hi achhi recommendations milein.
 */
export const genrePreferenceService = {
  /** Onboarding ke baad chune hue genres save karo. Fail = error phenkta hai. */
  async saveGenres(genres: string[]): Promise<void> {
    await api.post("/preferences/genres", { genres });
  },

  /** User ke abhi ke genre pasand lao. */
  async getGenres(): Promise<GenrePreferences> {
    const res = await api.get<GenrePreferences>("/preferences/genres");
    return res.data;
  },
};

