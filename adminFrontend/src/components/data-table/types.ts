/** Data table ke types (column meta). */
import type { RowData } from "@tanstack/react-table";

declare module "@tanstack/react-table" {
  // biome-ignore lint/correctness/noUnusedVariables: generics TanStack ke declaration se milne chahiye
  interface ColumnMeta<TData extends RowData, TValue> {
    /** Column menu aur CSV header ka naam. Default: header string. */
    label?: string;
    /** CSV me jaane wali value. Default accessor value; `false` = column nahi. */
    csv?: ((row: TData) => unknown) | false;
    headerClassName?: string;
    cellClassName?: string;
  }
}
