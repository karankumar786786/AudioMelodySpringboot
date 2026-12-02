/** Logout API ke request / response types. */
export interface LogoutRequest {
    deviceId: string;
    allDevices: boolean;
    refreshToken?: string;
}

/** Logout ka jawab. */
export interface LogoutResponse {
    message: string;
}