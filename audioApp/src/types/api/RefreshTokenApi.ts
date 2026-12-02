/** RefreshToken API ke request / response types. */
import { AuthToken } from "../AuthToken";

/** RefreshToken request ki body. */
export interface RefreshTokenRequest {
    refreshToken: string;
    deviceId: string;
}

/** RefreshToken ka jawab. */
export interface RefreshTokenResponse extends AuthToken {}