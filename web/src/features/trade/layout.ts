export type Layout = { book: number; form: number; panel: number };

export const PANEL_HEIGHT = 420;
export const PANEL_PEEK = 40;

export const DEFAULT_LAYOUT: Layout = { book: 460, form: 360, panel: PANEL_PEEK };
export const MIN = { chart: 480, book: 260, form: 300, panel: PANEL_PEEK } as const;
export const DIVIDER = 4;

export function clampLayout(l: Layout, width: number, height: number): Layout {
  const form = Math.max(MIN.form, Math.min(l.form, width - 2 * DIVIDER - MIN.book - MIN.chart));
  const book = Math.max(MIN.book, Math.min(l.book, width - 2 * DIVIDER - form - MIN.chart));
  const panel = Math.max(MIN.panel, Math.min(l.panel, PANEL_HEIGHT, Math.floor(height / 2)));
  return { book: Math.max(MIN.book, book), form: Math.max(MIN.form, form), panel };
}

export function dragColumn(l: Layout, divider: "chart-book" | "book-form", dx: number): Layout {
  if (divider === "chart-book") return { ...l, book: l.book - dx };
  const moved = Math.min(dx, l.form - MIN.form);
  return { ...l, book: Math.max(MIN.book, l.book + moved), form: l.form - moved };
}

const KEY = "trade-layout-2";
export function loadLayout(): Layout {
  try {
    const raw = localStorage.getItem(KEY);
    if (!raw) return DEFAULT_LAYOUT;
    const parsed = JSON.parse(raw) as Partial<Layout>;
    return { ...DEFAULT_LAYOUT, ...Object.fromEntries(Object.entries(parsed).filter(([, v]) => typeof v === "number" && Number.isFinite(v))) };
  } catch {
    return DEFAULT_LAYOUT;
  }
}
export function saveLayout(l: Layout) {
  try { localStorage.setItem(KEY, JSON.stringify(l)); } catch { /* a private window; the layout just does not persist */ }
}
