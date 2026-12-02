/** Chhote common helpers. */
import { clsx, type ClassValue } from "clsx";
import { twMerge } from "tailwind-merge";

/** CSS class names jodo (Tailwind ke takrav wali classes ko twMerge sambhalta hai). */
export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs));
}
