/** Login / register ke beech ka tempToken (OTP verify hone tak). */
import {createSlice} from "@reduxjs/toolkit";
const initialState={tempToken:""}
/** tempToken rakhne wala chhota slice. */
const tempTokenSlice = createSlice({
    name:"tempToken",
    initialState,
    reducers:{
        setTempToken:(state,action)=>{
            state.tempToken = action.payload;
        }
    }
})
export const {setTempToken} = tempTokenSlice.actions;
export default tempTokenSlice.reducer;