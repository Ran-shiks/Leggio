const CONTEXT = 40;

/** Keeps about CONTEXT characters on one side of a match, cut at a word boundary ("..." marks a cut). */
export function trimContext(text: string, side: 'pre' | 'post'): string {
  const body = text.replace(/\s+/g, ' ').replace(/^\.\.\.|\.\.\.$/g, '');
  if (body.length <= CONTEXT) return body;
  if (side === 'pre') {
    let cut = body.slice(-CONTEXT);
    const space = cut.indexOf(' ');
    if (space >= 0 && body[body.length - CONTEXT - 1] !== ' ') cut = cut.slice(space + 1);
    return '...' + cut;
  }
  let cut = body.slice(0, CONTEXT);
  const space = cut.lastIndexOf(' ');
  if (space >= 0 && body[CONTEXT] !== ' ') cut = cut.slice(0, space);
  return cut + '...';
}

export interface Excerpt {
  pre: string;
  match: string;
  post: string;
}

/** Every case-insensitive match of `term` in `text`, with its trimmed context. */
export function findMatches(text: string, term: string): Excerpt[] {
  const flat = text.replace(/\s+/g, ' ');
  const hay = flat.toLowerCase();
  const needle = term.replace(/\s+/g, ' ').trim().toLowerCase();
  const out: Excerpt[] = [];
  if (!needle) return out;
  for (let at = hay.indexOf(needle); at >= 0; at = hay.indexOf(needle, at + needle.length)) {
    const end = at + needle.length;
    out.push({
      pre: trimContext(flat.slice(Math.max(0, at - 2 * CONTEXT), at), 'pre'),
      match: flat.slice(at, end),
      post: trimContext(flat.slice(end, end + 2 * CONTEXT), 'post'),
    });
  }
  return out;
}
