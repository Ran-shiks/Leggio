/**
 * Test books produced by features/fixtures/make_fixtures.py (names in features/fixtures/README.md).
 * One table, so a renamed fixture is a one-line change.
 */
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

export interface FixtureBook {
  id: string;
  format: 'epub' | 'pdf';
  title: string;
  author: string;
  file: string;
  pages?: number;
}

export const fixturesDir = join(
  dirname(fileURLToPath(import.meta.url)),
  '..',
  '..',
  '..',
  'features',
  'fixtures',
  'generated',
);

export const LARGE_FILE = 'large-900-pages.pdf';

const books: FixtureBook[] = [
  { id: 'dracula', format: 'epub', title: 'Dracula', author: 'Bram Stoker', file: 'dracula.epub' },
  {
    id: 'thinking-in-systems',
    format: 'pdf',
    title: 'Thinking in Systems',
    author: 'Donella Meadows',
    file: 'thinking-in-systems.pdf',
    pages: 240,
  },
  { id: 'scanned', format: 'pdf', title: 'scanned.pdf', author: '', file: 'scanned.pdf' },
  { id: 'large', format: 'pdf', title: 'Large book', author: '', file: LARGE_FILE, pages: 900 },
  // US-1.10 hostile EPUBs
  { id: 'with-script', format: 'epub', title: 'Script book', author: '', file: 'script.epub' },
  { id: 'remote-image', format: 'epub', title: 'Remote image book', author: '', file: 'remote-image.epub' },
  { id: 'obfuscated-font', format: 'epub', title: 'Font book', author: '', file: 'obfuscated-font.epub' },
];

export function fixtureByTitle(title: string): FixtureBook {
  const book = books.find((b) => b.title === title);
  if (!book) throw new Error(`no fixture book titled "${title}"`);
  return book;
}

export function fixtureById(id: string): FixtureBook {
  const book = books.find((b) => b.id === id);
  if (!book) throw new Error(`no fixture book with id "${id}"`);
  return book;
}

export function allFixtureFiles(): string[] {
  return books.map((b) => b.file);
}
