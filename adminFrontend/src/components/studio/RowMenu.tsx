/** Row ke aakhir me "⋯" button: click pe chhota menu (design ki tarah ek hi button). */
"use client";

import { MoreHorizontal } from "lucide-react";
import Link from "next/link";
import { type ReactNode, useEffect, useRef, useState } from "react";

/** Menu ka ek item: href ho to link, warna onClick. */
export interface RowMenuItem {
  label: string;
  icon?: ReactNode;
  onClick?: () => void;
  href?: string;
  danger?: boolean;
  disabled?: boolean;
}

/** RowMenu component. */
export function RowMenu({
  items,
  label = "Actions",
}: {
  items: (RowMenuItem | false | null | undefined)[];
  label?: string;
}) {
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);
  const list = items.filter(Boolean) as RowMenuItem[];

  // Bahar click ya Escape pe band
  useEffect(() => {
    if (!open) return;
    const onDown = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node))
        setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && setOpen(false);
    document.addEventListener("mousedown", onDown);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("mousedown", onDown);
      document.removeEventListener("keydown", onKey);
    };
  }, [open]);

  if (list.length === 0) return null;
  const itemCls = (it: RowMenuItem) =>
    `w-full flex items-center gap-2.5 px-3 py-2 rounded-lg text-sm text-left transition-colors disabled:opacity-40 cursor-pointer ${
      it.danger
        ? "text-danger hover:bg-danger/10"
        : "text-zinc-300 hover:bg-white/6 hover:text-white"
    }`;

  return (
    // biome-ignore lint/a11y/noStaticElementInteractions: sirf row click ko rokta hai
    // biome-ignore lint/a11y/useKeyWithClickEvents: keyboard button pe hai
    <div
      className="relative inline-block"
      ref={ref}
      onClick={(e) => e.stopPropagation()}
    >
      <button
        type="button"
        aria-label={label}
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((o) => !o)}
        className="w-8 h-8 rounded-lg flex items-center justify-center text-zinc-400 hover:text-white hover:bg-white/6 transition-colors cursor-pointer"
      >
        <MoreHorizontal className="w-5 h-5" />
      </button>
      {open && (
        <div
          role="menu"
          className="absolute right-0 top-9 z-40 min-w-48 p-1.5 rounded-xl border border-white/10 bg-surface-2 shadow-2xl text-left"
        >
          {list.map((it) =>
            it.href ? (
              <Link
                key={it.label}
                href={it.href}
                role="menuitem"
                className={itemCls(it)}
                onClick={() => setOpen(false)}
              >
                {it.icon}
                {it.label}
              </Link>
            ) : (
              <button
                key={it.label}
                type="button"
                role="menuitem"
                disabled={it.disabled}
                className={itemCls(it)}
                onClick={() => {
                  setOpen(false);
                  it.onClick?.();
                }}
              >
                {it.icon}
                {it.label}
              </button>
            ),
          )}
        </div>
      )}
    </div>
  );
}
