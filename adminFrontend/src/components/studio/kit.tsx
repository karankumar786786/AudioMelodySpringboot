/** Redesign (design/admin/*) ke chhote shared tukde: page header, stat card, panel, tag, buttons, tabs, step bars. */
"use client";

import { Search } from "lucide-react";
import Link from "next/link";
import type { ReactNode } from "react";

/** Page ka upar wala hissa: title + subtitle, search box, aur ek main button. */
export function PageHeader({
  title,
  subtitle,
  search,
  action,
}: {
  title: string;
  subtitle?: ReactNode;
  search?: {
    placeholder: string;
    value: string;
    onChange: (v: string) => void;
    onSubmit?: () => void;
    width?: number;
  };
  action?: ReactNode;
}) {
  return (
    <div className="flex items-center gap-3">
      <div className="flex flex-col gap-1 min-w-0">
        <h1 className="text-2xl leading-8 font-semibold tracking-[-0.015em] text-foreground">
          {title}
        </h1>
        {subtitle ? (
          <p className="text-sm leading-5 text-zinc-500 truncate">{subtitle}</p>
        ) : null}
      </div>
      <div className="flex-1" />
      {search ? <SearchBox {...search} /> : null}
      {action}
    </div>
  );
}

/** Gol search box (design ki .search). */
export function SearchBox({
  placeholder,
  value,
  onChange,
  onSubmit,
  width = 320,
}: {
  placeholder: string;
  value: string;
  onChange: (v: string) => void;
  onSubmit?: () => void;
  width?: number;
}) {
  return (
    <label
      className="h-10 rounded-full border border-white/16 bg-white/4 pl-4 pr-3.5 flex items-center gap-2.5 text-sm focus-within:border-white/30 transition-colors"
      style={{ width }}
    >
      <input
        value={value}
        onChange={(e) => onChange(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === "Enter" && onSubmit) onSubmit();
        }}
        placeholder={placeholder}
        className="flex-1 min-w-0 bg-transparent outline-none text-foreground placeholder:text-zinc-500"
      />
      <Search className="w-[18px] h-[18px] text-zinc-400 shrink-0" />
    </label>
  );
}

/** Safed primary button (design ki .btn). href ho to link banta hai. */
export function PrimaryButton({
  children,
  onClick,
  href,
  icon,
  type = "button",
  disabled,
}: {
  children: ReactNode;
  onClick?: () => void;
  href?: string;
  icon?: ReactNode;
  type?: "button" | "submit";
  disabled?: boolean;
}) {
  const cls =
    "inline-flex items-center gap-2 h-10 px-4 rounded-[10px] bg-white text-[#0b0a10] text-sm font-semibold hover:bg-zinc-200 active:scale-[0.98] transition-all whitespace-nowrap disabled:opacity-50 cursor-pointer";
  if (href)
    return (
      <Link href={href} className={cls}>
        {icon}
        {children}
      </Link>
    );
  return (
    <button type={type} onClick={onClick} className={cls} disabled={disabled}>
      {icon}
      {children}
    </button>
  );
}

/** Border wala halka button (Refresh, Retry jaise). */
export function GhostButton({
  children,
  onClick,
  icon,
  disabled,
}: {
  children: ReactNode;
  onClick?: () => void;
  icon?: ReactNode;
  disabled?: boolean;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      className="inline-flex items-center gap-2 h-10 px-4 rounded-[10px] border border-white/16 text-sm font-semibold text-foreground hover:bg-white/6 transition-colors whitespace-nowrap disabled:opacity-50 cursor-pointer"
    >
      {icon}
      {children}
    </button>
  );
}

/** KPI card: chhota label, mono bada number, neeche hint. */
export function StatCard({
  label,
  value,
  hint,
  tone = "muted",
  children,
}: {
  label: string;
  value?: ReactNode;
  hint?: ReactNode;
  tone?: "muted" | "ok" | "warn" | "bad";
  children?: ReactNode;
}) {
  const toneCls = {
    muted: "text-zinc-500",
    ok: "text-success",
    warn: "text-warning",
    bad: "text-danger",
  }[tone];
  return (
    <div className="flex-1 min-w-0 bg-card border border-white/8 rounded-[14px] p-5 flex flex-col gap-1.5">
      <span className="text-xs font-medium tracking-[0.02em] uppercase text-zinc-500">
        {label}
      </span>
      {value !== undefined ? (
        <span className="font-mono font-semibold text-[28px] leading-[34px] tracking-[-0.02em] text-foreground truncate">
          {value}
        </span>
      ) : null}
      {hint !== undefined ? (
        <span className={`font-mono text-xs truncate ${toneCls}`}>{hint}</span>
      ) : null}
      {children}
    </div>
  );
}

/** 4 stat cards ki row. */
export function StatRow({ children }: { children: ReactNode }) {
  return <div className="flex gap-4">{children}</div>;
}

/** Bordered surface panel (design ki .panel). */
export function Panel({
  children,
  className = "",
  padded = true,
}: {
  children: ReactNode;
  className?: string;
  padded?: boolean;
}) {
  return (
    <div
      className={`bg-card border border-white/8 rounded-[14px] ${padded ? "px-5 py-[18px]" : ""} ${className}`}
    >
      {children}
    </div>
  );
}

/** Table header ka chhota uppercase label. */
export function ColLabel({
  children,
  className = "",
}: {
  children?: ReactNode;
  className?: string;
}) {
  return (
    <span
      className={`text-xs font-medium tracking-[0.02em] uppercase text-zinc-500 ${className}`}
    >
      {children}
    </span>
  );
}

/** Chhota tag: live = hara, warn = amber, bad = laal, brand = safed. */
export function Tag({
  children,
  tone = "default",
  dot = false,
}: {
  children: ReactNode;
  tone?: "default" | "live" | "warn" | "bad" | "brand" | "info";
  dot?: boolean;
}) {
  const cls = {
    default: "bg-surface-2 text-zinc-400",
    live: "bg-success/14 text-success",
    warn: "bg-warning/14 text-warning",
    bad: "bg-danger/14 text-danger",
    brand: "bg-white text-[#0b0a10]",
    info: "bg-info/14 text-info",
  }[tone];
  return (
    <span
      className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-[13px] leading-[18px] whitespace-nowrap ${cls}`}
    >
      {dot ? <span className="w-1.5 h-1.5 rounded-full bg-current" /> : null}
      {children}
    </span>
  );
}

/** Gol filter chip (genre / issue filters). */
export function Chip({
  children,
  active,
  onClick,
}: {
  children: ReactNode;
  active?: boolean;
  onClick?: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={`px-3.5 py-[7px] rounded-full text-[13px] font-medium whitespace-nowrap transition-colors cursor-pointer ${
        active
          ? "bg-white text-[#0b0a10]"
          : "bg-surface-2 text-foreground hover:bg-surface-3"
      }`}
    >
      {children}
    </button>
  );
}

/** Segmented tabs (Ingestion / Cascade delete, All shorts / Reported). */
export function Segmented<T extends string>({
  value,
  onChange,
  options,
}: {
  value: T;
  onChange: (v: T) => void;
  options: { value: T; label: string; count?: number }[];
}) {
  return (
    <div className="inline-flex p-1 rounded-xl border border-white/8 bg-card">
      {options.map((o) => (
        <button
          key={o.value}
          type="button"
          onClick={() => onChange(o.value)}
          className={`px-5 py-2 rounded-lg text-[15px] transition-colors cursor-pointer ${
            value === o.value
              ? "bg-surface-2 text-foreground"
              : "text-zinc-400 hover:text-foreground"
          }`}
        >
          {o.label}
          {o.count !== undefined ? (
            <span className="ml-1.5 font-mono text-xs text-zinc-500">
              {o.count.toLocaleString("en-IN")}
            </span>
          ) : null}
        </button>
      ))}
    </div>
  );
}

/** Chhota dropdown jaisa select (All statuses, Newest first). */
export function SelectPill<T extends string>({
  value,
  onChange,
  options,
  prefix,
}: {
  value: T;
  onChange: (v: T) => void;
  options: { value: T; label: string }[];
  prefix?: string;
}) {
  return (
    <label className="relative inline-flex items-center h-9 pl-3.5 pr-8 rounded-lg bg-surface-2 text-sm text-zinc-300 hover:bg-surface-3 transition-colors cursor-pointer">
      <span className="pointer-events-none whitespace-nowrap">
        {prefix}
        {options.find((o) => o.value === value)?.label}
      </span>
      <span className="pointer-events-none absolute right-3 top-1/2 -translate-y-1/2 border-x-4 border-x-transparent border-t-[5px] border-t-zinc-300" />
      <select
        value={value}
        onChange={(e) => onChange(e.target.value as T)}
        className="absolute inset-0 opacity-0 cursor-pointer"
      >
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
    </label>
  );
}

/** Cover image ka chhota square. */
export function Cover({
  src,
  size = 40,
  rounded = 8,
  alt = "",
}: {
  src?: string | null;
  size?: number;
  rounded?: number;
  alt?: string;
}) {
  return src ? (
    // biome-ignore lint/performance/noImgElement: CDN thumbnail, next/image ki zaroorat nahi
    <img
      src={src}
      alt={alt}
      className="object-cover shrink-0 bg-surface-2"
      style={{ width: size, height: size, borderRadius: rounded }}
    />
  ) : (
    <div
      className="shrink-0 bg-surface-2"
      style={{ width: size, height: size, borderRadius: rounded }}
    />
  );
}

/** Title + mono subtitle wala song cell. */
export function SongCell({
  cover,
  title,
  subtitle,
  size = 40,
}: {
  cover?: string | null;
  title: ReactNode;
  subtitle?: ReactNode;
  size?: number;
}) {
  return (
    <div className="flex items-center gap-3 min-w-0">
      <Cover src={cover} size={size} />
      <div className="flex flex-col min-w-0">
        <span className="text-[15px] leading-[22px] text-foreground truncate">
          {title}
        </span>
        {subtitle ? (
          <span className="font-mono text-xs text-zinc-500 truncate">
            {subtitle}
          </span>
        ) : null}
      </div>
    </div>
  );
}

/** Ek bar ka rang: done = hara, running = peela, failed = laal, todo = khaali. */
export type BarState = "done" | "running" | "failed" | "todo";

/** Patle segmented bars (pipeline steps): done = hara, chalu = amber, fail = laal. */
export function StepBars({
  bars,
  width,
}: {
  /** Har bar ka state, stage ke kram me (JobSteps ka stepState banata hai). */
  bars: BarState[];
  width?: number;
}) {
  const colour: Record<BarState, string> = {
    done: "bg-success",
    running: "bg-warning animate-pulse",
    failed: "bg-danger",
    todo: "bg-surface-3",
  };
  return (
    <div className="flex gap-1" style={width ? { width } : undefined}>
      {bars.map((b, i) => (
        // biome-ignore lint/suspicious/noArrayIndexKey: bars ki jagah fixed hai
        <i key={i} className={`flex-1 h-1.5 rounded-[3px] ${colour[b]}`} />
      ))}
    </div>
  );
}

/** Khaali state (Shorts jaisa): icon, heading, text, button. */
export function EmptyState({
  icon,
  title,
  text,
  action,
}: {
  icon: ReactNode;
  title: string;
  text: ReactNode;
  action?: ReactNode;
}) {
  return (
    <div className="flex flex-col items-center justify-center text-center gap-4 py-24">
      <div className="w-20 h-20 rounded-full bg-surface-2 flex items-center justify-center text-zinc-400">
        {icon}
      </div>
      <h3 className="text-[17px] font-semibold text-foreground">{title}</h3>
      <p className="text-[15px] leading-[22px] text-zinc-400 max-w-md">
        {text}
      </p>
      {action}
    </div>
  );
}

/** Page ka wrapper: design jaisa padding aur gap. */
export function PageShell({ children }: { children: ReactNode }) {
  return (
    <div className="px-8 py-7 flex flex-col gap-6 min-h-full">{children}</div>
  );
}

/** "Showing 1-10 of 324" + page numbers. */
export function Pager({
  page,
  totalPages,
  total,
  pageSize,
  onPage,
}: {
  page: number;
  totalPages: number;
  total: number;
  pageSize: number;
  onPage: (p: number) => void;
}) {
  const from = total === 0 ? 0 : (page - 1) * pageSize + 1;
  const to = Math.min(page * pageSize, total);
  const pages: (number | "…")[] = [];
  for (let p = 1; p <= totalPages; p++) {
    if (p === 1 || p === totalPages || Math.abs(p - page) <= 1) pages.push(p);
    else if (pages[pages.length - 1] !== "…") pages.push("…");
  }
  const btn =
    "min-w-8 h-8 px-2 rounded-lg font-mono text-sm flex items-center justify-center transition-colors";
  return (
    <div className="flex items-center justify-between pt-4">
      <span className="font-mono text-sm text-zinc-500">
        Showing {from}-{to} of {total.toLocaleString("en-IN")}
      </span>
      {totalPages > 1 ? (
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            disabled={page <= 1}
            onClick={() => onPage(page - 1)}
            className={`${btn} text-zinc-400 hover:bg-surface-2 disabled:opacity-30`}
          >
            ‹
          </button>
          {pages.map((p, i) =>
            p === "…" ? (
              // biome-ignore lint/suspicious/noArrayIndexKey: "…" ki jagah fixed hai
              <span key={`gap-${i}`} className={`${btn} text-zinc-500`}>
                …
              </span>
            ) : (
              <button
                key={p}
                type="button"
                onClick={() => onPage(p)}
                className={`${btn} ${p === page ? "bg-surface-2 text-foreground" : "text-zinc-400 hover:bg-surface-2"}`}
              >
                {p}
              </button>
            ),
          )}
          <button
            type="button"
            disabled={page >= totalPages}
            onClick={() => onPage(page + 1)}
            className={`${btn} text-zinc-400 hover:bg-surface-2 disabled:opacity-30`}
          >
            ›
          </button>
        </div>
      ) : null}
    </div>
  );
}

/** Indian style comma ke saath number. */
export const num = (n?: number | null) =>
  typeof n === "number" ? n.toLocaleString("en-IN") : "—";

/** ms ko "7m 09s" banata hai. */
export function fmtMs(ms?: number | null) {
  if (!ms || ms <= 0) return "—";
  const s = Math.round(ms / 1000);
  const m = Math.floor(s / 60);
  const r = s % 60;
  if (m >= 60)
    return `${Math.floor(m / 60)}h ${String(m % 60).padStart(2, "0")}m`;
  return m ? `${m}m ${String(r).padStart(2, "0")}s` : `${r}s`;
}

/** "11 Nov" jaisa chhota date. */
export function shortDate(iso?: string | null, withTime = false) {
  if (!iso) return "—";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "—";
  const base = d.toLocaleDateString("en-GB", {
    day: "numeric",
    month: "short",
  });
  if (!withTime) return base;
  return `${base}, ${d.toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit" })}`;
}
