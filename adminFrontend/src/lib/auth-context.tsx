/** Login state ka context (cookie session). */
"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import type React from "react";
import { createContext, useContext, useEffect, useState } from "react";
import {
  ADMIN_USER_KEY,
  clearLegacyAdminTokens,
  refreshAdminSession,
  withAdminHeaders,
} from "./adminFetch";
import { adminClient } from "./api";

/** User ka shape. */
interface User {
  id: string;
  email: string;
  name: string;
  role: string;
}

/** AuthContextType ka shape. */
interface AuthContextType {
  user: User | null;
  loading: boolean;
  login: (
    email: string,
  ) => Promise<{ success: boolean; token: string; message?: string }>;
  register: (
    name: string,
    email: string,
  ) => Promise<{ success: boolean; token: string; message?: string }>;
  verifyOtp: (
    email: string,
    otp: string,
    token: string,
  ) => Promise<{ success: boolean; message?: string }>;
  resendOtp: (
    email: string,
    token: string,
  ) => Promise<{ success: boolean; token?: string; message?: string }>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

/** Browser ki cache state saaf. Session khud HttpOnly cookies me hai. */
function clearStorage() {
  if (typeof window === "undefined") return;
  clearLegacyAdminTokens();
  localStorage.removeItem(ADMIN_USER_KEY);
}

/** ProfileResponse ka shape. */
interface ProfileResponse {
  id: string;
  email: string;
  userName?: string;
  name?: string;
  role?: string;
}

/** API profile -> User. */
function toUser(profile: ProfileResponse): User {
  return {
    id: profile.id,
    email: profile.email,
    name: profile.userName || profile.name || "Admin",
    role: profile.role || "user",
  };
}

/** AuthProvider component (kaam upar file header me). */
export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [loading, setLoading] = useState(true);
  const router = useRouter();
  // Cache ka admin data login session ka hai; session khatam to hatao.
  const queryClient = useQueryClient();

  useEffect(() => {
    // Purane versions ki session IDs ab localStorage me nahi; backend ki
    // HttpOnly cookies (login pe lagi) session rakhti hain.
    clearLegacyAdminTokens();

    /** Login page pe bhejo. */
    const goToLogin = () => {
      if (typeof window !== "undefined" && window.location.pathname !== "/") {
        router.push("/");
      }
    };

    const savedUser = localStorage.getItem(ADMIN_USER_KEY);
    if (!savedUser) {
      goToLogin();
      setLoading(false);
      return;
    }

    try {
      setUser(JSON.parse(savedUser));
    } catch (err) {
      console.error("Failed to parse admin_user", err);
      clearStorage();
      goToLogin();
      setLoading(false);
      return;
    }

    // Backend se cookie session check karo, zaroorat ho to ek baar refresh
    const apiBase = process.env.NEXT_PUBLIC_API_URL || "http://localhost:8000";
    /** Profile lao. */
    const fetchProfile = () =>
      fetch(`${apiBase}/api/user/profile`, {
        headers: withAdminHeaders(),
        credentials: "include",
      });

    /** Session khatam: state saaf aur login. */
    const expire = (reason: string) => {
      console.warn(`[Admin Auth] ${reason} Clearing session.`);
      clearStorage();
      setUser(null);
      goToLogin();
    };

    (async () => {
      try {
        let res = await fetchProfile();
        if (!res.ok) {
          if (!(await refreshAdminSession())) {
            expire("Session refresh failed.");
            return;
          }
          res = await fetchProfile();
          if (!res.ok) {
            expire("Session refresh succeeded but profile fetch failed.");
            return;
          }
        }
        const updatedUser = toUser(await res.json());
        localStorage.setItem(ADMIN_USER_KEY, JSON.stringify(updatedUser));
        setUser(updatedUser);
      } catch {
        // Network error - cache wala profile rakho
      }
    })();

    setLoading(false);
  }, [router]);

  // adminFetch ke session-expired events suno
  useEffect(() => {
    /** adminFetch ka session-expired event. */
    const handleSessionExpired = () => {
      console.warn(
        "[Admin Auth] Session expired event received. Redirecting to login.",
      );
      clearStorage();
      queryClient.clear();
      setUser(null);
      if (typeof window !== "undefined" && window.location.pathname !== "/") {
        router.push("/");
      }
    };
    window.addEventListener("admin:session-expired", handleSessionExpired);
    return () =>
      window.removeEventListener("admin:session-expired", handleSessionExpired);
  }, [router, queryClient]);

  /** Login: OTP bhejo. */
  const login = async (email: string) => {
    try {
      clearStorage();
      const res = await adminClient.auth.login(email);
      return { success: true, token: res.data.token };
    } catch (err) {
      throw new Error(
        err instanceof Error && err.message ? err.message : "Failed to log in",
      );
    }
  };

  /** Register: OTP bhejo. */
  const register = async (name: string, email: string) => {
    try {
      clearStorage();
      const res = await adminClient.auth.register(name, email);
      return { success: true, token: res.data.token };
    } catch (err) {
      throw new Error(
        err instanceof Error && err.message
          ? err.message
          : "Failed to register",
      );
    }
  };

  /** OTP verify: cookies lagti hain, profile lao. */
  const verifyOtp = async (email: string, otp: string, emailToken: string) => {
    try {
      const res = await adminClient.auth.verifyOtp(emailToken, otp, email);
      const { user: userData } = res.data;
      localStorage.setItem(ADMIN_USER_KEY, JSON.stringify(userData));
      setUser(userData);
      return { success: true };
    } catch (err) {
      throw new Error(
        err instanceof Error && err.message
          ? err.message
          : "Failed to verify OTP",
      );
    }
  };

  /** OTP dobara. */
  const resendOtp = async (email: string, emailToken: string) => {
    try {
      const res = await adminClient.auth.resendOtp(emailToken, email);
      return { success: true, token: res.data.token };
    } catch (err) {
      throw new Error(
        err instanceof Error && err.message
          ? err.message
          : "Failed to resend OTP",
      );
    }
  };

  /** Logout. */
  const logout = () => {
    const apiBase = process.env.NEXT_PUBLIC_API_URL || "http://localhost:8000";
    // Session band aur server se HttpOnly cookies saaf
    fetch(`${apiBase}/auth/logout`, {
      method: "POST",
      headers: withAdminHeaders(),
      credentials: "include",
    }).catch(() => {});
    clearStorage();
    queryClient.clear();
    setUser(null);
    router.push("/");
  };

  return (
    <AuthContext.Provider
      value={{
        user,
        loading,
        login,
        register,
        verifyOtp,
        resendOtp,
        logout,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

/** useAuth hook. */
export function useAuth() {
  const context = useContext(AuthContext);
  if (context === undefined) {
    throw new Error("useAuth must be used within an AuthProvider");
  }
  return context;
}
