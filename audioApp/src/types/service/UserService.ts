/** UserService ka interface (kaunse functions hone chahiye). */
import {
  UpdateProfileRequest,
  UpdateProfileResponse,
  UserProfileResponse,
} from "../api/UserApi";
import { Song } from "../entity/SongEntity";

/** UserService ka data shape. */
export interface UserService {
  getProfile(): Promise<UserProfileResponse>;
  updateProfile(request: UpdateProfileRequest): Promise<UpdateProfileResponse>;
  getRecentlyPlayed(): Promise<Song[]>;
}
