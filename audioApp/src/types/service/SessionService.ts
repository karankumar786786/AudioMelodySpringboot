/** SessionService ka interface (kaunse functions hone chahiye). */
import { LogoutRequest } from "../api/LogoutApi";
import { UserSession } from "../entity/SessionEntity";

/** SessionService ka data shape. */
export interface SessionService {
  logout(request: LogoutRequest): Promise<void>;
  getSessions(deviceId: string): Promise<UserSession[]>;
  revokeSession(sessionId: string): Promise<void>;
  revokeOtherSessions(deviceId: string): Promise<void>;
}
