/** Login API ke request / response types. */
export interface LoginRequest {
    email: string;
}

/** Login ka jawab. */
export interface LoginResponse {
    tempToken: string;
}