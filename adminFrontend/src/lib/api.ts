/** Admin API ke saare calls (songs, artists, playlists, jobs, users, auth...). */
import { withAdminHeaders } from "./adminFetch";

const API_BASE_URL = process.env.NEXT_PUBLIC_API_URL || "http://localhost:9090";

/** Song ka shape. */
export interface Song {
  id: string;
  title: string;
  artistName: string;
  duration: number;
  songKey: string;
  imageKey: string;
  videoKey?: string;
  fullVideoKey?: string;
  language: string;
  genre?: string;
  album?: string;
  country?: string;
  lrclibId: string;
  isFeatured?: boolean;
  status?: string;
  totalStreams?: number;
  createdAt?: string;
}

/** UserSession ka shape. */
export interface UserSession {
  id: string;
  deviceId: string;
  expiresAt: string;
  createdAt: string;
  updatedAt: string;
}

/** Artist ka shape. */
export interface Artist {
  id: string;
  name: string;
  about?: string;
  dob?: string;
  coverImageKey?: string;
  status?: string;
  createdAt?: string;
}

/** Playlist ka shape. */
export interface Playlist {
  id: string;
  name: string;
  description?: string;
  coverImageKey?: string;
  videoKey?: string;
  totalSongs: number;
  status?: string;
  createdAt?: string;
  updatedAt?: string;
}

/** User ka shape. */
export interface User {
  id: string;
  name?: string | null;
  userName?: string | null;
  email: string;
  role: string;
  status?: string;
  createdAt?: string;
}

/** JobStage ka shape. */
export type JobStage =
  | "QUEUED"
  | "TRANSCODING"
  | "RECOMMENDATION_INDEXING"
  | "SEARCH_INDEXING"
  | "FINALIZING"
  | "COMPLETED"
  | "FAILED";

/** JobStageDetail ka shape. */
export interface JobStageDetail {
  stageName: JobStage;
  label: string;
  status: "COMPLETED" | "IN_PROGRESS" | "PENDING" | "FAILED" | "SKIPPED";
  startedAt?: string | null;
  completedAt?: string | null;
  durationMs?: number | null;
  formattedDuration: string;
}

/** JobProgress ka shape. */
export interface JobProgress {
  id: string;
  title: string;
  artistName: string;
  songId: string;
  imageKey: string;
  genre?: string | null;
  album?: string | null;
  country?: string | null;
  videoKey?: string | null;
  fullVideoKey?: string | null;
  duration?: number | null;
  status: "PENDING" | "PROCESSING" | "COMPLETED" | "FAILED";
  currentStage: JobStage;
  transcodingAttempt: number;
  isVideoReprocess?: boolean;
  isAudioReprocess?: boolean;
  createdAt?: string | null;
  transcodingStartedAt?: string | null;
  transcodedAt?: string | null;
  recommendationSavedAt?: string | null;
  searchSavedAt?: string | null;
  completedAt?: string | null;
  failedAt?: string | null;
  failureReason?: string | null;
  transcodingDurationMs?: number | null;
  recommendationDurationMs?: number | null;
  searchDurationMs?: number | null;
  finalizeDurationMs?: number | null;
  totalDurationMs?: number | null;
  elapsedTotalMs?: number | null;
  currentStageElapsedMs?: number | null;
  stages: JobStageDetail[];
}

/** QueueItem ka shape. */
export interface QueueItem {
  queueName: string;
  queueKey: string;
  size: number;
  backpressureStatus: "HEALTHY" | "ELEVATED" | "HIGH" | "ALERT";
  type: "STANDARD" | "DLQ";
  description: string;
  safeThreshold: number;
  highThreshold: number;
}

/** QueueBackpressureSummary ka shape. */
export interface QueueBackpressureSummary {
  totalQueued: number;
  overallStatus: "HEALTHY" | "MODERATE" | "HIGH" | "DLQ_ALERT";
  audioProcessingQueueSize: number;
  mailQueueSize: number;
  deleteQueueSize: number;
  mailDlqSize: number;
  queues: QueueItem[];
  timestamp?: string;
}

/** JobSummaryMetrics ka shape. */
export interface JobSummaryMetrics {
  totalJobs: number;
  currentlyProcessing: number;
  pendingQueued: number;
  completed: number;
  failed: number;
  stageBreakdown: Record<string, number>;
  avgTranscodingMs?: number;
  avgRecommendationMs?: number;
  avgSearchMs?: number;
  avgFinalizeMs?: number;
  avgTotalMs?: number;
  queueBackpressure?: QueueBackpressureSummary;
}

/** DeleteJobStage ka shape. */
export type DeleteJobStage =
  | "QUEUED"
  | "SEARCH_DELETED"
  | "RECOMMENDATION_DELETED"
  | "IMAGEKIT_DELETED"
  | "S3_DELETED"
  | "COMPLETED"
  | "FAILED";

/** DeleteJobStageDetail ka shape. */
export interface DeleteJobStageDetail {
  stageName: DeleteJobStage;
  label: string;
  status: "COMPLETED" | "IN_PROGRESS" | "PENDING" | "FAILED" | "SKIPPED";
  startedAt?: string | null;
  completedAt?: string | null;
  durationMs?: number | null;
  formattedDuration: string;
}

/** DeleteJobProgress ka shape. */
export interface DeleteJobProgress {
  id: string;
  entityType: "SONG" | "PLAYLIST" | "ARTIST";
  entityId: string;
  entityTitle?: string | null;
  songKey?: string | null;
  imageKey?: string | null;
  coverImageKey?: string | null;
  videoKey?: string | null;
  fullVideoKey?: string | null;
  status: "PENDING" | "IN_PROGRESS" | "COMPLETED" | "FAILED";
  currentStage: DeleteJobStage;
  attemptCount: number;
  maxAttempts: number;
  createdAt?: string | null;
  startedAt?: string | null;
  searchDeletedAt?: string | null;
  recommendationDeletedAt?: string | null;
  imagekitDeletedAt?: string | null;
  s3DeletedAt?: string | null;
  completedAt?: string | null;
  failedAt?: string | null;
  failureReason?: string | null;
  searchDurationMs?: number | null;
  recommendationDurationMs?: number | null;
  imagekitDurationMs?: number | null;
  s3DurationMs?: number | null;
  finalizeDurationMs?: number | null;
  totalDurationMs?: number | null;
  elapsedTotalMs?: number | null;
  currentStageElapsedMs?: number | null;
  stages: DeleteJobStageDetail[];
}

/** DeleteJobSummaryMetrics ka shape. */
export interface DeleteJobSummaryMetrics {
  totalJobs: number;
  currentlyProcessing: number;
  pendingQueued: number;
  completed: number;
  failed: number;
  stageBreakdown: Record<string, number>;
  avgSearchMs?: number;
  avgRecommendationMs?: number;
  avgImageKitMs?: number;
  avgS3Ms?: number;
  avgFinalizeMs?: number;
  avgTotalMs?: number;
  deleteQueueDepth?: number;
}

/** Job ka shape. */
export interface Job {
  id: string;
  title: string;
  artistName: string;
  duration?: number;
  imageKey: string;
  songKey?: string;
  videoKey?: string;
  fullVideoKey?: string;
  clipStartSec?: number;
  clipEndSec?: number;
  previewStartTime?: number;
  previewEndTime?: number;
  language?: string;
  genre?: string;
  album?: string;
  country?: string;
  status: "PENDING" | "PROCESSING" | "COMPLETED" | "FAILED";
  currentStage?: JobStage;
  transcodingAttempt?: number;
  isVideoReprocess?: boolean;
  isAudioReprocess?: boolean;
  createdAt?: string;
}

/** AudioProcessingTelemetry ka shape. */
export interface AudioProcessingTelemetry {
  service: string;
  status: "UP" | "DOWN" | "DEGRADED" | string;
  cpuUtilization: number;
  memoryUsedMb?: number;
  memoryTotalMb?: number;
  memoryUsagePercent?: number;
  activeJobs?: number;
  concurrencyLimit?: number;
  uptimeSeconds?: number;
  timestamp?: string;
  receivedAt?: string;
  lastHeartbeat?: string;
  latencyMs?: number;
  error?: string;
}

/** AdminBackendHealth ka shape. */
export interface AdminBackendHealth {
  status: "UP" | "DOWN" | "DEGRADED" | string;
  dbConnected: boolean;
  redisConnected: boolean;
}

/** SystemHealthTelemetry ka shape. */
export interface SystemHealthTelemetry {
  timestamp: string;
  adminBackend: AdminBackendHealth;
  audioProcessing?: AudioProcessingTelemetry;
}

/** DashboardStats ka shape. */
export interface DashboardStats {
  totalSongs: number;
  activeSongs: number;
  featuredSongs: number;
  totalStreams?: number;
  totalArtists: number;
  activeArtists: number;
  totalPlaylists: number;
  activePlaylists: number;
  totalUsers: number;
  activeUsers: number;
  blockedUsers: number;
  totalJobs: number;
  pendingJobs: number;
  failedJobs: number;
  processingJobs: number;
  completedJobs: number;
  recentSongs: Song[];
  recentJobs: Job[];
  /** Recent jobs, har stage ke status + time ke saath (redesign "Recent uploads"). */
  recentUploads?: JobProgress[];
  queueStats?: QueueBackpressureSummary;
  systemHealth?: SystemHealthTelemetry;
  /** Sabse zyada stream hua gaana (redesign dashboard). */
  mostPlayedSong?: TopSong | null;
  /** Top 6 gaane streams ke hisaab se. */
  topSongs?: TopSong[];
  /** Har mahine kitne users jude ("YYYY-MM"). */
  signupsByMonth?: { month: string; count: number }[];
  /** Kitne active gaano me health issue hai. */
  catalogIssueCount?: number;
  /** admin_users me kitne admin, kitne super admin. */
  adminCount?: number;
  superAdminCount?: number;
  /** Kitne users ne playlist banayi, aur kul user playlists. */
  usersWithPlaylists?: number;
  userPlaylistsTotal?: number;
}

/** Dashboard ka top-streamed gaana. */
export interface TopSong {
  id: string;
  title: string;
  artistName: string;
  imageKey?: string | null;
  streams: number;
}

/** PaginatedResponse ka shape. */
export interface PaginatedResponse<T> {
  content: T[];
  page: number;
  size: number;
  paginationMetaData?: {
    entityName?: string;
    totalCount?: number;
    activeCount?: number;
    blockedCount?: number;
    deletedCount?: number;
  };
}

export const adminClient = {
  auth: {
    login: async (email: string) => {
      const res = await fetch(`${API_BASE_URL}/admin/auth/login`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email, password: "password" }),
        credentials: "include",
      });
      if (!res.ok) {
        let msg = "Login failed";
        try {
          const d = await res.json();
          msg = d.message || msg;
        } catch {}
        throw new Error(msg);
      }
      const data = await res.json();
      return { data: { token: data.tempToken } };
    },
    register: async (name: string, email: string) => {
      const res = await fetch(`${API_BASE_URL}/admin/auth/register`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ userName: name, email, password: "password" }),
        credentials: "include",
      });
      if (!res.ok) {
        let msg = "Registration failed";
        try {
          const d = await res.json();
          msg = d.message || msg;
        } catch {}
        throw new Error(msg);
      }
      const data = await res.json();
      return { data: { token: data.tempToken } };
    },
    verifyOtp: async (token: string, otp: string, email: string) => {
      // 1. Backend se OTP verify. Wo HttpOnly session cookies lagata hai aur,
      //    X-Admin-Client: web ki wajah se body me session IDs nahi bhejta.
      const verifyRes = await fetch(`${API_BASE_URL}/admin/auth/verify-otp`, {
        method: "POST",
        headers: withAdminHeaders({
          "Content-Type": "application/json",
          "X-TEMP-TOKEN": token,
        }),
        body: JSON.stringify({ otp }),
        credentials: "include",
      });
      if (!verifyRes.ok) {
        let msg = "OTP verification failed";
        try {
          const d = await verifyRes.json();
          msg = d.message || msg;
        } catch {}
        throw new Error(msg);
      }

      // 2. Session cookie se profile lao
      const profileRes = await fetch(`${API_BASE_URL}/admin/auth/profile`, {
        headers: withAdminHeaders(),
        credentials: "include",
      });

      let user: { id: string; email: string; name: string; role: string } = {
        id: "unknown",
        email,
        name: "Admin",
        role: "admin",
      };
      if (profileRes.ok) {
        const profile = await profileRes.json();
        user = {
          id: profile.id,
          email: profile.email,
          name: profile.userName || profile.name || "Admin",
          role: profile.role || "user",
        };
      }

      return { data: { user } };
    },
    resendOtp: async (token: string, _email: string) => {
      const res = await fetch(`${API_BASE_URL}/admin/auth/resend-otp`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "X-TEMP-TOKEN": token,
        },
        credentials: "include",
      });
      if (!res.ok) {
        let msg = "Failed to resend OTP";
        try {
          const d = await res.json();
          msg = d.message || msg;
        } catch {}
        throw new Error(msg);
      }
      return { data: { token } };
    },
  },
  system: {
    getHealth: async (): Promise<SystemHealthTelemetry> => {
      const res = await fetch(`${API_BASE_URL}/admin/system/health`, {
        credentials: "include",
      });
      if (!res.ok) {
        throw new Error("Failed to fetch system telemetry and health");
      }
      return res.json();
    },
  },
};
