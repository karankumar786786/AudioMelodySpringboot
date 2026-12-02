/** VerifyOtp API ke request / response types. */
import { AuthToken } from "../AuthToken";

/** VerifyOtp request ki body. */
export interface VerifyOtpRequest {
    tempToken: string;
    otp: string;
    deviceId: string;
}

/** VerifyOtp ka jawab. */
export interface VerifyOtpResponse extends AuthToken {
    isNewUser: boolean;
}