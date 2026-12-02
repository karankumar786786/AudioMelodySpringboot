/** Device id - har install ka apna random id, SecureStore me. */
import * as SecuredStorage from "expo-secure-store";
import {randomUUID} from "expo-crypto";

const DEVICE_ID_KEY = "device_id";

/** Device ke functions. */
interface Device {
    getId(): Promise<string>;
}

export const Device: Device = {
    /** Saved id lao; na ho to naya UUID banao aur save karo. */
    async getId(): Promise<string> {
        const deviceId = await SecuredStorage.getItemAsync(DEVICE_ID_KEY);
        if (deviceId) {
            return deviceId;
        }
        const newDeviceId = randomUUID();
        await SecuredStorage.setItemAsync(DEVICE_ID_KEY, newDeviceId);
        return newDeviceId;
    },
}