/** US-3.16: how wide the reading column is on the PC, as a share of the space available for the book. */
export const READING_WIDTHS = ['narrow', 'medium', 'wide', 'full'] as const;
export type ReadingWidth = (typeof READING_WIDTHS)[number];

const KEY = 'leggio.readingWidth';

/** The remembered choice; null when the person never chose (the column then follows the window size). */
export function savedReadingWidth(): ReadingWidth | null {
  try {
    const stored = localStorage.getItem(KEY);
    return READING_WIDTHS.find((w) => w === stored) ?? null;
  } catch {
    return null;
  }
}

export interface ReadingWidthControl {
  /** The width in use (Medium while nothing was chosen). */
  get(): ReadingWidth;
  set(width: ReadingWidth): void;
  onChange(listener: () => void): void;
}

/** Keeps the choice in `localStorage` and mirrors it in `data-reading-width` of `root` (the layout CSS reads it). */
export function createReadingWidth(root: HTMLElement): ReadingWidthControl {
  let current = savedReadingWidth();
  const listeners: Array<() => void> = [];
  const show = (): void => {
    if (current) root.dataset.readingWidth = current;
    else delete root.dataset.readingWidth;
  };
  show();
  return {
    get: () => current ?? 'medium',
    set(width) {
      current = width;
      try {
        localStorage.setItem(KEY, width);
      } catch {
        /* storage not available */
      }
      show();
      listeners.forEach((l) => l());
    },
    onChange: (l) => listeners.push(l),
  };
}
