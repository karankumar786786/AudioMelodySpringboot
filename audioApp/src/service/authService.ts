/** Login / register / OTP / token refresh ki API calls (core API ke /auth/* raaste). */
import axios from "axios";
import {
  LoginRequest,
  LoginResponse,
  RefreshTokenRequest,
  RefreshTokenResponse,
  RegisterRequest,
  RegisterResponse,
  ResendOtpRequest,
  ResendOtpResponse,
  VerifyOtpRequest,
  VerifyOtpResponse,
} from "@/types";
import { api } from "./baseApi";
import type { AuthService } from "@/types/service/AuthService";

/**
 * Auth URLs /api ke bahar hain (jaise http://host:9090/auth/login), isliye base URL se aakhri "/api" hata do.
 */
const getAuthBaseUrl = () => {
  const base = api.defaults.baseURL || "http://192.168.0.105:9090";
  return base.replace(/\/api\/?$/, "");
};

/**
 * /auth/<path> pe POST karo aur jawab ka data lautao.
 * Plain axios (baseApi wala `api` nahi) - kyunki login ke waqt token hota hi nahi, aur refresh-token
 * pe baseApi ka "401 pe refresh" wala logic dobara chal ke loop na bane.
 * Fail (galat password, galat OTP...) = axios error phenkta hai, screen use dikhati hai.
 */
async function postAuth<TResponse>(path: string, body: unknown): Promise<TResponse> {
  const res = await axios.post<TResponse>(`${getAuthBaseUrl()}/auth/${path}`, body);
  return res.data;
}

export const authService: AuthService = {
  /** Naya account: email / password -> OTP bheja jaata hai. */
  async register(request: RegisterRequest): Promise<RegisterResponse> {
    return postAuth<RegisterResponse>("register", request);
  },
  /** Login: email / password sahi ho to OTP bheja jaata hai (aur tempToken milta hai). */
  async login(request: LoginRequest): Promise<LoginResponse> {
    return postAuth<LoginResponse>("login", request);
  },
  /** OTP check: sahi ho to access token + refresh token milte hain. */
  async verifyOtp(request: VerifyOtpRequest): Promise<VerifyOtpResponse> {
    return postAuth<VerifyOtpResponse>("verify-otp", request);
  },
  /** Naya OTP dobara bhejo. */
  async resendOtp(request: ResendOtpRequest): Promise<ResendOtpResponse> {
    return postAuth<ResendOtpResponse>("resend-otp", request);
  },
  /** Purane refresh token se naya access token (aur naya refresh token) lo. */
  async refreshToken(
    request: RefreshTokenRequest,
  ): Promise<RefreshTokenResponse> {
    return postAuth<RefreshTokenResponse>("refresh-token", request);
  },
};
