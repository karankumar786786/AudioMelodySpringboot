/** Catalog lists ka status filter. */
"use client";

import { SegmentedFilter } from "@/components/data-table/Toolbar";

/** CatalogStatus ka shape. */
export type CatalogStatus = "ACTIVE" | "DELETED" | "ALL";

/** Catalog lists ka status filter; default ACTIVE. */
export function CatalogStatusFilter({
  value,
  onChange,
}: {
  value: CatalogStatus;
  onChange: (v: CatalogStatus) => void;
}) {
  return (
    <SegmentedFilter<CatalogStatus>
      label="Status"
      value={value}
      onChange={onChange}
      options={[
        { value: "ACTIVE", label: "Active" },
        { value: "DELETED", label: "Deleted" },
        { value: "ALL", label: "All" },
      ]}
    />
  );
}
