/** Login state: access token aur refresh token (SecureStore me bhi save). */
import { createSlice, createAsyncThunk } from "@reduxjs/toolkit";
import {AuthStore} from "@/storage";
import { AuthToken } from "@/types";



const initialState:AuthToken = {
    accessToken: "",
    refreshToken: ""
};

/** Tokens SecureStore me save karo aur Redux me bhi. */
const saveAuthToken = createAsyncThunk(
    "auth/savetokentostore",
    async (token: AuthToken):Promise<AuthToken> => {
        await AuthStore.saveAuthTokenToSecureStorage(token);
        return token;
    }
)

/** App start pe SecureStore se tokens lao. */
const loadAuthToken = createAsyncThunk(
    "auth/gettokentostore",
    async ():Promise<AuthToken> => {
        const token = await AuthStore.getAuthTokenFromSecureStorage();
        return token;
    }
)

/** Logout: music, saved playback, recent searches, cache aur tokens - sab saaf. Har step ka error chupchap, taaki logout hamesha poora ho. */
const clearAuthToken = createAsyncThunk(
    "auth/cleartokentostore",
    async (): Promise<void> => {
        try {
            // 1. Music turant band aur lock screen / media session saaf
            const { audioPlayerService } = await import("@/service/audioPlayerService");
            audioPlayerService.stopAndReset();
        } catch (e) {
            console.warn("[clearAuthToken] Error stopping audio player:", e);
        }

        try {
            // 2. Phone pe saved playback state hatao (aakhri gaana, queue, position)
            const { PlayerStore } = await import("@/storage/PlayerStore");
            await PlayerStore.clear();
        } catch (e) {
            console.warn("[clearAuthToken] Error clearing PlayerStore:", e);
        }

        try {
            // 3. Recent searches hatao
            const { searchService } = await import("@/service/searchService");
            await searchService.clearAllRecentSearches();
        } catch (e) {
            console.warn("[clearAuthToken] Error clearing search history:", e);
        }

        try {
            // 4. React Query cache hatao - memory aur AsyncStorage dono se
            const { clearQueryCache } = await import("@/service/queryClient");
            await clearQueryCache();
        } catch (e) {
            console.warn("[clearAuthToken] Error clearing query cache:", e);
        }

        // 5. SecureStore se login tokens hatao (device_id RAHTA hai - device ki pehchaan)
        await AuthStore.clearAuthToken();
    }
);


/** Auth slice: tokens + loading. */
export const authSlice = createSlice(
    {
        name: "auth",
        initialState: initialState,
        reducers: {
        },
        extraReducers: (builder) => {
            builder.addCase(saveAuthToken.fulfilled, (state, action) => {
                state.accessToken = action.payload.accessToken;
                state.refreshToken = action.payload.refreshToken;
            })
            builder.addCase(loadAuthToken.fulfilled, (state, action) => {
                state.accessToken = action.payload.accessToken;
                state.refreshToken = action.payload.refreshToken;
            })
            builder.addCase(clearAuthToken.fulfilled, (state) => {
                state.accessToken = "";
                state.refreshToken = "";
            })
        }
    }
)

export {saveAuthToken, loadAuthToken, clearAuthToken};

export default authSlice.reducer;   