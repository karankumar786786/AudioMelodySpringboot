import type { Page, Request, Route } from "@playwright/test";

/** API component (kaam upar file header me). */
export const API = "http://api.test";

/** Role ka shape. */
export type Role = "SUPER_ADMIN" | "ADMIN";

/** ADMIN_USER component (kaam upar file header me). */
export const ADMIN_USER = {
  id: "admin-1",
  email: "admin@onemelody.test",
  name: "Test Admin",
};

/** MockSong ka shape. */
export interface MockSong {
  id: string;
  title: string;
  artistName: string;
  duration: number;
  language: string;
  genre?: string;
  album?: string;
  country?: string;
  imageKey: string;
  songKey?: string;
  status: string;
  isFeatured?: boolean;
  lrclibId?: string;
  totalStreams?: number;
  createdAt?: string;
}

/** Test ke nakli gaane. */
export function makeSongs(): MockSong[] {
  return [
    {
      id: "song-1",
      title: "Midnight Drive",
      artistName: "The Testers",
      duration: 215,
      language: "English",
      genre: "Pop",
      album: "Night Moves",
      country: "India",
      imageKey: "",
      status: "ACTIVE",
      isFeatured: false,
      lrclibId: "0",
      totalStreams: 1200,
      createdAt: "2026-11-01T10:00:00Z",
    },
    {
      id: "song-2",
      title: "Morning Light",
      artistName: "Dawn Chorus",
      duration: 180,
      language: "Hindi",
      genre: "Indie",
      imageKey: "",
      status: "ACTIVE",
      isFeatured: true,
      lrclibId: "0",
      totalStreams: 800,
      createdAt: "2026-10-20T10:00:00Z",
    },
  ];
}

/** Khaali page wala jawab. */
const emptyPage = (page = 0, size = 20) => ({
  content: [],
  page,
  size,
  paginationMetaData: {
    totalCount: 0,
    activeCount: 0,
    blockedCount: 0,
    deletedCount: 0,
  },
});

/** Call ka shape. */
interface Call {
  method: string;
  path: string;
  body: unknown;
}

/**
 * adminBackend, S3 aur ImageKit ka nakli (memory) version. Har call record karta hai taaki test
 * check kar sake app ne kya bheja.
 */
export class MockApi {
  readonly calls: Call[] = [];
  songs: MockSong[] = makeSongs();
  shorts: Array<Record<string, unknown>> = [
    {
      id: "short-1",
      ownerType: "LISTENER",
      userId: "listener-1",
      adminId: null,
      songId: "song-1",
      songTitle: "Midnight Drive",
      caption: "Night drive vibes",
      status: "READY",
      hlsKey: "shorts/short-1/master.m3u8",
      thumbnailKey: null,
      durationMs: 18000,
      width: 720,
      height: 1280,
      likesCount: 4,
      viewsCount: 40,
      reportsCount: 1,
      failureReason: null,
      hiddenReason: null,
      createdAt: "2026-11-24T10:00:00Z",
      publishedAt: "2026-11-24T10:01:00Z",
    },
  ];
  role: Role = "SUPER_ADMIN";

  constructor(private readonly page: Page) {}

  callsTo(method: string, pathPattern: RegExp | string): Call[] {
    return this.calls.filter(
      (c) =>
        c.method === method &&
        (typeof pathPattern === "string"
          ? c.path === pathPattern
          : pathPattern.test(c.path)),
    );
  }

  async install(): Promise<void> {
    await this.page.route(`${API}/**`, (route, request) =>
      this.handleApi(route, request),
    );
    // Presigned S3 PUTs aur ImageKit uploads.
    await this.page.route("http://s3.test/**", (route) =>
      route.fulfill({ status: 200, body: "" }),
    );
    // 12 s ka gaana, har quality me 4 s ke 3 chunks; 240kbps ka chunk 2 nahi (404).
    // Upar wale catch-all ke baad register - isliye in paths pe yahi chalta hai.
    await this.page.route(`${S3}/${HLS_KEY}/**`, (route, request) =>
      fulfillHls(route, new URL(request.url()).pathname),
    );
    await this.page.route("https://upload.imagekit.io/**", (route) =>
      route.fulfill({
        status: 200,
        contentType: "application/json",
        headers: cors(),
        body: JSON.stringify({ filePath: "/songs/images/cover-test.png" }),
      }),
    );
  }

  /** Browser ko OTP ke bina `role` ki tarah login karo. */
  async signIn(role: Role = "SUPER_ADMIN"): Promise<void> {
    this.role = role;
    const user = { ...ADMIN_USER, role };
    await this.page.addInitScript((u) => {
      window.localStorage.setItem("admin_user", JSON.stringify(u));
    }, user);
  }

  private async handleApi(route: Route, request: Request): Promise<void> {
    const url = new URL(request.url());
    const method = request.method();
    if (method === "OPTIONS") {
      await route.fulfill({ status: 204, headers: cors() });
      return;
    }
    let body: unknown = null;
    try {
      body = request.postDataJSON();
    } catch {
      body = request.postData();
    }
    this.calls.push({ method, path: url.pathname, body });

    /** JSON jawab banao. */
    const json = (status: number, data: unknown) =>
      route.fulfill({
        status,
        contentType: "application/json",
        headers: cors(),
        body: JSON.stringify(data),
      });
    const p = url.pathname;
    const page = Number(url.searchParams.get("page") ?? 0);
    const size = Number(url.searchParams.get("size") ?? 20);

    // --- auth ---
    if (p === "/auth/login" || p === "/auth/register")
      return json(200, { tempToken: "temp-token" });
    if (p === "/auth/verify-otp") return json(200, { message: "ok" });
    if (p === "/auth/logout" || p === "/auth/refresh-token")
      return json(200, {});
    if (p === "/api/user/profile") {
      return json(200, {
        ...ADMIN_USER,
        userName: ADMIN_USER.name,
        role: this.role,
        status: "ACTIVE",
      });
    }

    // --- dashboard ---
    if (p === "/admin/dashboard/stats") {
      return json(200, {
        totalSongs: this.songs.length,
        activeSongs: this.songs.length,
        featuredSongs: this.songs.filter((s) => s.isFeatured).length,
        totalArtists: 0,
        activeArtists: 0,
        totalPlaylists: 0,
        activePlaylists: 0,
        totalUsers: 1,
        activeUsers: 1,
        blockedUsers: 0,
        totalJobs: 0,
        pendingJobs: 0,
        failedJobs: 0,
        processingJobs: 0,
        completedJobs: 0,
        recentSongs: this.songs,
        recentJobs: [],
      });
    }

    // --- songs ---
    if (p === "/admin/song" && method === "GET") {
      let rows = this.songs.filter((s) => s.status === "ACTIVE");
      const search = (url.searchParams.get("search") ?? "").toLowerCase();
      if (search)
        rows = rows.filter((s) => s.title.toLowerCase().includes(search));
      if (url.searchParams.get("featured") === "true")
        rows = rows.filter((s) => s.isFeatured);
      return json(200, {
        content: rows.slice(page * size, page * size + size),
        page,
        size,
        paginationMetaData: {
          totalCount: rows.length,
          activeCount: rows.length,
          blockedCount: 0,
          deletedCount: 0,
        },
      });
    }
    if (p === "/admin/song" && method === "POST")
      return json(201, { jobId: "job-new", status: "PENDING" });
    const featured = p.match(/^\/admin\/song\/([^/]+)\/featured$/);
    if (featured && method === "PATCH") {
      const song = this.songs.find((s) => s.id === featured[1]);
      if (!song) return json(404, { error: "Not found" });
      const b = body as { featured?: boolean };
      song.isFeatured = b?.featured ?? !song.isFeatured;
      return json(200, song);
    }
    // --- analytics ---
    if (p === "/admin/analytics/overview") return json(200, analyticsOverview());
    const analytics = p.match(/^\/admin\/song\/([^/]+)\/analytics$/);
    if (analytics) {
      const song = this.songs.find((s) => s.id === analytics[1]);
      return song ? json(200, songAnalytics(song)) : json(404, { error: "Not found" });
    }
    const songDetail = p.match(/^\/admin\/song\/([^/]+)$/);
    if (songDetail && method === "DELETE") {
      const song = this.songs.find((s) => s.id === songDetail[1]);
      if (song) song.status = "DELETED";
      return route.fulfill({ status: 204, headers: cors(), body: "" });
    }
    if (songDetail && method === "GET") {
      const song = this.songs.find((s) => s.id === songDetail[1]);
      return song ? json(200, song) : json(404, { error: "Not found" });
    }

    // --- shorts ---
    if (p === "/admin/shorts" && method === "GET") {
      const status = url.searchParams.get("status");
      const rows = this.shorts.filter((x) => !status || x.status === status);
      return json(200, {
        content: rows.slice(page * size, page * size + size),
        page,
        size,
        paginationMetaData: {
          totalCount: rows.length,
          activeCount: rows.length,
          blockedCount: 0,
          deletedCount: 0,
        },
      });
    }
    if (p === "/admin/shorts/reports") return json(200, emptyPage(page, size));
    const shortAction = p.match(/^\/admin\/shorts\/([^/]+)\/(hide|unhide)$/);
    if (shortAction && method === "POST") {
      const short = this.shorts.find((x) => x.id === shortAction[1]);
      if (!short) return json(404, { message: "Short not found" });
      short.status = shortAction[2] === "hide" ? "HIDDEN" : "READY";
      return json(200, short);
    }

    // --- uploads ---
    if (
      p === "/webhook/internal/song-upload-url" ||
      p === "/webhook/internal/video-upload-url"
    ) {
      return json(200, {
        preSignedUrl: "http://s3.test/upload/temp-audio",
        key: "temp/audio-test",
      });
    }
    if (p === "/webhook/internal/image-upload-param") {
      return json(200, {
        key: "cover-test",
        param: { signature: "sig", expire: 9999999999, token: "tok" },
      });
    }

    // --- baaki sab jo screens chhooti hain: khaali lists aur summaries ---
    if (/^\/admin\/(artist|playlist|account|jobs|delete-jobs)$/.test(p))
      return json(200, emptyPage(page, size));
    if (p.endsWith("/summary")) {
      return json(200, {
        totalJobs: 0,
        currentlyProcessing: 0,
        pendingQueued: 0,
        completed: 0,
        failed: 0,
        stageBreakdown: {},
      });
    }
    if (p.endsWith("/active")) return json(200, []);
    if (p === "/admin/jobs/queues")
      return json(200, {
        totalQueued: 0,
        overallStatus: "HEALTHY",
        queues: [],
      });
    if (p === "/admin/system/health")
      return json(200, {
        timestamp: new Date().toISOString(),
        adminBackend: { status: "UP" },
      });

    return json(404, { error: `No mock for ${method} ${p}` });
  }
}

/** CORS headers. */
function cors(): Record<string, string> {
  return {
    "Access-Control-Allow-Origin": `http://localhost:${process.env.E2E_PORT ?? 3100}`,
    "Access-Control-Allow-Credentials": "true",
    "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,DELETE,OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type,X-Admin-Client,X-TEMP-TOKEN",
  };
}

// ---- HLS + analytics ka nakli data ----------------------------------------------------

export const S3 = "http://s3.test";
/** HLS_KEY component (kaam upar file header me). */
export const HLS_KEY = "songs/hls-test";
const QUALITIES = ["128kbps", "240kbps", "320kbps"];

/** HLS ki nakli files ka jawab. */
function fulfillHls(route: Route, path: string) {
  const rel = path.slice(`/${HLS_KEY}/`.length);
  const headers = { "Access-Control-Allow-Origin": "*" };
  /** Text jawab. */
  const text = (body: string) =>
    route.fulfill({ status: 200, headers, contentType: "application/vnd.apple.mpegurl", body });
  if (rel === "master.m3u8") {
    return text(
      [
        "#EXTM3U",
        "#EXT-X-VERSION:7",
        ...QUALITIES.flatMap((q) => [
          `#EXT-X-STREAM-INF:BANDWIDTH=${Number.parseInt(q, 10) * 1000},CODECS="mp4a.40.2"`,
          `audio/${q}/playlist.m3u8`,
        ]),
      ].join("\n"),
    );
  }
  const m = rel.match(/^audio\/(\d+kbps)\/(.+)$/);
  if (!m) return route.fulfill({ status: 404, headers, body: "" });
  const [, q, file] = m;
  if (file === "playlist.m3u8") {
    return text(
      [
        "#EXTM3U",
        "#EXT-X-VERSION:7",
        "#EXT-X-TARGETDURATION:4",
        "#EXT-X-PLAYLIST-TYPE:VOD",
        '#EXT-X-MAP:URI="init.mp4"',
        ...[0, 1, 2].flatMap((i) => ["#EXTINF:4.000,", `${q}_${String(i).padStart(5, "0")}.m4s`]),
        "#EXT-X-ENDLIST",
      ].join("\n"),
    );
  }
  if (file === "init.mp4") return route.fulfill({ status: 200, headers, body: Buffer.alloc(800) });
  if (q === "240kbps" && file.endsWith("_00002.m4s")) return route.fulfill({ status: 404, headers, body: "" });
  // 4 s me bilkul likhe bitrate jitne bytes.
  return route.fulfill({ status: 200, headers, body: Buffer.alloc((Number.parseInt(q, 10) * 1000 * 4) / 8) });
}

/** Aaj se peeche n din ki dates. */
function days(n: number) {
  return Array.from({ length: n }, (_, i) => {
    const d = new Date(Date.UTC(2026, 10, 20 + i));
    return d.toISOString().slice(0, 10);
  });
}

const kpis = {
  current: {
    source: "events",
    plays: 120,
    listeners: 45,
    qualifiedStreams: 100,
    completions: 60,
    completionRate: 0.5,
    skips: 30,
    skipRate: 0.25,
    avgListened: 0.62,
    listenedHours: 4.2,
    returningListeners: 12,
    playsPerListener: 2.67,
  },
  previous: null,
  change: { plays: 0.2, listeners: null, qualifiedStreams: 0.1, completions: 0, completionRate: -0.05, skips: null, listenedHours: 0.3 },
};

/** Ek gaane ka nakli analytics. */
export function songAnalytics(song: MockSong) {
  const seconds = Array.from({ length: 12 }, (_, sec) => {
    const listens = sec >= 6 && sec < 9 ? 90 : 100 - sec * 4;
    return { sec, listens, exits: 2, skips: sec === 3 ? 5 : 0, seeksAway: 0, seeksInto: sec === 6 ? 8 : 0, retention: listens / 100 };
  });
  return {
    song: {
      id: song.id,
      title: song.title,
      artistName: song.artistName,
      duration: 12,
      songKey: HLS_KEY,
      imageKey: "",
      status: song.status,
      totalStreams: song.totalStreams ?? 0,
    },
    range: { label: "30d", start: "2026-10-28", end: "2026-11-26" },
    kpis,
    engagement: { favourites: 7, playlistAdds: 3, shorts: 1 },
    daily: days(5).map((day, i) => ({ day, plays: 20 + i * 2, completions: 10 + i, skips: 5, qualifiedStreams: 18, listenedHours: 0.8 })),
    timeline: {
      seconds,
      hooks: [{ startSec: 6, endSec: 9, score: 40 }],
      summary: { trackedPlays: 100, peakSec: 0, earlyExitRate: 1, totalSkips: 5, totalSeeks: 8 },
    },
    quality: [
      { quality: "auto", platform: "ios", plays: 80, listenedHours: 3, avgStartupMs: 420, rebuffersPerPlay: 0.1, rebufferMsPerPlay: 120, stallRatio: 0.002 },
      { quality: "320kbps", platform: "web", plays: 40, listenedHours: 1.2, avgStartupMs: 610, rebuffersPerPlay: 0.3, rebufferMsPerPlay: 400, stallRatio: 0.01 },
    ],
    lake: {
      available: true,
      error: null,
      audience: { plays: 120, listeners: 45, returningListeners: 12, playsPerListener: 2.67 },
      whenListened: [
        { weekday: 0, hour: 9, plays: 12 },
        { weekday: 4, hour: 21, plays: 30 },
      ],
      platforms: [
        { platform: "ios", plays: 80, avgListened: 0.7 },
        { platform: "web", plays: 40, avgListened: 0.5 },
      ],
    },
  };
}

/** Nakli analytics overview. */
export function analyticsOverview() {
  return {
    range: { label: "30d", start: "2026-10-28", end: "2026-11-26" },
    kpis,
    daily: days(5).map((day, i) => ({ day, plays: 100 + i * 10, listeners: 40 + i, completions: 50, skips: 20 })),
    topSongs: [
      { songId: "song-1", title: "Midnight Drive", artistName: "The Testers", imageKey: null, plays: 120, completionRate: 0.5, skipRate: 0.25, listenedHours: 4.2 },
    ],
    topCompletion: [],
    skippedIntros: [
      { songId: "song-2", title: "Morning Light", artistName: "Dawn Chorus", imageKey: null, plays: 40, earlyExits: 20, earlyExitRate: 0.5 },
    ],
    qualityMix: [{ quality: "auto", plays: 80, avgStartupMs: 420, rebuffersPerPlay: 0.1 }],
    retention: [{ cohort: "2026-11-02", size: 10, weeks: [{ week: 0, listeners: 10, rate: 1 }, { week: 1, listeners: 4, rate: 0.4 }] }],
    lake: { available: true, error: null },
  };
}
