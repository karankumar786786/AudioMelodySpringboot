/** Server pages wali table ki state ka hook. */
"use client";

import type { PaginationState, RowSelectionState } from "@tanstack/react-table";
import { useCallback, useEffect, useRef, useState } from "react";

/**
 * Server se pages wali list ki state: page, size, debounce search aur filters.
 * Search ya filter badle to pehla page.
 */
export function useServerTable<F extends Record<string, string>>({
  initialFilters,
  initialPageSize = 20,
  initialSearch = "",
  debounceMs = 300,
}: {
  initialFilters: F;
  initialPageSize?: number;
  /** URL (?q=) se aaya search, pehli baar me hi laga do. */
  initialSearch?: string;
  debounceMs?: number;
}) {
  const [pagination, setPagination] = useState<PaginationState>({
    pageIndex: 0,
    pageSize: initialPageSize,
  });
  const [search, setSearch] = useState(initialSearch);
  const [debouncedSearch, setDebouncedSearch] = useState(initialSearch.trim());
  const initial = useRef(initialFilters);
  const [filters, setFilters] = useState<F>(initialFilters);
  const [rowSelection, setRowSelection] = useState<RowSelectionState>({});

  useEffect(() => {
    const t = setTimeout(() => {
      setDebouncedSearch((prev) => {
        const next = search.trim();
        if (prev !== next) setPagination((p) => ({ ...p, pageIndex: 0 }));
        return next;
      });
    }, debounceMs);
    return () => clearTimeout(t);
  }, [search, debounceMs]);

  const setFilter = useCallback(<K extends keyof F>(key: K, value: F[K]) => {
    setFilters((prev) => ({ ...prev, [key]: value }));
    setPagination((p) => ({ ...p, pageIndex: 0 }));
  }, []);

  const reset = useCallback(() => {
    setSearch("");
    setDebouncedSearch("");
    setFilters(initial.current);
    setPagination((p) => ({ ...p, pageIndex: 0 }));
  }, []);

  return {
    pagination,
    setPagination,
    search,
    setSearch,
    debouncedSearch,
    filters,
    setFilter,
    reset,
    rowSelection,
    setRowSelection,
    /** Admin API ki har list ke common query params. */
    params: {
      page: pagination.pageIndex,
      size: pagination.pageSize,
      search: debouncedSearch,
      ...filters,
    },
  };
}
