/** ResendOtp API ke request / response types. */
export interface ResendOtpRequest {
    tempToken: string;
}

/** ResendOtp ka jawab. */
export interface ResendOtpResponse {
    tempToken: string;
}
