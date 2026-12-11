"use client";

import { useState } from "react";

export function usePage<T>(rows: T[], perPage: number) {
  const [page, setPage] = useState(0);
  const pages = Math.max(1, Math.ceil(rows.length / perPage));
  const current = Math.min(page, pages - 1);
  return { current, pages, setPage, rows: rows.slice(current * perPage, (current + 1) * perPage) };
}

export function Pager({ current, pages, onPage }: { current: number; pages: number; onPage: (page: number) => void }) {
  if (pages <= 1) return null;
  return (
    <div className="flex items-center gap-2">
      <span className="font-mono mr-1">{current + 1} / {pages}</span>
      <button className="btn btn-sm" disabled={current === 0} onClick={() => onPage(current - 1)}>Previous</button>
      <button className="btn btn-sm" disabled={current === pages - 1} onClick={() => onPage(current + 1)}>Next</button>
    </div>
  );
}

export function MorePager({ page, more, onPage }: { page: number; more: boolean; onPage: (page: number) => void }) {
  if (page === 0 && !more) return null;
  return (
    <div className="flex items-center gap-2 ml-auto">
      <span className="font-mono mr-1">Page {page + 1}</span>
      <button className="btn btn-sm" disabled={page === 0} onClick={() => onPage(page - 1)}>Previous</button>
      <button className="btn btn-sm" disabled={!more} onClick={() => onPage(page + 1)}>Next</button>
    </div>
  );
}
