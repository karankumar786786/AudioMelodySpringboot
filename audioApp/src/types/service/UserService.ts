/** UserService ka interface (kaunse functions hone chahiye). */
import {
  UpdateProfileRequest,
  UpdateProfileResponse,
  UserProfileResponse,
} from "../api/UserApi";

/** UserService ka data shape. */
export interface UserService {
  getProfile(): Promise<UserProfileResponse>;
  updateProfile(request: UpdateProfileRequest): Promise<UpdateProfileResponse>;
}
