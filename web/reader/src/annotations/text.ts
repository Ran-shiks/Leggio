/** Text helpers shared by the EPUB and PDF surfaces: character offsets <-> DOM ranges, quote search. */

export interface TextMap {
  text: string;
  nodes: Array<{ node: Text; start: number }>;
}

/** All text nodes under `root`, in order (the same text `Range.toString()` would join). */
export function textMap(root: Node): TextMap {
  const doc = root.ownerDocument ?? (root as Document);
  const walker = doc.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  const nodes: TextMap['nodes'] = [];
  let text = '';
  for (let n = walker.nextNode(); n; n = walker.nextNode()) {
    nodes.push({ node: n as Text, start: text.length });
    text += (n as Text).data;
  }
  return { text, nodes };
}

/** Number of characters of `root`'s text before the boundary point. */
export function offsetOf(root: Node, node: Node, offset: number): number {
  const doc = root.ownerDocument ?? (root as Document);
  const pre = doc.createRange();
  pre.selectNodeContents(root);
  pre.setEnd(node, offset);
  return pre.toString().length;
}

export function rangeFromOffsets(root: Node, map: TextMap, start: number, end: number): Range | null {
  const doc = root.ownerDocument ?? (root as Document);
  const range = doc.createRange();
  let s = false;
  let e = false;
  for (const { node, start: from } of map.nodes) {
    const to = from + node.data.length;
    if (!s && start >= from && start < to) {
      range.setStart(node, start - from);
      s = true;
    }
    if (!e && end > from && end <= to) {
      range.setEnd(node, end - from);
      e = true;
    }
    if (s && e) return range;
  }
  return null;
}

export const normalise = (s: string): string => s.replace(/\s+/g, ' ').trim();

const MAX_QUOTE = 1000;

/** True when the text found at a position is the quote (the quote is cut at 1000 characters). */
export function sameText(found: string, exact: string): boolean {
  // The text layer has no spaces between its lines, the quote has: compare without any whitespace.
  const a = found.replace(/\s+/g, '');
  const b = exact.replace(/\s+/g, '');
  return a === b || (exact.length >= MAX_QUOTE && a.startsWith(b));
}

export function cutQuote(text: string): string {
  return text.length > MAX_QUOTE ? text.slice(0, MAX_QUOTE) : text;
}

/** 32 characters of context on each side of [start, end). */
export function contextOf(text: string, start: number, end: number): { prefix: string; suffix: string } {
  return { prefix: text.slice(Math.max(0, start - 32), start), suffix: text.slice(end, end + 32) };
}

const escapeRegExp = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/**
 * Looks for `exact` in `text` (whitespace-insensitive). Several matches: prefer the one whose context
 * agrees with prefix/suffix, then the one nearest to `hint`.
 */
export function findQuote(
  text: string,
  exact: string,
  prefix = '',
  suffix = '',
  hint = 0,
): { start: number; end: number } | null {
  const words = normalise(exact).split(' ').filter(Boolean).map(escapeRegExp);
  if (!words.length) return null;
  // A PDF text layer has no whitespace between lines: if nothing matches with spaces, allow none.
  for (const gap of ['\\s+', '\\s*']) {
    const found = searchQuote(text, words.join(gap), prefix, suffix, hint);
    if (found) return found;
  }
  return null;
}

function searchQuote(
  text: string,
  pattern: string,
  prefix: string,
  suffix: string,
  hint: number,
): { start: number; end: number } | null {
  const re = new RegExp(pattern, 'g');
  let best: { start: number; end: number; score: number } | null = null;
  for (let m = re.exec(text); m; m = re.exec(text)) {
    const start = m.index;
    const end = start + m[0].length;
    const ctx = contextOf(text, start, end);
    const score =
      (prefix && ctx.prefix.endsWith(prefix.slice(-8)) ? 2 : 0) +
      (suffix && ctx.suffix.startsWith(suffix.slice(0, 8)) ? 2 : 0) -
      Math.min(Math.abs(start - hint) / (text.length + 1), 0.99);
    if (!best || score > best.score) best = { start, end, score };
  }
  return best ? { start: best.start, end: best.end } : null;
}
