/**
 * The authors of a book for display: "A;B;" and "A; B" become "A, B". Pieces are trimmed, empty pieces dropped.
 * Display only: the stored data is never changed.
 */
export function formatAuthors(raw: string): string {
  return raw
    .split(';')
    .map((p) => p.trim())
    .filter(Boolean)
    .join(', ');
}
