/** auth folder ke types. */
export type AuthView = "login" | "register" | "otp" | "onboarding";

/** AuthSuccessResult ka shape. */
export interface AuthSuccessResult {
  accessToken: string;
  refreshToken: string;
  isNewUser: boolean;
  user: any;
}
