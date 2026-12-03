/** App-wide toast provider. */
"use client";

import {
  createContext,
  type ReactNode,
  useCallback,
  useContext,
  useMemo,
  useState,
} from "react";
import { Toast, type ToastType } from "@/components/Toast";

/** ShowToast ka shape. */
type ShowToast = (message: string, type?: ToastType) => void;

const ToastContext = createContext<ShowToast | null>(null);

/** Poore app ka ek toast - pages aur hooks share karte hain. */
export function ToastProvider({ children }: { children: ReactNode }) {
  const [toast, setToast] = useState<{
    message: string;
    type: ToastType;
    id: number;
  } | null>(null);

  const show = useCallback<ShowToast>((message, type = "success") => {
    setToast({ message, type, id: Date.now() });
  }, []);
  const close = useCallback(() => setToast(null), []);

  return (
    <ToastContext.Provider value={show}>
      {children}
      {toast && (
        <Toast
          key={toast.id}
          message={toast.message}
          type={toast.type}
          onClose={close}
        />
      )}
    </ToastContext.Provider>
  );
}

/** useToast hook. */
export function useToast(): ShowToast {
  const ctx = useContext(ToastContext);
  // Provider ke bahar (alag render) - kuch na karo.
  return useMemo(() => ctx ?? (() => {}), [ctx]);
}
