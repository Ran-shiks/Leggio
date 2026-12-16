/** One text-layer item of pdf.js (`TextItem`): only the fields the quote needs. */
export interface QuoteItem {
  str: string;
  /** pdf.js sets it on the last item of a line. */
  hasEOL?: boolean;
  /** Left edge and width in the same unit (used to tell adjacent pieces of a word from separate words). */
  x?: number;
  width?: number;
}

/** Gap (same unit as x/width) up to which two pieces still belong to one word. */
const HAIR = 1.5;

const collapse = (s: string): string => s.replace(/\s+/g, ' ').trim();

/**
 * The text of a PDF highlight with single spaces.
 * String: every run of whitespace (line breaks included) becomes one space, ends trimmed.
 * Items: pieces are joined with one space when the previous one has `hasEOL`, or when both have `x`/`width` and the
 * gap between them is wider than a hair; adjacent pieces (pieces of one word) are joined with no space.
 * A hyphen at the end of a line is left as it is. Never two spaces in a row.
 */
export function normalizeQuote(items: QuoteItem[] | string): string {
  if (typeof items === 'string') return collapse(items);
  let out = '';
  let prev: QuoteItem | null = null;
  for (const item of items) {
    if (!item.str.trim()) {
      if (item.str && prev) prev = { ...prev, hasEOL: prev.hasEOL || item.hasEOL, str: prev.str + ' ' };
      continue;
    }
    if (prev) {
      const apart =
        prev.x !== undefined &&
        prev.width !== undefined &&
        item.x !== undefined &&
        item.x - (prev.x + prev.width) > HAIR;
      if (prev.hasEOL || apart || /\s$/.test(prev.str) || /^\s/.test(item.str)) out += ' ';
    }
    out += item.str;
    prev = item;
  }
  return collapse(out);
}
