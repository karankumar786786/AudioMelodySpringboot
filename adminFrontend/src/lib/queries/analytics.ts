/** Analytics ke React Query hooks. */
"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { apiGet } from "@/lib/http";
import { queryKeys } from "@/lib/query/keys";

/** Listening analytics (coreEngine Admin/Analytics). */
export type AnalyticsRange = "7d" | "30d" | "90d" | "all";

/** PeriodKpis ka shape. */
export interface PeriodKpis {
  source: "events";
  plays: number;
  /** Alag listeners: din ke totals me user nahi hota, isliye null (data lake aane tak). */
  listeners: number | null;
  qualifiedStreams: number;
  completions: number;
  completionRate: number;
  skips: number;
  skipRate: number | null;
  avgListened: number | null;
  listenedHours: number;
  returningListeners?: number;
  playsPerListener?: number;
}

/** Kpis ka shape. */
export interface Kpis {
  current: PeriodKpis;
  previous: PeriodKpis | null;
  change: Record<string, number | null>;
}

/** DailyPoint ka shape. */
export interface DailyPoint {
  day: string;
  plays: number;
  listeners?: number;
  qualifiedStreams?: number;
  completions: number;
  skips: number | null;
  listenedHours?: number;
}

/** TimelineSecond ka shape. */
export interface TimelineSecond {
  sec: number;
  listens: number;
  exits: number;
  skips: number;
  seeksAway: number;
  seeksInto: number;
  retention: number;
}

/** Hook ka shape. */
export interface Hook {
  startSec: number;
  endSec: number;
  score: number;
}

/** QualityRow ka shape. */
export interface QualityRow {
  quality: string;
  platform: string;
  plays: number;
  listenedHours: number;
  avgStartupMs: number | null;
  rebuffersPerPlay: number;
  rebufferMsPerPlay: number;
  stallRatio: number;
}

/** SongAnalytics ka shape. */
export interface SongAnalytics {
  song: {
    id: string;
    title: string;
    artistName: string;
    duration: number;
    songKey: string;
    imageKey: string;
    status: string;
    totalStreams: number;
    createdAt?: string;
  };
  range: { label: AnalyticsRange; start: string | null; end: string };
  kpis: Kpis;
  engagement: { favourites: number; playlistAdds: number; shorts: number };
  daily: DailyPoint[];
  timeline: {
    seconds: TimelineSecond[];
    hooks: Hook[];
    summary: {
      trackedPlays: number;
      peakSec: number | null;
      earlyExitRate: number;
      totalSkips: number;
      totalSeeks: number;
    } | null;
  };
  quality: QualityRow[];
  lake: {
    available: boolean;
    error: string | null;
    audience: {
      plays: number;
      listeners: number;
      returningListeners: number;
      playsPerListener: number;
    } | null;
    whenListened: { weekday: number; hour: number; plays: number }[];
    platforms: { platform: string; plays: number; avgListened: number }[];
  };
}

/** SongRef ka shape. */
export interface SongRef {
  songId: string;
  title: string | null;
  artistName: string | null;
  imageKey: string | null;
}

/** AnalyticsOverview ka shape. */
export interface AnalyticsOverview {
  range: { label: AnalyticsRange; start: string | null; end: string };
  kpis: Kpis;
  daily: DailyPoint[];
  topSongs: (SongRef & {
    plays: number;
    completionRate: number;
    skipRate: number | null;
    listenedHours: number | null;
  })[];
  topCompletion: (SongRef & { plays: number; completionRate: number })[];
  skippedIntros: (SongRef & {
    plays: number;
    earlyExits: number;
    earlyExitRate: number;
  })[];
  qualityMix: {
    quality: string;
    plays: number;
    avgStartupMs: number | null;
    rebuffersPerPlay: number;
  }[];
  retention: {
    cohort: string;
    size: number;
    weeks: { week: number; listeners: number; rate: number }[];
  }[];
  lake: { available: boolean; error: string | null };
}

/** useSongAnalytics hook. */
export function useSongAnalytics(id: string, range: AnalyticsRange) {
  return useQuery({
    queryKey: queryKeys.analytics.song(id, range),
    queryFn: ({ signal }) =>
      apiGet<SongAnalytics>(
        `/admin/song/${id}/analytics?range=${range}`,
        signal,
      ),
    placeholderData: keepPreviousData,
    staleTime: 60_000,
  });
}

/** useAnalyticsOverview hook. */
export function useAnalyticsOverview(range: AnalyticsRange) {
  return useQuery({
    queryKey: queryKeys.analytics.overview(range),
    queryFn: ({ signal }) =>
      apiGet<AnalyticsOverview>(
        `/admin/analytics/overview?range=${range}`,
        signal,
      ),
    placeholderData: keepPreviousData,
    staleTime: 60_000,
  });
}

/** Recommendation metric bucket shared by summary, variants, sources, and daily trend. */
export interface RecommendationMetricBucket {
  impressions: number;
  plays: number;
  qualifiedStreams: number;
  completions: number;
  fastSkips10s: number;
  likes: number;
  dislikes: number;
  shares: number;
  rewardSum: number;
  fastSkipRate: number;
  qualifiedStreamRate: number;
  completionRate: number;
}

/** RecommendationMetricsResponse returned by GET /admin/analytics/recommendations. */
export interface RecommendationMetricsResponse {
  range: { label: AnalyticsRange; start: string | null; end: string };
  experiment: {
    banditTrafficPct: number;
    variants: string[];
  };
  summary: RecommendationMetricBucket & {
    catalogCoveragePct: number;
    activeSongs: number;
    uniqueItemsShown: number;
    ndcgAt10: number;
    explorationWinRate: number;
    exploitWinRate: number;
  };
  byVariant: (RecommendationMetricBucket & {
    surface: string;
    algorithmVersion: string;
    ndcgAt10: number;
  })[];
  bySource: (RecommendationMetricBucket & {
    source: string;
  })[];
  daily: (RecommendationMetricBucket & {
    day: string;
  })[];
}

/** useRecommendationMetrics hook. */
export function useRecommendationMetrics(range: AnalyticsRange) {
  return useQuery({
    queryKey: queryKeys.analytics.recommendations(range),
    queryFn: ({ signal }) =>
      apiGet<RecommendationMetricsResponse>(
        `/admin/analytics/recommendations?range=${range}`,
        signal,
      ),
    placeholderData: keepPreviousData,
    staleTime: 30_000,
  });
}
