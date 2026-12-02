/** Register API ke request / response types. */
export interface RegisterRequest {
    userName: string;
    email: string;
}

/** Register ka jawab. */
export interface RegisterResponse {
    tempToken: string;
}