/** Login sessions (devices) ki API: logout, sessions ki list, kisi device ko bahar karna. */
import { api } from "./baseApi";
import { LogoutRequest, SessionService, UserSession } from "@/types";

export const sessionService: SessionService = {
  /** Logout: is device ka (ya allDevices ho to saare) session band karo. */
  async logout(request: LogoutRequest): Promise<void> {
    await api.post("/user/sessions/logout", {
      deviceId: request.deviceId,
      allDevices: request.allDevices,
      refreshToken: request.refreshToken,
    });
  },

  /** User ke saare logged-in devices. deviceId se pata chalta hai "yeh device" kaunsa hai. */
  async getSessions(deviceId: string): Promise<UserSession[]> {
    const response = await api.get<UserSession[]>(
      `/user/sessions?deviceId=${encodeURIComponent(deviceId)}`
    );
    return response.data || [];
  },

  /** Ek session (device) ko zabardasti logout karo. */
  async revokeSession(sessionId: string): Promise<void> {
    await api.delete(`/user/sessions/${encodeURIComponent(sessionId)}`);
  },

  /** Is device ko chhod ke baaki saare devices logout. */
  async revokeOtherSessions(deviceId: string): Promise<void> {
    await api.post("/user/sessions/revoke-others", { deviceId });
  },
};
