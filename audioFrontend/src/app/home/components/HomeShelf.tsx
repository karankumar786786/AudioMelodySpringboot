/** Home ki ek line: title, "Show all" link, aur aage-peeche scroll wale cards. Saari shelves isi se banti hain. */
"use client";

import { ChevronLeft, ChevronRight } from "lucide-react";
import Link from "next/link";
import type React from "react";
import { useRef } from "react";

/** HomeShelf ke props. */
interface HomeShelfProps {
  title: string;
  /** Poori list ka page (na ho to "Show all" nahi dikhta). */
  href?: string;
  children: React.ReactNode;
}

const ARROW_CLASS =
  "w-7 h-7 rounded-full bg-zinc-800 hover:bg-zinc-700 flex items-center justify-center text-zinc-400 hover:text-white transition-colors active:scale-95 cursor-pointer";

/** HomeShelf component (kaam upar file header me). */
export function HomeShelf({ title, href, children }: HomeShelfProps) {
  const rowRef = useRef<HTMLDivElement>(null);

  /** Ek screen jitna aage (1) ya peeche (-1). */
  const scroll = (direction: 1 | -1) => {
    const row = rowRef.current;
    row?.scrollBy({
      left: direction * row.clientWidth * 0.8,
      behavior: "smooth",
    });
  };

  return (
    <section className="space-y-3">
      <div className="flex items-center gap-2">
        <h2 className="flex-1 min-w-0 truncate text-xl font-bold text-white tracking-tight">
          {title}
        </h2>
        {href && (
          <Link
            href={href}
            aria-label={`Show all: ${title}`}
            className="mr-1 text-[13px] text-zinc-400 hover:text-white transition-colors"
          >
            Show all
          </Link>
        )}
        <button
          type="button"
          onClick={() => scroll(-1)}
          aria-label={`Scroll ${title} left`}
          className={ARROW_CLASS}
        >
          <ChevronLeft size={16} />
        </button>
        <button
          type="button"
          onClick={() => scroll(1)}
          aria-label={`Scroll ${title} right`}
          className={ARROW_CLASS}
        >
          <ChevronRight size={16} />
        </button>
      </div>
      <div
        ref={rowRef}
        className="flex gap-3 overflow-x-auto no-scrollbar pb-1 snap-x scroll-smooth"
      >
        {children}
      </div>
    </section>
  );
}
