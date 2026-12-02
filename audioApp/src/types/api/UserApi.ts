/** User API ke request / response types. */
import { UserProfile } from "../entity/UserEntity";


/** UserProfile ka jawab. */
export interface UserProfileResponse extends UserProfile{}

/** UpdateProfile request ki body. */
export interface UpdateProfileRequest {
    userName: string;
}

/** UpdateProfile ka jawab. */
export interface UpdateProfileResponse extends UserProfileResponse{}
