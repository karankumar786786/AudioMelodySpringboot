/** Redux store: app ki saari global state (login, player, queue, favourites...) yahan rehti hai. */
import {configureStore} from "@reduxjs/toolkit";
import authReducer from "./authSlice";
import deviceReducer from "./deviceSlice";
import tempTokenReducer from "./tempTokenSlice";
import userReducer from "./userSlice";
import playerReducer from "./playerSlice";
import queueReducer from "./queueSlice";
import favouritesReducer from "./favouriteSlice";
import userPlaylistsReducer from "./userPlaylistSlice";

/** Har "slice" state ka ek hissa sambhalta hai. */
export const store = configureStore({
    reducer: {
        auth: authReducer,
        device: deviceReducer,
        tempToken: tempTokenReducer,
        user: userReducer,
        player: playerReducer,
        queue: queueReducer,
        favourites: favouritesReducer,
        userPlaylists: userPlaylistsReducer,
    }
});

/** Poori state ka type aur dispatch ka type (TypeScript ke liye). */
export type AppState = ReturnType<typeof store.getState>;
export type AppDispatch = typeof store.dispatch;
